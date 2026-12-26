package com.fuchang.dto;

import com.fuchang.vo.EventVO;
import lombok.AllArgsConstructor;
import lombok.Data;

/** 缓存查询结果，只在业务代码之间传递，不对应数据库表，也不直接返回前端。 */
@Data
@AllArgsConstructor
public class CacheLookup {
    /** 是否命中可用缓存；空值标记也属于命中。 */
    private boolean hit;
    /** 缓存中的活动信息；空值命中或未命中时可以为 null。 */
    private EventVO event;
    /** 是否逻辑过期但仍处在允许使用旧值的窗口内。 */
    private boolean expired;
}
