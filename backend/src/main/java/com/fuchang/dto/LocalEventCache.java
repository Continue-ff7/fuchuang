package com.fuchang.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

/** 本地缓存快照：JSON 字符串不可变，不把请求之间共享的 EventVO 放入缓存。 */
@Getter
@AllArgsConstructor
public class LocalEventCache {
    private final String json;
    /** 本地短 TTL 和 Redis 逻辑过期时间中较早的一个，单位毫秒。 */
    private final long usableUntil;
}
