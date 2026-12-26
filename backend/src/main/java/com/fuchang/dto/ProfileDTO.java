package com.fuchang.dto;

import jakarta.validation.constraints.*;

public record ProfileDTO(@NotBlank @Size(max=30) String nickname,
                         @NotNull @Size(max=30) String city,
                         @NotNull @Size(max=500) String bio,
                         String avatarId, String coverId) {}
