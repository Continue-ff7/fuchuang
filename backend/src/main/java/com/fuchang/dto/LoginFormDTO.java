package com.fuchang.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record LoginFormDTO(
    @NotBlank @Pattern(regexp = "1[3-9]\\d{9}") String phone,
    @NotBlank @Size(max = 72) String password
) {}
