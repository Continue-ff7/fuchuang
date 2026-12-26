package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.dto.BookingDTO;
import com.fuchang.entity.Order;
import com.fuchang.vo.CheckInVO;
import com.fuchang.vo.OrderVO;
import java.time.LocalDateTime;
import java.util.List;

public interface IOrderService extends IService<Order> {
    /**
     * 普通票同步购买，按票种加锁检查累计限额，事务内扣库存并建单。
     * 秒杀票必须先通过申请受理，禁止从此入口绕过限购。
     */
    OrderVO book(long userId, BookingDTO request);
    /** 仅供消费者在锁定申请行后调用。 */
    OrderVO bookReserved(long userId, BookingDTO request, LocalDateTime acceptedAt);
    /** 校验普通用户角色，查询其最近的订单。 */
    List<OrderVO> mine(long userId);
    /** 只读取属于当前用户的订单，并补充该订单的电子票。 */
    OrderVO detail(long userId, String id);
    /**
     * 模拟支付：锁定订单，已支付则直接返回；未超时才确认并生成电子票。
     * 超时订单走关单释放库存流程，与取消和定时关单通过行锁协调。
     */
    OrderVO pay(long userId, String id);
    /** 锁定并取消当前用户的待支付订单；重复取消不重复释放库存。 */
    void cancel(long userId, String id);
    /** 事务内锁定并重新检查订单，仍为超时待支付状态时才关单。 */
    void closeExpired(String id);
    /** 分页挑选已过期的待支付订单 ID，供定时任务逐笔处理。 */
    List<String> listExpiredIds(LocalDateTime now, int limit);
    /** 锁定票券并校验主办方与核销时间；重复核销返回原已核销状态。 */
    CheckInVO checkIn(long organizerId, String code);
    /** 校验主办方角色，只返回其活动对应的订单。 */
    List<OrderVO> organizerOrders(long organizerId);

    /** 不传状态时包含已关闭订单，供活动时间修改校验使用。 */
    long countForEvent(long eventId, String... statuses);
}
