package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.entity.Event;
import com.fuchang.vo.EventVO;
import java.util.List;

public interface IEventService extends IService<Event> {
    /** 分页查询已发布活动；当前列表直接查库，不使用详情缓存。 */
    List<EventVO> browse(String category, String keyword, int page);
    /** 读取基础详情并校验可见性，再补充实时票种、库存和成交数量。 */
    EventVO detail(long id, Long organizerId);
    /** 校验主办方角色，查询其自己的活动。 */
    List<EventVO> mine(long organizerId);
    /** 事务内创建草稿和票种；提交后清理同 ID 的缓存，避免残留空值标记。 */
    EventVO create(long organizerId, EventFormDTO request);
    /** 校验活动归属和状态并发布；仅在数据库提交后删除缓存。 */
    void publish(long id, long organizerId);
}
