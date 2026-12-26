package com.fuchang.service;

import com.fuchang.entity.EarlyRequest;
import java.util.Set;

public interface IEarlyStockService {
    /** 加载有效票种缺失的库存快照，已有预扣不能被覆盖。 */
    void warm(long ticket);

    /** 执行 Lua 原子校验、库存预扣及用户占位。 */
    long reserve(long ticket, long user, String id);

    /** 取出预扣超过一分钟仍未确认的记录，交由事务核对。 */
    Set<String> unconfirmed();

    /** 移除已核对的预扣记录，不影响用户的购买资格。 */
    void confirmed(String member);

    /** 受理前复核 Redis 占位，防止库存重建后使用失效申请。 */
    String holder(long ticket, long user);

    /** 按原申请号释放，重复补偿不能误删新资格。 */
    void release(long ticket, long user, String token);

    /** 事务回滚时不归还库存，提交后按原占位释放。 */
    void releaseAfterCommit(long ticket, long user, String token);

    /** 幂等重试库存归还，成功后清除数据库待补偿标志。 */
    void retryRelease(EarlyRequest row);

    /** 售票窗口改变后删除旧快照，随后从数据库重建。 */
    void invalidate(long ticket);
}
