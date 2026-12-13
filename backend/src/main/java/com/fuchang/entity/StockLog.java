package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.time.LocalDateTime;
import lombok.Data;

/** 数据库表 fc_stock_log 对应的实体。 */
@Data
@TableName("fc_stock_log")
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class StockLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String orderId;
    private Long ticketTypeId;
    private String action;
    private Integer quantity;
    private LocalDateTime createdAt;
}
