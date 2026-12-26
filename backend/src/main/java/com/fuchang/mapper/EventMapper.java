package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.Event;
import com.fuchang.dto.UpdateEventDTO;
import com.fuchang.vo.EventVO;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface EventMapper extends BaseMapper<Event> {
    Event selectForShare(@Param("id") long id);
    Event selectForUpdate(@Param("id") long id);
    /** 查询活动及主办方基础介绍，不包含实时库存和成交统计。 */
    EventVO selectDetail(@Param("id") long id);
    /** 热门列表仅展示平台配置中已发布、未结束的活动；空列表由业务层直接返回。 */
    List<EventVO> selectHotEvents(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);
    /** 启动预热只取符合公开展示条件的活动 ID。 */
    List<Long> selectWarmupIds(@Param("ids") List<Long> ids, @Param("now") LocalDateTime now);
    /** 更新介绍及本次明确提交的时间；调用前已锁定活动并完成业务校验。 */
    int updateIntroduction(@Param("id") long id, @Param("organizerId") long organizerId,
                           @Param("form") UpdateEventDTO form);
    /** 按分类、关键字查询已发布活动，并执行数据库分页。 */
    List<EventVO> selectBrowse(@Param("category") String category, @Param("keyword") String keyword, @Param("limit") int limit, @Param("offset") int offset);
    /** 查询指定主办方的所有活动，包括草稿。 */
    List<EventVO> selectByOrganizer(@Param("organizerId") long organizerId);
    /** 条件发布指定主办方的草稿；返回影响行数，0 表示条件不满足。 */
    int publish(@Param("id") long id, @Param("organizerId") long organizerId, @Param("now") LocalDateTime now);
}
