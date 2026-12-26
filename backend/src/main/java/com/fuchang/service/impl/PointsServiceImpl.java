package com.fuchang.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fuchang.common.BusinessException;
import com.fuchang.entity.*;
import com.fuchang.mapper.*;
import com.fuchang.service.IPointsService;
import com.fuchang.vo.PointsVO;
import java.time.*;
import java.util.List;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PointsServiceImpl implements IPointsService {
    private final UserMapper users;
    private final UserSignMapper signs;
    private final PointAccountMapper accounts;
    private final PointRecordMapper records;
    private final SignBitmap bitmap;
    private final Clock clock;

    /** 同一用户串行记账。只用数据库判断发奖资格，Redis 故障不影响积分。 */
    @Override
    @Transactional
    public int sign(long userId) {
        if (users.lock(userId) == null) throw new BusinessException(404, "用户不存在");
        LocalDate today = LocalDate.now(clock);
        PointAccount account = accounts.selectById(userId);
        boolean first = account == null;
        int streak = 1;
        if (first) {
            account = new PointAccount();
            account.setUserId(userId);
            account.setBalance(0L);
        } else {
            if (!account.getLastSign().isBefore(today)) return 0;
            if (account.getLastSign().equals(today.minusDays(1))) streak = account.getStreak() + 1;
        }

        UserSign sign = new UserSign();
        sign.setUserId(userId);
        sign.setSignDate(today);
        signs.insert(sign);

        // 每满七天奖励一次，流水的 points 已包含 bonus。
        int bonus = streak % 7 == 0 ? 20 : 0;
        int points = 5 + bonus;
        PointRecord record = new PointRecord();
        record.setUserId(userId);
        record.setSignDate(today);
        record.setPoints(points);
        record.setBonus(bonus);
        records.insert(record);

        account.setBalance(account.getBalance() + points);
        account.setStreak(streak);
        account.setLastSign(today);
        if (first) accounts.insert(account);
        else accounts.updateById(account);
        return points;
    }

    /** 用账户最后签到日限定快照，避免并发签到使同一页出现新流水和旧余额。 */
    @Override
    public PointsVO overview(long userId, LocalDate before) {
        PointAccount account = accounts.selectById(userId);
        LocalDate today = LocalDate.now(clock);
        if (account == null) return new PointsVO(today, 0, 0, List.of(), List.of(), false);
        LocalDate last = account.getLastSign();
        int mask = bitmap.month(userId, YearMonth.from(today), last);
        List<Integer> days = IntStream.rangeClosed(1, today.getDayOfMonth())
                .filter(day -> (mask & (1 << (31 - day))) != 0).boxed().toList();
        int streak = bitmap.streak(userId, today, last, mask);
        var rows = records.selectList(Wrappers.<PointRecord>lambdaQuery()
                .eq(PointRecord::getUserId, userId)
                .le(PointRecord::getSignDate, last)
                .lt(before != null, PointRecord::getSignDate, before)
                .orderByDesc(PointRecord::getSignDate).last("LIMIT 11"));
        var rewards = rows.stream().limit(10)
                .map(row -> new PointsVO.Reward(row.getSignDate(), row.getPoints(), row.getBonus())).toList();
        return new PointsVO(today, account.getBalance(), streak, days, rewards, rows.size() > 10);
    }
}
