package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.onlineshop.enums.AfterSaleResultType;
import com.onlineshop.enums.AfterSaleStatus;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class AfterSale {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String afterSaleNo;
    private Long orderId;
    private Long orderItemId;
    private Long customerId;
    private Long productId;
    private String title;
    private String description;
    private String images;
    private AfterSaleStatus status;
    private AfterSaleResultType resultType;
    private String resultRemark;
    private BigDecimal refundAmount;
    private String returnTrackingNo;
    private LocalDateTime createTime;
    private LocalDateTime finishTime;
}
