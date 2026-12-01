package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class CustomerAddress {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long customerId;
    private String receiverName;
    private String phone;
    private String region;
    private String detail;
    private Boolean isDefault;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
