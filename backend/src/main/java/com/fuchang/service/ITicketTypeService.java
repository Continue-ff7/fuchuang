package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.entity.TicketType;
import java.time.LocalDateTime;
import java.util.List;

public interface ITicketTypeService extends IService<TicketType> {
    /** 锁住票种行，协调限购检查和库存快照重建。 */
    TicketType lockTicket(long id);

    /** 更新独立秒杀时间，调用方已锁定活动并检查历史订单。 */
    boolean changeWindow(long id, LocalDateTime start, LocalDateTime end);

    /** 查询活动的所有票种及当前库存，按票种 ID 排序。 */
    List<TicketType> selectByEvent(long eventId);

    /** 库存充足时才扣减，条件更新防止负库存；返回影响行数。 */
    int reserve(long id, int quantity);

    /** 恢复库存且不超过总库存；返回影响行数供业务校验。 */
    int release(long id, int quantity);
}
