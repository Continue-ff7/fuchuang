package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.entity.EarlyRequest;
import java.time.LocalDateTime;
import java.util.List;

public interface IEarlyRequestService extends IService<EarlyRequest> {
    /** 仅清除仍待补偿的标记，重复调用不改变已完成记录。 */
    void released(String id);

    /** order_id 有唯一索引，关单时只需读取对应申请编号。 */
    String byOrder(String orderId);

    /** 按批次读取待归还 Redis 库存的申请。 */
    List<EarlyRequest> releases();

    /** 按受理时间查找超时申请，最终状态由事务内行锁确认。 */
    List<String> expired(LocalDateTime cutoff);

    /** 锁定申请，串行处理同一申请的重复投递与超时终止。 */
    EarlyRequest lock(String id);

    /** 统计活动内排队申请，保护正在处理的购票请求。 */
    int processing(long event);

    /** 查询已发布且未停售的秒杀票种，用于预热。 */
    List<Long> live(LocalDateTime now);

    /** 只取到期排队编号，投递前还需原子领取。 */
    List<String> due(LocalDateTime now);

    /** 原子领取一次投递，更新重试次数及下次补发时间。 */
    int claim(String id, LocalDateTime now, LocalDateTime next);

    /** 建单成功后绑定订单，只有排队申请可以完成。 */
    boolean done(String id, String order);

    /** 终止排队并登记待补偿标记，避免进程退出导致漏退库存。 */
    boolean fail(String id, String reason);

    /** 关单时将成功申请改为关闭，登记库存补偿。 */
    boolean close(String order);

    /** 通过有效资格查找用户当前申请，支持刷新恢复。 */
    EarlyRequest current(long ticket, long user);
}
