package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.time.LocalDateTime;
import lombok.Data;

/** 数据库表 fc_ticket 对应的实体。 */
@Data
@TableName("fc_ticket")
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class Ticket {
    @TableId(type = IdType.INPUT)
    private String id;
    private String orderId;
    private String code;
    private String status;
    private LocalDateTime checkedAt;
    private Long checkedBy;
}
