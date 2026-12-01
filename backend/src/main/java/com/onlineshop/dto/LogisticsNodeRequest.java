package com.onlineshop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record LogisticsNodeRequest(@NotBlank @Size(max = 100) String status,
                                   @NotBlank @Size(max = 500) String description,
                                   LocalDateTime time) {
}
