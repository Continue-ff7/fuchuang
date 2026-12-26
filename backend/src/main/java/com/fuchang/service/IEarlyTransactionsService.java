package com.fuchang.service;

import com.fuchang.vo.EarlyResult;

public interface IEarlyTransactionsService {
    /** 同一事务写入申请和唯一资格，发布提交后投递事件。 */
    EarlyResult accept(long user, long ticket, String id);

    /** 先锁定活动并核对申请终态，再决定是否退还预扣。 */
    void repair(long ticket, long user, String id);

    /** 锁定申请并幂等建单，重复消息直接跳过终态。 */
    void consume(String id);

    /** 终止排队申请并登记补偿，事务提交后释放 Redis 库存。 */
    void fail(String id, String reason);
}
