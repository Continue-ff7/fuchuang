package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fuchang.common.BusinessException;
import com.fuchang.dto.UserDTO;
import com.fuchang.entity.Media;
import com.fuchang.mapper.EventMapper;
import com.fuchang.mapper.MediaMapper;
import com.fuchang.service.IMediaService;
import com.fuchang.service.PrivateStorage;
import java.io.*;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaServiceImpl extends ServiceImpl<MediaMapper, Media> implements IMediaService {
    private static final String PREFIX = "/api/files/";
    private final PrivateStorage storage;
    private final EventMapper events;
    private final Clock clock;

    /** 先读宽高限制解码内存，再实际解码并重新编码，丢弃原始元数据和尾随内容。 */
    private Image sanitize(MultipartFile file, int limit) {
        if (file.isEmpty() || file.getSize() > limit) throw new BusinessException(400, "图片为空或超过大小限制");
        try (var input = file.getInputStream(); var stream = ImageIO.createImageInputStream(input)) {
            var reader = ImageIO.getImageReaders(stream).next();
            try {
                reader.setInput(stream);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!Set.of("jpeg","png").contains(format) ||
                        (long) reader.getWidth(0) * reader.getHeight(0) > 12000000)
                    throw new BusinessException(400, "请选择不超过 1200 万像素的 JPG 或 PNG");
                var out = new ByteArrayOutputStream();
                ImageIO.write(reader.read(0), format, out);
                if (out.size() > limit) throw new BusinessException(400, "重新编码后图片过大，请压缩");
                return new Image("image/" + format, out.toByteArray());
            } finally {
                reader.dispose();
            }
        } catch (IOException | NoSuchElementException | IllegalArgumentException ex) {
            throw new BusinessException(400, "无法读取图片，请使用有效的 JPG 或 PNG");
        }
    }

    /** 先记录临时文件再上传，网络超时留下的记录也能被清理任务发现。 */
    public String upload(UserDTO user, String kind, MultipartFile file) {
        if (!Set.of("avatar","cover","poster").contains(kind)) throw new BusinessException(400,"无效图片用途");
        if (!kind.equals("avatar") && !user.role().equals("ORGANIZER"))
            throw new BusinessException(403,"仅主办方可上传此类图片");
        Image image = sanitize(file, (kind.equals("avatar") ? 2 : 5) * 1024 * 1024);
        Media row = new Media();
        row.setId(UUID.randomUUID().toString());
        row.setOwnerId(user.id());
        row.setKind(kind);
        row.setMime(image.mime());
        row.setState("TEMP");
        row.setCreatedAt(LocalDateTime.now(clock));
        row.setObjectKey(kind + "/" + user.id() + "/" + row.getId() + (image.mime().endsWith("png") ? ".png" : ".jpg"));
        save(row);
        try {
            storage.put(row.getObjectKey(), image.body(), row.getMime());
            return row.getId();
        } catch (Exception ex) {
            throw unavailable(ex);
        }
    }

    private BusinessException unavailable(Exception ex) {
        log.warn("图片服务访问失败 {}", ex.getClass().getSimpleName());
        return new BusinessException(503, "图片服务不可用，请检查 MinIO 地址、凭据和桶权限");
    }

    /** 与资料或活动共用事务。条件更新防止冒领、重复绑定和清理线程抢占。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public String bind(long owner, String kind, String id, Long eventId, String previous) {
        if (id == null) return previous;
        if (!id.matches("[a-f0-9-]{36}")) throw new BusinessException(400,"文件编号格式错误");
        boolean bound = lambdaUpdate().eq(Media::getId,id).eq(Media::getKind,kind)
                .eq(Media::getOwnerId,owner).eq(Media::getState,"TEMP")
                .set(Media::getState,"BOUND").set(Media::getEventId,eventId).update();
        if (!bound) throw new BusinessException(409,"图片无效、已绑定或已过期，请重新上传");
        if (previous != null && previous.startsWith(PREFIX)) {
            lambdaUpdate().eq(Media::getId,previous.substring(PREFIX.length())).eq(Media::getOwnerId,owner)
                    .eq(Media::getState,"BOUND").set(Media::getState,"TEMP")
                    .set(Media::getCreatedAt,LocalDateTime.now(clock)).update();
        }
        return PREFIX + id;
    }

    /** 只允许按数据库文件 ID 访问。匿名请求必须命中已绑定资料或当前已发布的活动海报。 */
    public Image read(String id, UserDTO viewer) {
        Media row = getById(id);
        if (row == null || "DELETING".equals(row.getState())) throw missing();
        boolean visible = "BOUND".equals(row.getState());
        if (visible && "poster".equals(row.getKind())) {
            var event = events.selectById(row.getEventId());
            visible = event != null && "PUBLISHED".equals(event.getStatus()) && (PREFIX + id).equals(event.getPoster());
        }
        if (!visible && (viewer == null || viewer.id() != row.getOwnerId())) throw missing();
        try {
            return new Image(row.getMime(), storage.read(row.getObjectKey()));
        } catch (Exception ex) {
            throw unavailable(ex);
        }
    }

    private BusinessException missing() { return new BusinessException(404,"图片不存在"); }

    /** 先原子认领，再删除对象。MinIO 失败时保留 DELETING，下一轮继续。 */
    public void cleanup() {
        var cutoff = LocalDateTime.now(clock).minusHours(24);
        var rows = lambdaQuery().in(Media::getState,"TEMP","DELETING").lt(Media::getCreatedAt,cutoff)
                .orderByAsc(Media::getCreatedAt).last("LIMIT 100").list();
        for (Media row : rows) {
            if ("TEMP".equals(row.getState()) && !lambdaUpdate().eq(Media::getId,row.getId())
                    .eq(Media::getState,"TEMP").lt(Media::getCreatedAt,cutoff)
                    .set(Media::getState,"DELETING").update()) continue;
            try {
                storage.delete(row.getObjectKey());
                removeById(row.getId());
            } catch (Exception ex) {
                log.warn("临时文件待重试 id={}", row.getId());
            }
        }
    }
}
