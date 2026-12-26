package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.TicketType;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TicketTypeMapper extends BaseMapper<TicketType> {
    /** 锁住票种行，协调限购检查和库存快照重建。 */
    TicketType lockTicket(long id);

    /** 库存充足时才扣减，条件更新防止负库存；返回影响行数。 */
    int reserve(@Param("id") long id, @Param("quantity") int quantity);

    /** 恢复库存且不超过总库存；返回影响行数供业务校验。 */
    int release(@Param("id") long id, @Param("quantity") int quantity);
}
