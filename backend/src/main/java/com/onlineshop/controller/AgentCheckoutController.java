package com.onlineshop.controller;

import com.onlineshop.dto.AgentRequests;
import com.onlineshop.service.AgentCheckoutService;
import com.onlineshop.service.AgentIdempotencyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Agent+ 结算会话五个端点。
 */
@RestController
@RequestMapping("/checkout_sessions")
@RequiredArgsConstructor
public class AgentCheckoutController implements AgentApi {

    private final AgentCheckoutService checkoutService;
    private final AgentIdempotencyService idempotency;

    @PostMapping
    public ResponseEntity<Object> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody(required = false) AgentRequests.CheckoutRequest request) {
        return replay(idempotency.execute(key, "POST", "/checkout_sessions", request,
                () -> AgentIdempotencyService.AgentHttpResponse.created(checkoutService.create(request))));
    }

    @PostMapping("/{id}")
    public ResponseEntity<Object> update(
            @PathVariable String id,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody(required = false) AgentRequests.CheckoutRequest request) {
        String path = "/checkout_sessions/" + id;
        return replay(idempotency.execute(key, "POST", path, request,
                () -> AgentIdempotencyService.AgentHttpResponse.ok(checkoutService.update(id, request))));
    }

    @GetMapping("/{id}")
    public Object get(@PathVariable String id) {
        return checkoutService.get(id);
    }

    @PostMapping("/{id}/complete")
    public ResponseEntity<Object> complete(
            @PathVariable String id,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody(required = false) AgentRequests.CompleteRequest request) {
        String path = "/checkout_sessions/" + id + "/complete";
        return replay(idempotency.execute(key, "POST", path, request,
                () -> AgentIdempotencyService.AgentHttpResponse.ok(checkoutService.complete(id, request))));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<Object> cancel(
            @PathVariable String id,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestBody(required = false) Object body) {
        String path = "/checkout_sessions/" + id + "/cancel";
        return replay(idempotency.execute(key, "POST", path, body,
                () -> AgentIdempotencyService.AgentHttpResponse.ok(checkoutService.cancel(id))));
    }

    private static ResponseEntity<Object> replay(AgentIdempotencyService.AgentHttpResponse response) {
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.status());
        if (response.replayed()) {
            builder.header("Idempotent-Replayed", "true");
        }
        return builder.body(response.body());
    }
}
