package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.entity.Feed;
import com.fuchang.vo.FeedPage;

public interface IFeedService extends IService<Feed> {
    void publish(long eventId, long organizerId);
    FeedPage inbox(long userId, long maxTime, long offset, int size);
}
