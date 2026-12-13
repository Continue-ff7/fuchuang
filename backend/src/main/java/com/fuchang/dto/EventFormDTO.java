package com.fuchang.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;
import java.util.List;

public record EventFormDTO(
    @NotBlank @Size(max = 100) String title,
    @NotBlank String category,
    @NotBlank @Size(max = 30) String city,
    @NotBlank @Size(max = 100) String venue,
    @NotBlank @Size(max = 200) String address,
    @NotBlank @Size(max = 4000) String description,
    @NotNull LocalDateTime startsAt,
    @NotNull LocalDateTime endsAt,
    @NotNull LocalDateTime saleStartsAt,
    @NotNull LocalDateTime saleEndsAt,
    @NotEmpty @Size(max = 5) List<@Valid TicketTypeDTO> tickets
) {}
