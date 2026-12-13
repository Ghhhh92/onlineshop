package com.onlineshop.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.onlineshop.common.AgentErrors;
import com.onlineshop.dto.AgentRequests;
import com.onlineshop.dto.AgentStoredLine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 智能体会话 JSON 快照的读写。
 */
@Service
@RequiredArgsConstructor
public class AgentJsonService {

    private static final TypeReference<List<AgentStoredLine>> LINES = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;

    public String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("智能体会话数据无法保存", e);
        }
    }

    public List<AgentStoredLine> readLines(String json) {
        try {
            return objectMapper.readValue(json, LINES);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("购物车商品快照无法读取", e);
        }
    }

    public AgentRequests.Buyer readBuyer(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, AgentRequests.Buyer.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("买家快照无法读取", e);
        }
    }

    public String hashBody(Object body) {
        return write(body);
    }
}
