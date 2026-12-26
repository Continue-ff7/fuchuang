package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

@Data
@TableName("fc_feed")
public class Feed {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long eventId;
    private Long organizerId;
    /** 首次发布的毫秒时间戳，重建收件箱时保持不变。 */
    private Long publishedAt;
}
