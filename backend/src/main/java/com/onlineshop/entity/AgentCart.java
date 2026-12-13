package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 智能体购物车，行项目以 JSON 快照保存。
 */
@Data
@TableName("agent_cart")
public class AgentCart {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String publicId;
    private String status;
    private String buyerJson;
    private String linesJson;
    private LocalDateTime expiresAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private LocalDateTime cancelTime;
}
