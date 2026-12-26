package com.fuchang.vo;

import java.util.List;

/** offset 只统计 maxTime 这一毫秒已经扫描的成员数。 */
public record FeedPage(List<FeedItem> items, long maxTime, long offset, boolean hasMore) {}
