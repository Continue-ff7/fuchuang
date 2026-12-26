package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.entity.FeedPushTask;
import java.util.List;

public interface IFeedPushService extends IService<FeedPushTask> {
    void create(long feedId, int total);
    List<Long> due();
    boolean claimSend(long feedId);
    void consume(long feedId);
}
