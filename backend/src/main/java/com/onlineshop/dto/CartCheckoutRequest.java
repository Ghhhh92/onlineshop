package com.onlineshop.dto;

import jakarta.validation.constraints.Positive;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class CartCheckoutRequest extends CartSelectionRequest {
    @Positive
    private Long addressId;
}
