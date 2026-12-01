package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class OrderLogisticsNode {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private String status;
    private String description;
    private LocalDateTime nodeTime;
    private LocalDateTime createTime;
}
