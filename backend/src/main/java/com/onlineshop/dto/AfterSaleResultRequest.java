package com.onlineshop.dto;

import com.onlineshop.enums.AfterSaleResultType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record AfterSaleResultRequest(@NotNull AfterSaleResultType resultType,
                                     @Size(max = 1000) String remark,
                                     @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal refundAmount,
                                     @Size(max = 100) String returnTrackingNo) {
}
