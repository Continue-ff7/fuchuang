package com.fuchang.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.time.LocalDateTime;
import lombok.Data;
import com.fuchang.enums.SaleMode;

/** 数据库表 fc_ticket_type 对应的实体。 */
@Data
@TableName("fc_ticket_type")
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class TicketType {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long eventId;
    private String name;
    private Integer priceCents;
    private Integer totalStock;
    private Integer availableStock;
    private Integer perUserLimit;

    private SaleMode saleMode;
    private LocalDateTime saleStartsAt;
    private LocalDateTime saleEndsAt;

    public boolean isEarlyBird() {
        return saleMode == SaleMode.SECKILL;
    }

    public LocalDateTime opens(Event event) {
        return saleStartsAt == null ? event.getSaleStartsAt() : saleStartsAt;
    }

    public LocalDateTime closes(Event event) {
        return saleEndsAt == null ? event.getSaleEndsAt() : saleEndsAt;
    }
}
