package com.neobank.loan.config;

import feign.RequestInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

/**
 * Same rationale as Transaction Service's FeignConfig: the outgoing Feign
 * call to Account Service needs the original request's X-User-* headers
 * explicitly forwarded, since Feign builds a fresh request from scratch and
 * does not carry them automatically.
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
                return;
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
