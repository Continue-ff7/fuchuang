package com.fuchang.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** 复制历史活动时由用户确认新标题与新时间，其余内容从原活动读取。 */
public record CopyEventDTO(
        @NotBlank @Size(max = 100) String title,
        @NotNull LocalDateTime startsAt,
        @NotNull LocalDateTime endsAt,
        @NotNull LocalDateTime saleStartsAt,
        @NotNull LocalDateTime saleEndsAt) {}
