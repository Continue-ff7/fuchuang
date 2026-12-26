package com.fuchang.dto;

import com.fuchang.vo.EventVO;

/** Redis 内部封装：毫秒时间戳与上海本地时间无关，staleUntil 为旧值使用上限。 */
public record HotEventCache(EventVO data, long expireAt, long staleUntil) {}
