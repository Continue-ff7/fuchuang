package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fuchang.entity.Ticket;
import java.time.LocalDateTime;
import java.util.List;
import com.fuchang.vo.TicketCheckVO;
import com.fuchang.mapper.TicketMapper;
import com.fuchang.service.ITicketService;
import org.springframework.stereotype.Service;

@Service
public class TicketServiceImpl extends ServiceImpl<TicketMapper, Ticket> implements ITicketService {
    /** 查询订单下的全部电子票。 */
    @Override
    public List<Ticket> selectByOrder(String orderId) {
        return lambdaQuery()
                .eq(Ticket::getOrderId, orderId)
                .orderByAsc(Ticket::getId).list();
    }

    /** 按票码查询并锁定票券，附带活动归属及核销时间信息。 */
    @Override
    public TicketCheckVO selectForCheckIn(String code) {
        return baseMapper.selectForCheckIn(code);
    }

    /** 仅将有效票券标记为已使用，记录核销人和时间。 */
    @Override
    public boolean markUsed(String id, long organizerId, LocalDateTime now) {
        return update(Wrappers.<Ticket>lambdaUpdate()
                .eq(Ticket::getId, id).eq(Ticket::getStatus, "VALID")
                .set(Ticket::getStatus, "USED")
                .set(Ticket::getCheckedAt, now).set(Ticket::getCheckedBy, organizerId));
    }
}
