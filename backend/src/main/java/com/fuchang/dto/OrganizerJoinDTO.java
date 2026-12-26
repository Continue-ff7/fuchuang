package com.fuchang.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record OrganizerJoinDTO(@NotNull @Valid RegisterFormDTO account,
                               @NotBlank @Pattern(regexp = "[0-9]{6}") String code,
                               @NotBlank @Size(max=30) String city,
                               @NotBlank @Size(max=500) String bio) {}
