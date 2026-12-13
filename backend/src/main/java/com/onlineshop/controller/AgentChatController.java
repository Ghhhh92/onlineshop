package com.onlineshop.controller;

import com.onlineshop.dto.AgentRequests;
import com.onlineshop.service.AgentChatService;
import com.onlineshop.service.AgentIdempotencyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent+ 阶段 4：商家智能体问答。
 */
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentChatController implements AgentApi {

    private final AgentChatService chatService;
    private final AgentIdempotencyService idempotency;

    @PostMapping("/chat")
    public ResponseEntity<Object> chat(
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody AgentRequests.ChatRequest request) {
        AgentIdempotencyService.AgentHttpResponse response = idempotency.execute(
                key, "POST", "/api/agent/chat", request,
                () -> AgentIdempotencyService.AgentHttpResponse.ok(chatService.answer(request)));
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.status());
        if (response.replayed()) {
            builder.header("Idempotent-Replayed", "true");
        }
        return builder.body(response.body());
    }
}
