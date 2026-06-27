package com.neobank.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Optional;
import java.util.UUID;

/**
 * Runs on EVERY request (not tied to a specific route). Attaches a correlation
 * ID so a single request can be traced across Gateway -> Auth/Account/Transaction
 * service logs, and logs basic request/response metadata.
 */
@Component
@Slf4j
public class LoggingGlobalFilter implements GlobalFilter, Ordered {

    private static final String CORRELATION_ID_HEADER = "X-Correlation-Id";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();

        final String correlationId = Optional
                .ofNullable(request.getHeaders().getFirst(CORRELATION_ID_HEADER))
                .filter(id -> !id.isBlank())
                .orElseGet(() -> UUID.randomUUID().toString());

        ServerHttpRequest mutatedRequest = request.mutate()
                .header(CORRELATION_ID_HEADER, correlationId)
                .build();

        long startTime = System.currentTimeMillis();
        log.info("Incoming request: [{}] {} {} - correlationId={}",
                request.getMethod(), request.getURI().getPath(), request.getRemoteAddress(), correlationId);

        return chain.filter(exchange.mutate().request(mutatedRequest).build())
                .doFinally(signalType -> {
                    long duration = System.currentTimeMillis() - startTime;
                    log.info("Completed request: {} - status={} - duration={}ms - correlationId={}",
                            request.getURI().getPath(),
                            exchange.getResponse().getStatusCode(),
                            duration,
                            correlationId);
                });
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;   // run first, before route-specific filters
    }
}
