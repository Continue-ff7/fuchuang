package com.fuchang.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fuchang.entity.Ticket;
import java.time.LocalDateTime;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class TicketCheckVO extends Ticket {
    private Long organizerId;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private String eventTitle;
    private String ticketName;
}
