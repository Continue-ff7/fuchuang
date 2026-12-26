package com.fuchang.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fuchang.entity.TicketType;
import java.time.LocalDateTime;
import java.util.List;
import com.fuchang.mapper.TicketTypeMapper;
import com.fuchang.service.ITicketTypeService;
import org.springframework.stereotype.Service;

@Service
public class TicketTypeServiceImpl extends ServiceImpl<TicketTypeMapper, TicketType> implements ITicketTypeService {
    /** 锁住票种行，协调限购检查和库存快照重建。 */
    @Override
    public TicketType lockTicket(long id) {
        return baseMapper.lockTicket(id);
    }

    /** 更新独立秒杀时间，调用方已锁定活动并检查历史订单。 */
    @Override
    public boolean changeWindow(long id, LocalDateTime start, LocalDateTime end) {
        return update(Wrappers.<TicketType>lambdaUpdate()
                .eq(TicketType::getId, id)
                .set(TicketType::getSaleStartsAt, start)
                .set(TicketType::getSaleEndsAt, end));
    }

    /** 查询活动的所有票种及当前库存，按票种 ID 排序。 */
    @Override
    public List<TicketType> selectByEvent(long eventId) {
        return lambdaQuery()
                .eq(TicketType::getEventId, eventId)
                .orderByAsc(TicketType::getId).list();
    }

    /** 库存充足时才扣减，条件更新防止负库存；返回影响行数。 */
    @Override
    public int reserve(long id, int quantity) {
        return baseMapper.reserve(id, quantity);
    }

    /** 恢复库存且不超过总库存；返回影响行数供业务校验。 */
    @Override
    public int release(long id, int quantity) {
        return baseMapper.release(id, quantity);
    }
}
