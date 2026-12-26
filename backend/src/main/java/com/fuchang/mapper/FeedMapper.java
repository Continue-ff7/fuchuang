package com.fuchang.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.fuchang.entity.Feed;
import com.fuchang.vo.FeedItem;
import com.fuchang.vo.FeedAccess;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FeedMapper extends BaseMapper<Feed> {
    int deliver(@Param("feed") Feed feed);
    List<Long> recipients(@Param("id") long id, @Param("after") long after, @Param("size") int size);
    long countInbox(@Param("user") long user);
    List<Feed> history(@Param("user") long user, @Param("after") long after);
    List<FeedItem> details(@Param("ids") List<Long> ids);
    List<FeedItem> organizers(@Param("ids") List<Long> ids);
    List<Feed> unread(@Param("user") long user);
    long unreadTotal(@Param("user") long user);
    int markRead(@Param("user") long user, @Param("ids") List<Long> ids);
    List<FeedAccess> visible(@Param("user") long user, @Param("ids") List<Long> ids);
}
