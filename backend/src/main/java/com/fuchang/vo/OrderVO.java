package com.fuchang.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fuchang.entity.Order;
import com.fuchang.entity.Ticket;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class OrderVO extends Order {
    private String buyerName;
    private String message;
    private List<Ticket> tickets;
}
