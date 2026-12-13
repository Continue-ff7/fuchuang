package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.Order;
import com.fuchang.vo.OrderVO;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {
    Order selectByRequest(@Param("userId") long userId, @Param("requestKey") String requestKey);
    /** 统计用户该票种待支付与已支付的总张数，用于限购。 */
    int countOccupied(@Param("userId") long userId, @Param("ticketTypeId") long ticketTypeId);
    /** 查询用户最近 100 笔订单。 */
    List<OrderVO> selectByUser(@Param("userId") long userId);
    /** 同时按订单 ID 和用户 ID 查询，防止查看他人订单。 */
    OrderVO selectOwned(@Param("id") String id, @Param("userId") long userId);
    Order selectForUpdate(@Param("id") String id);
    /** 按过期时间取一批已超时且仍待支付的订单 ID。 */
    List<String> selectExpiredIds(@Param("now") LocalDateTime now, @Param("limit") int limit);
    /** 仅把待支付订单改为已支付，并记录支付时间；返回影响行数。 */
    int markPaid(@Param("id") String id, @Param("now") LocalDateTime now);
    /** 仅把待支付订单改为已关闭；影响行数用于判断是否需要释放库存。 */
    int markClosed(@Param("id") String id, @Param("now") LocalDateTime now);
    /** 关联活动归属，查询主办方最近 100 笔业务订单。 */
    List<OrderVO> selectByOrganizer(@Param("organizerId") long organizerId);
}
