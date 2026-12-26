package com.fuchang.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** 时间字段可全部省略；修改时间时必须同时提交四项，不接收归属、状态或库存。 */
public record UpdateEventDTO(
        @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 100) String venue,
        @NotBlank @Size(max = 200) String address,
        @NotBlank @Size(max = 4000) String description,
        LocalDateTime startsAt,
        LocalDateTime endsAt,
        LocalDateTime saleStartsAt,
        LocalDateTime saleEndsAt,
        LocalDateTime earlyStartsAt,
        LocalDateTime earlyEndsAt,
        String posterId) {
    public UpdateEventDTO(String title, String venue, String address, String description,
                          LocalDateTime start, LocalDateTime end, LocalDateTime opens, LocalDateTime closes,
                          LocalDateTime earlyStart, LocalDateTime earlyEnd) {
        this(title, venue, address, description, start, end, opens, closes, earlyStart, earlyEnd, null);
    }
    public UpdateEventDTO(String title, String venue, String address, String description,
                          LocalDateTime start, LocalDateTime end, LocalDateTime opens, LocalDateTime closes) {
        this(title, venue, address, description, start, end, opens, closes, null, null);
    }

    /** 保留仅修改介绍的调用方式，时间为 null 表示保持原值。 */
    public UpdateEventDTO(String title, String venue, String address, String description) {
        this(title, venue, address, description, null, null, null, null);
    }
}
