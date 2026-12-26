package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.dto.EventFormDTO;
import com.fuchang.dto.UpdateEventDTO;
import com.fuchang.dto.CopyEventDTO;
import com.fuchang.entity.Event;
import com.fuchang.vo.EventVO;
import com.fuchang.vo.EventEditVO;
import java.util.List;

public interface IEventService extends IService<Event> {
    /** 分页查询已发布活动；当前列表直接查库，不使用详情缓存。 */
    List<EventVO> browse(String category, String keyword, int page);
    /** 平台精选活动列表，不是动态热度排行。 */
    List<EventVO> hotEvents();
    /** 读取基础详情并校验可见性，再补充实时票种、库存和成交数量。 */
    EventVO detail(long id, Long organizerId);
    /** 校验主办方角色，查询其自己的活动。 */
    List<EventVO> mine(long organizerId);
    /** 编辑表单直接读取数据库中的最新介绍，并检查主办方归属。 */
    EventEditVO editDetail(long id, long organizerId);
    /** 修改介绍及允许调整的时间；提交成功后删除详情缓存。 */
    void updateIntroduction(long id, long organizerId, UpdateEventDTO request);
    /** 复制自己已结束活动的内容与票种，创建独立的新草稿，不复制订单和电子票。 */
    EventVO copyExpired(long id, long organizerId, CopyEventDTO request);
    /** 事务内创建草稿和票种；提交后清理同 ID 的缓存，避免残留空值标记。 */
    EventVO create(long organizerId, EventFormDTO request);
    /** 校验活动归属和状态并发布；仅在数据库提交后删除缓存。 */
    void publish(long id, long organizerId);
    /** 下架或恢复已发布活动，不修改票务记录。 */
    void setListed(long id, long organizerId, boolean listed);
}
