package com.onlineshop.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onlineshop.common.AgentErrors;
import com.onlineshop.entity.AgentIdempotency;
import com.onlineshop.mapper.AgentIdempotencyMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * POST 幂等：同一个 Idempotency-Key 一律重放首次成功响应（不管请求体是否变化）。
 * 单实例内按 key 串行执行，事务覆盖业务改动和幂等记录，失败时一起回滚。
 */
@Service
@RequiredArgsConstructor
public class AgentIdempotencyService {

    private final AgentIdempotencyMapper mapper;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();

    public AgentHttpResponse execute(String key, String method, String path, Object request,
                                     Supplier<AgentHttpResponse> action) {
        validateKey(key);
        String requestHash = hash(method + "\n" + path + "\n" + serialize(request));
        Object lock = locks.computeIfAbsent(key, ignored -> new Object());
        synchronized (lock) {
            return transactionTemplate.execute(status -> {
                AgentIdempotency existing = mapper.selectByKey(key);
                if (existing != null) {
                    return replay(existing);
                }
                AgentHttpResponse response = action.get();
                save(key, method, path, requestHash, response);
                return response;
            });
        }
    }

    private void validateKey(String key) {
        if (key == null || key.isBlank()) {
            throw AgentErrors.invalidParams("$.headers.Idempotency-Key", "POST 请求必须携带 Idempotency-Key");
        }
        if (key.length() > 255) {
            throw AgentErrors.invalidParams("$.headers.Idempotency-Key", "Idempotency-Key 不能超过 255 个字符");
        }
    }

    private AgentHttpResponse replay(AgentIdempotency record) {
        try {
            return new AgentHttpResponse(record.getResponseStatus(),
                    objectMapper.readTree(record.getResponseBody()), true);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("幂等响应无法读取", e);
        }
    }

    private void save(String key, String method, String path, String requestHash,
                      AgentHttpResponse response) {
        AgentIdempotency record = new AgentIdempotency();
        record.setIdemKey(key);
        record.setRequestMethod(method);
        record.setRequestPath(path);
        record.setRequestHash(requestHash);
        record.setResponseStatus(response.status());
        record.setResponseBody(serialize(response.body()));
        record.setCreateTime(LocalDateTime.now());
        mapper.insert(record);
    }

    private String serialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw AgentErrors.invalidParams("body", "请求内容无法解析");
        }
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public record AgentHttpResponse(int status, Object body, boolean replayed) {
        public static AgentHttpResponse created(Object body) {
            return new AgentHttpResponse(201, body, false);
        }

        public static AgentHttpResponse ok(Object body) {
            return new AgentHttpResponse(200, body, false);
        }
    }
}
