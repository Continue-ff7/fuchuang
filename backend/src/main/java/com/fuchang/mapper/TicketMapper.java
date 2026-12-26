package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.Ticket;
import com.fuchang.vo.TicketCheckVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TicketMapper extends BaseMapper<Ticket> {
    /** 按票码查询并锁定票券，附带活动归属及核销时间信息。 */
    TicketCheckVO selectForCheckIn(@Param("code") String code);
}
