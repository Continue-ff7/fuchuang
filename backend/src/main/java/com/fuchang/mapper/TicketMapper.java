package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.Ticket;
import com.fuchang.vo.TicketCheckVO;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TicketMapper extends BaseMapper<Ticket> {
    /** 查询订单下的全部电子票。 */
    List<Ticket> selectByOrder(@Param("orderId") String orderId);
    /** 按票码查询并锁定票券，附带活动归属及核销时间信息。 */
    TicketCheckVO selectForCheckIn(@Param("code") String code);
    /** 仅将有效票券标记为已使用，记录核销人和时间。 */
    int markUsed(@Param("id") String id, @Param("organizerId") long organizerId, @Param("now") LocalDateTime now);
}
