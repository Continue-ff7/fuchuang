package com.fuchang.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fuchang.entity.UserSign;
import com.fuchang.mapper.UserSignMapper;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SignBitmap {
    private final StringRedisTemplate redis;
    private final UserSignMapper signs;

    /** 只缓存已提交的、只增不改的签到历史。月底后该月版本固定。 */
    public int month(long userId, YearMonth month, LocalDate last) {
        if (last.isBefore(month.atDay(1))) return 0;
        LocalDate until = last.isBefore(month.atEndOfMonth()) ? last : month.atEndOfMonth();
        String key = "fc:sign:" + userId + ":" + month + ":" + until.getDayOfMonth();
        byte[] rawKey = key.getBytes(StandardCharsets.UTF_8);
        try {
            byte[] value = redis.execute((RedisCallback<byte[]>) c -> c.stringCommands().get(rawKey));
            if (value != null && value.length == 4) return ByteBuffer.wrap(value).getInt() >>> 1;
        } catch (DataAccessException error) {
            log.warn("签到缓存不可用，查询数据库 {}", key, error);
            return load(userId, month, until);
        }
        int mask = load(userId, month, until);
        // Redis 从最高位编号，末尾补一位，整月一次 SETEX 写入，避免半份日历。
        byte[] bytes = ByteBuffer.allocate(4).putInt(mask << 1).array();
        try {
            redis.execute((RedisCallback<Boolean>) c -> c.stringCommands().setEx(rawKey, 172800, bytes));
        } catch (DataAccessException error) {
            log.warn("签到日历缓存写入失败，下次访问重试 {}", key, error);
        }
        return mask;
    }

    private int load(long userId, YearMonth month, LocalDate until) {
        var rows = signs.selectList(Wrappers.<UserSign>lambdaQuery()
                .eq(UserSign::getUserId, userId)
                .between(UserSign::getSignDate, month.atDay(1), until));
        int mask = 0;
        for (UserSign row : rows) mask |= 1 << (31 - row.getSignDate().getDayOfMonth());
        return mask;
    }

    /** 今天还没签时从昨天倒数。只有一直签到月初才继续读取上月。 */
    public int streak(long userId, LocalDate today, LocalDate last, int currentMask) {
        if (last.isBefore(today.minusDays(1))) return 0;
        YearMonth month = YearMonth.from(last);
        int day = last.getDayOfMonth();
        int total = 0;
        while (true) {
            int mask = month.equals(YearMonth.from(today)) ? currentMask : month(userId, month, last);
            int count = consecutive(mask, day);
            total += count;
            if (count < day) return total;
            month = month.minusMonths(1);
            day = month.lengthOfMonth();
        }
    }

    /** 右移后最低位代表起算日，从右向左数连续的 1。 */
    static int consecutive(int mask, int day) {
        int bits = mask >>> (31 - day);
        int count = 0;
        while ((bits & 1) == 1) {
            count++;
            bits >>>= 1;
        }
        return count;
    }
}
