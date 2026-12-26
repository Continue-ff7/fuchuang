package com.fuchang.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fuchang.entity.Event;
import com.fuchang.entity.TicketType;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class EventVO extends Event {
    /** 平台精选标记，与购票状态和实时热度排行不同。 */
    private boolean hot;
    private String organizerName;
    private String organizerAvatar;
    private Integer minPriceCents;
    private Integer availableStock;
    private Long paidOrders;
    private List<TicketType> tickets;
}
