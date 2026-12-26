package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.time.LocalDateTime;
import lombok.Data;

/** 数据库表 fc_event 对应的实体。 */
@Data
@TableName("fc_event")
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class Event {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long organizerId;
    private String title;
    private String poster;
    private String category;
    private String city;
    private String venue;
    private String address;
    private String description;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private LocalDateTime saleStartsAt;
    private LocalDateTime saleEndsAt;
    private String status;
    private String theme;
    private LocalDateTime createdAt;
}
