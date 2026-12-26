package com.fuchang.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.fuchang.entity.Follow;
import com.fuchang.vo.*;
import java.util.List;

public interface IFollowService extends IService<Follow> {
    void change(long viewer, long organizer, boolean enabled);
    FollowStatus status(long viewer, long organizer);
    List<FollowCard> mine(long viewer);
    List<FollowCard> fans(long viewer, long organizer, long before);
    List<FollowCard> common(long viewer, long other);
}
