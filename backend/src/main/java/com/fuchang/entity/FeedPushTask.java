package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("fc_feed_push_task")
public class FeedPushTask {
    // 一条动态只有一个推送任务，直接复用动态 ID。
    @TableId(type = IdType.INPUT)
    private Long feedId;
    private String state;
    private Long lastUserId;
    private Integer delivered;
    private Integer total;
    private Integer attempts;
    private Integer failures;
    private Long nextSend;
    private String ownerToken;
}
