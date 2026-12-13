package com.fuchang.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CheckInDTO(
    @NotBlank @Size(max = 64) String code
) {}
