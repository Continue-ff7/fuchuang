package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.TicketType;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TicketTypeMapper extends BaseMapper<TicketType> {
    /** 查询活动的所有票种及当前库存，按票种 ID 排序。 */
    List<TicketType> selectByEvent(@Param("eventId") long eventId);
    /** 库存充足时才扣减，条件更新防止负库存；返回影响行数。 */
    int reserve(@Param("id") long id, @Param("quantity") int quantity);
    /** 恢复库存且不超过总库存；返回影响行数供业务校验。 */
    int release(@Param("id") long id, @Param("quantity") int quantity);
}
