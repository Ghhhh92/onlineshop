package com.onlineshop.controller;

import com.onlineshop.dto.AgentRequests;
import com.onlineshop.service.AgentCartService;
import com.onlineshop.service.AgentIdempotencyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent+ 购物车四个端点。
 */
@RestController
@RequestMapping("/carts")
@RequiredArgsConstructor
public class AgentCartController implements AgentApi {

    private final AgentCartService cartService;
    private final AgentIdempotencyService idempotency;

    @PostMapping
    public ResponseEntity<Object> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody(required = false) AgentRequests.CartRequest request) {
        return replay(idempotency.execute(key, "POST", "/carts", request,
                () -> AgentIdempotencyService.AgentHttpResponse.created(cartService.create(request))));
    }

    @GetMapping("/{id}")
    public Object get(@PathVariable String id) {
        return cartService.get(id);
    }

    @PutMapping("/{id}")
    public Object update(@PathVariable String id,
                         @Valid @RequestBody(required = false) AgentRequests.CartRequest request) {
        return cartService.update(id, request);
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<Object> cancel(
            @PathVariable String id,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody(required = false) Object body) {
        String path = "/carts/" + id + "/cancel";
        return replay(idempotency.execute(key, "POST", path, body,
                () -> AgentIdempotencyService.AgentHttpResponse.ok(cartService.cancel(id))));
    }

    private static ResponseEntity<Object> replay(AgentIdempotencyService.AgentHttpResponse response) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.status());
        if (response.replayed()) {
            builder.header("Idempotent-Replayed", "true");
        }
        return builder.body(response.body());
    }
}
