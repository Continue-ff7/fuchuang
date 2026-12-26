package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fuchang.common.BusinessException;
import com.fuchang.dto.*;
import com.fuchang.entity.*;
import com.fuchang.mapper.*;
import com.fuchang.service.*;
import com.fuchang.vo.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DataAccessException;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfileServiceImpl extends ServiceImpl<ProfileMapper, Profile> implements IProfileService {
    private final IUserService users;
    private final UserMapper accounts;
    private final IRedisAuthService auth;
    private final IMediaService media;
    private final EventMapper events;
    private final IEventCacheService cache;
    private final TransactionTemplate tx;
    private final FeedCardCache cards;

    /** 入驻使用独立入口。手机号唯一约束禁止把已有普通账号直接提权。 */
    public LoginVO join(OrganizerJoinDTO input) {
        var account = input.account();
        if (account.password().getBytes(StandardCharsets.UTF_8).length > 72)
            throw new BusinessException(400, "密码不能超过 72 字节");
        auth.consumeCode(account.phone(), input.code());
        User user = tx.execute(status -> {
            if (users.lambdaQuery().eq(User::getPhone,account.phone()).exists())
                throw new BusinessException(409, "手机号已注册，请使用新手机号入驻");
            var created = users.createAccount(account.phone(), account.nickname().strip(), account.password(), "ORGANIZER");
            Profile profile = new Profile();
            profile.setUserId(created.getId());
            profile.setCity(input.city().strip());
            profile.setBio(input.bio().strip());
            save(profile);
            return created;
        });
        UserDTO dto = identity(user);
        return new LoginVO(auth.createToken(dto), dto);
    }

    private UserDTO identity(User user) {
        if (user == null) throw new BusinessException(404, "账号不存在");
        return new UserDTO(user.getId(),user.getPhone(),user.getNickname(),user.getRole(),user.getAvatar());
    }

    /** 历史账号缺少扩展行时使用空资料。公开列表只含已发布活动。 */
    public ProfileVO view(long id) {
        var user = identity(users.getById(id));
        var profile = getById(id);
        List<Event> published = "ORGANIZER".equals(user.role()) ? events.selectList(Wrappers.<Event>lambdaQuery()
                .eq(Event::getOrganizerId,id).eq(Event::getStatus,"PUBLISHED")
                .orderByDesc(Event::getStartsAt)) : List.of();
        return new ProfileVO(id,user.nickname(),user.role(),user.avatar(),profile == null ? "" : profile.getCity(),
                profile == null ? "" : profile.getBio(),profile == null ? null : profile.getCover(),published);
    }

    /** 每个设备调用 /me 时按 MySQL 最新资料修复自己的 Redis Hash。 */
    public UserDTO current(long id, String header) {
        var dto = identity(users.getById(id));
        try {
            auth.refreshProfile(header.replaceFirst("^Bearer ", ""), dto);
        } catch (DataAccessException error) {
            log.warn("会话资料等待下次刷新 userId={}", id);
        }
        return dto;
    }

    /** 锁住账号，串行处理同一用户的资料替换。图片认领和业务更新在同一事务内。 */
    public UserDTO update(long id, ProfileDTO input, String header) {
        tx.executeWithoutResult(status -> {
            var user = identity(accounts.lock(id));
            boolean organizer = "ORGANIZER".equals(user.role());
            if (!organizer && input.coverId() != null) throw new BusinessException(403,"仅主办方有背景图");
            Profile profile = getById(id);
            if (profile == null) {
                profile = new Profile();
                profile.setUserId(id);
            }
            profile.setBio(input.bio().strip());
            profile.setCity(input.city().strip());
            profile.setCover(media.bind(id,"cover",input.coverId(),null,profile.getCover()));
            saveOrUpdate(profile);
            String avatar = media.bind(id,"avatar",input.avatarId(),null,user.avatar());
            users.lambdaUpdate().eq(User::getId,id).set(User::getNickname,input.nickname().strip())
                    .set(User::getAvatar,avatar).update();
            // 活动详情快照中也含主办方名称和头像。
            if (organizer && (!user.nickname().equals(input.nickname().strip()) || input.avatarId() != null)) {
                cards.organizerChanged(id);
                events.selectList(Wrappers.<Event>lambdaQuery().select(Event::getId)
                        .eq(Event::getOrganizerId,id).eq(Event::getStatus,"PUBLISHED"))
                        .forEach(event -> cache.evictAfterCommit(event.getId()));
            }
        });
        return current(id,header);
    }
}
