package com.onlineshop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * POST 请求的幂等响应记录。
 */
@Data
@TableName("agent_idempotency")
public class AgentIdempotency {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String idemKey;
    private String requestMethod;
    private String requestPath;
    private String requestHash;
    private Integer responseStatus;
    private String responseBody;
    private LocalDateTime createTime;
}
