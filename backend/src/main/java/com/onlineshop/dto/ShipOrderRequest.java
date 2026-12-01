package com.onlineshop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShipOrderRequest(@NotBlank @Size(max = 100) String logisticsCompany,
                               @NotBlank @Size(max = 100) String trackingNo) {
}
