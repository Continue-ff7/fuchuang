package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fuchang.entity.EarlyRequest;
import java.time.LocalDateTime;
import java.util.List;
import com.fuchang.mapper.EarlyMapper;
import com.fuchang.service.IEarlyRequestService;
import org.springframework.stereotype.Service;

@Service
public class EarlyRequestServiceImpl extends ServiceImpl<EarlyMapper, EarlyRequest> implements IEarlyRequestService {
    /** 仅清除仍待补偿的标记，重复调用不改变已完成记录。 */
    @Override
    public void released(String id) {
        update(Wrappers.<EarlyRequest>lambdaUpdate()
                .eq(EarlyRequest::getId, id)
                .eq(EarlyRequest::getReleaseDue, 1)
                .set(EarlyRequest::getReleaseDue, 0));
    }

    /** order_id 有唯一索引，关单时只需读取对应申请编号。 */
    @Override
    public String byOrder(String orderId) {
        EarlyRequest row = lambdaQuery()
                .select(EarlyRequest::getId)
                .eq(EarlyRequest::getOrderId, orderId).one();
        return row == null ? null : row.getId();
    }

    /** 按批次读取待归还 Redis 库存的申请。 */
    @Override
    public List<EarlyRequest> releases() {
        return lambdaQuery()
                .eq(EarlyRequest::getReleaseDue, 1)
                .orderByAsc(EarlyRequest::getNextSend)
                .last("LIMIT 100").list();
    }

    /** 按受理时间查找超时申请，最终状态由事务内行锁确认。 */
    @Override
    public List<String> expired(LocalDateTime cutoff) {
        return lambdaQuery()
                .select(EarlyRequest::getId)
                .eq(EarlyRequest::getState, "PENDING")
                .le(EarlyRequest::getCreatedAt, cutoff)
                .orderByAsc(EarlyRequest::getCreatedAt)
                .last("LIMIT 100").list().stream().map(EarlyRequest::getId).toList();
    }

    /** 锁定申请，串行处理同一申请的重复投递与超时终止。 */
    @Override
    public EarlyRequest lock(String id) {
        return baseMapper.lock(id);
    }

    /** 统计活动内排队申请，保护正在处理的购票请求。 */
    @Override
    public int processing(long event) {
        return baseMapper.processing(event);
    }

    /** 查询已发布且未停售的秒杀票种，用于预热。 */
    @Override
    public List<Long> live(LocalDateTime now) {
        return baseMapper.live(now);
    }

    /** 只取到期排队编号，投递前还需原子领取。 */
    @Override
    public List<String> due(LocalDateTime now) {
        return lambdaQuery()
                .select(EarlyRequest::getId)
                .eq(EarlyRequest::getState, "PENDING")
                .le(EarlyRequest::getNextSend, now)
                .orderByAsc(EarlyRequest::getNextSend)
                .last("LIMIT 100").list().stream().map(EarlyRequest::getId).toList();
    }

    /** 原子领取一次投递，更新重试次数及下次补发时间。 */
    @Override
    public int claim(String id, LocalDateTime now, LocalDateTime next) {
        return baseMapper.claim(id, now, next);
    }

    /** 成功和失败共用前置状态，迟到的消息不能覆盖终态。 */
    private static LambdaUpdateWrapper<EarlyRequest> pending(String id) {
        return Wrappers.<EarlyRequest>lambdaUpdate()
                .eq(EarlyRequest::getId, id).eq(EarlyRequest::getState, "PENDING");
    }

    /** 建单成功后绑定订单，只有排队申请可以完成。 */
    @Override
    public boolean done(String id, String order) {
        return update(pending(id).set(EarlyRequest::getState, "DONE")
                .set(EarlyRequest::getOrderId, order));
    }

    /** 终止排队并登记待补偿标记，避免进程退出导致漏退库存。 */
    @Override
    public boolean fail(String id, String reason) {
        return update(pending(id).set(EarlyRequest::getState, "FAILED")
                .set(EarlyRequest::getReleaseDue, 1).set(EarlyRequest::getReason, reason));
    }

    /** 关单时将成功申请改为关闭，登记库存补偿。 */
    @Override
    public boolean close(String order) {
        return update(Wrappers.<EarlyRequest>lambdaUpdate()
                .eq(EarlyRequest::getOrderId, order).eq(EarlyRequest::getState, "DONE")
                .set(EarlyRequest::getState, "CLOSED").set(EarlyRequest::getReleaseDue, 1));
    }

    /** 通过有效资格查找用户当前申请，支持刷新恢复。 */
    @Override
    public EarlyRequest current(long ticket, long user) {
        return baseMapper.current(ticket, user);
    }
}
