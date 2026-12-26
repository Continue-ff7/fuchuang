package com.fuchang.vo;

import java.time.LocalDateTime;
import lombok.Data;

@Data
public class FeedItem {
    private boolean unread;
    private Long id;
    private Long eventId;
    private Long organizerId;
    private String nickname;
    private String avatar;
    private Long publishedAt;
    private String title;
    private String poster;
    private String category;
    private String theme;
    private String city;
    private String venue;
    private LocalDateTime startsAt;
}
