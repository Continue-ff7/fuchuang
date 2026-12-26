package com.fuchang.service;

import java.util.List;

public interface IFeedReadService {
    long unread(long user);
    void mark(long user, List<Long> ids);
    void invalidate(long user);
}
