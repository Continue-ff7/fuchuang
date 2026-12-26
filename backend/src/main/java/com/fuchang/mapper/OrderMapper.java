package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.Order;
import com.fuchang.vo.OrderVO;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {
    /** 统计用户该票种待支付与已支付的总张数，用于限购。 */
    int countOccupied(@Param("userId") long userId, @Param("ticketTypeId") long ticketTypeId);

    /** 锁定订单，串行处理支付与关闭。 */
    Order selectForUpdate(@Param("id") String id);

    /** 关联活动归属，查询主办方最近 100 笔业务订单。 */
    List<OrderVO> selectByOrganizer(@Param("organizerId") long organizerId);
}
