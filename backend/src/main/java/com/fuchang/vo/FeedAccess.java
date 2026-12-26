package com.fuchang.vo;

import lombok.Data;

/** 私有字段只取自当前请求的收件行，不写公共缓存。 */
@Data
public class FeedAccess {
    private Long id;
    private Long eventId;
    private Long organizerId;
    private Long publishedAt;
    private boolean unread;
}
