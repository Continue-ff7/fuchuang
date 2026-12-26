package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.time.LocalDateTime;
import lombok.Data;
import com.fuchang.enums.SaleMode;

/** 数据库表 fc_order 对应的实体。 */
@Data
@TableName("fc_order")
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class Order {
    // MP 插入时生成雪花 ID。用字符串兼容历史 UUID 和前端大整数精度。
    @TableId(type = IdType.ASSIGN_ID)
    private String id;
    private String requestKey;
    private Long userId;
    private Long eventId;
    private Long ticketTypeId;
    private String eventTitle;
    private String ticketName;
    private SaleMode saleMode;
    private String venue;
    private LocalDateTime startsAt;
    private Integer quantity;
    private Integer amountCents;
    private String status;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime paidAt;
    private LocalDateTime closedAt;
}
