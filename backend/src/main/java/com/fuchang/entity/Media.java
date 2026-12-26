package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@TableName("fc_media")
public class Media {
    @TableId(type = IdType.INPUT)
    private String id;
    private Long ownerId;
    private String kind;
    private String objectKey;
    private String mime;
    private String state;
    private Long eventId;
    private LocalDateTime createdAt;
}
