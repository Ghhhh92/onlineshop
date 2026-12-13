package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 智能体结算会话。
 */
@Data
@TableName("agent_checkout_session")
public class AgentCheckoutSession {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String publicId;
    private String status;
    private String buyerJson;
    private String linesJson;
    private Long totalAmount;
    private Long customerId;
    private Long orderId;
    private String orderNo;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private LocalDateTime completeTime;
    private LocalDateTime cancelTime;
}
