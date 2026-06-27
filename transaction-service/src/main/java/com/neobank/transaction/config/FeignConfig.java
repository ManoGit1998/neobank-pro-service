package com.neobank.transaction.config;

import feign.RequestInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

/**
 * Without this, a Feign call to Account Service would NOT carry the original
 * X-User-Id/X-User-Role/X-User-Email headers — Feign builds a brand new
 * outgoing request from scratch. Account Service's UserHeaderAuthFilter
 * requires those headers to authorize the debit/credit call, so they must be
 * explicitly propagated here.
 */
@Configuration
public class FeignConfig {

    private static final List<String> HEADERS_TO_FORWARD = List.of(
            "X-User-Id", "X-User-Role", "X-User-Email", "X-Correlation-Id"
    );

    @Bean
    public RequestInterceptor forwardUserHeadersInterceptor() {
        return requestTemplate -> {
            ServletRequestAttributes attributes =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();

            if (attributes == null) {
                return;   // e.g. called from a non-HTTP context like a scheduled job
            }

            HttpServletRequest request = attributes.getRequest();

            for (String headerName : HEADERS_TO_FORWARD) {
                String value = request.getHeader(headerName);
                if (value != null) {
                    requestTemplate.header(headerName, value);
                }
            }
        };
    }
}
