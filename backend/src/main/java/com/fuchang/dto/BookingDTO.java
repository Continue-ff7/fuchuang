package com.fuchang.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record BookingDTO(
    @Min(1) long ticketTypeId,
    @Min(1) @Max(10) int quantity,
    @NotBlank @Size(max = 80) @Pattern(regexp = "[a-zA-Z0-9_-]+") String requestKey
) {}
