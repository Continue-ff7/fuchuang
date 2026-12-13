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
    private String organizerName;
    private Integer minPriceCents;
    private Integer availableStock;
    private Long paidOrders;
    private List<TicketType> tickets;
}
