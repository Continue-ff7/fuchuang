package com.fuchang.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TicketTypeDTO(
    @NotBlank @Size(max = 40) String name,
    @Min(0) @Max(10000000) int priceCents,
    @Min(1) @Max(100000) int stock,
    @Min(1) @Max(10) int perUserLimit
) {}
