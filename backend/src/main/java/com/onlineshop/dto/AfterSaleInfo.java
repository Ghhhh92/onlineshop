package com.onlineshop.dto;

import com.onlineshop.enums.AfterSaleResultType;
import com.onlineshop.enums.AfterSaleStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AfterSaleInfo(Long id, String afterSaleNo, Long orderId, String orderNo,
                            Long orderItemId, Long productId, String productName,
                            BigDecimal price, Integer quantity, Long customerId,
                            String customerUsername, String customerPhone,
                            String title, String description, List<String> images,
                            AfterSaleStatus status, AfterSaleResultType resultType, String resultRemark,
                            BigDecimal refundAmount, String returnTrackingNo,
                            LocalDateTime createTime, LocalDateTime finishTime) {
}
