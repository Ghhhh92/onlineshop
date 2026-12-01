package com.onlineshop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddressRequest(
        @NotBlank @Size(max = 100) String receiverName,
        @NotBlank @Size(max = 32) String phone,
        @NotBlank @Size(max = 150) String region,
        @NotBlank @Size(max = 255) String detail,
        Boolean isDefault) {
}
