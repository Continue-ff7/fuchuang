package com.fuchang.dto;

import com.fuchang.enums.SaleMode;
import java.time.LocalDateTime;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TicketTypeDTO(
    @NotBlank @Size(max = 40) String name,
    @Min(0) @Max(10000000) int priceCents,
    @Min(1) @Max(100000) int stock,
    @Min(1) @Max(10) int perUserLimit,
    SaleMode saleMode,
    LocalDateTime saleStartsAt,
    LocalDateTime saleEndsAt
) {
    public TicketTypeDTO(String name, int price, int stock, int limit) {
        this(name, price, stock, limit, SaleMode.NORMAL, null, null);
    }
}
