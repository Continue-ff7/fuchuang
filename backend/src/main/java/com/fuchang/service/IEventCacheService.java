package com.fuchang.service;

import com.fuchang.vo.EventVO;

/** 活动基础详情缓存；不缓存实时票务数据，也不做用户权限判断。 */
public interface IEventCacheService {
    /**
     * 按 Cache Aside 读取基础详情：先读 Redis，未命中再查库。
     * 空字符串表示不存在；仅缓存已发布活动，草稿不进入公共缓存。
     * 写事务内绕过缓存，防止共享未提交数据；此方法不负责访问权限检查。
     */
    EventVO getDetail(long id);
    /** 启动预热：只加载平台配置中已发布且未结束的活动，不创建空值标记。 */
    void warmHotEvents();
    /**
     * 有事务时注册提交成功后的删除回调；没有事务时立即删除。
     * 事务回滚不执行回调，避免在数据库提交前清除缓存。
     */
    void evictAfterCommit(long id);
}
