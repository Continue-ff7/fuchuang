package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.entity.Ticket;
import java.time.LocalDateTime;
import java.util.List;
import com.fuchang.vo.TicketCheckVO;

public interface ITicketService extends IService<Ticket> {
    /** 查询订单下的全部电子票。 */
    List<Ticket> selectByOrder(String orderId);

    /** 按票码查询并锁定票券，附带活动归属及核销时间信息。 */
    TicketCheckVO selectForCheckIn(String code);

    /** 仅将有效票券标记为已使用，记录核销人和时间。 */
    boolean markUsed(String id, long organizerId, LocalDateTime now);
}
