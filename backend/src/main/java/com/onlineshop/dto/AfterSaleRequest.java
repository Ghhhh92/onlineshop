package com.onlineshop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AfterSaleRequest(@NotNull @Positive Long orderItemId,
                               @NotBlank @Size(max = 100) String title,
                               @NotBlank @Size(max = 2000) String description,
                               @Size(max = 5) List<@NotBlank @Size(max = 255) String> images) {
}
