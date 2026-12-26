package com.fuchang.event;

/** 工作台下架或恢复，保留原始发布记录。 */
public record EventVisibilityChanged(long eventId, boolean listed) {}
