package com.neobank.transaction.client;

import com.neobank.transaction.client.dto.AccountResponse;
import com.neobank.transaction.client.dto.ApiResponse;
import com.neobank.transaction.client.dto.BalanceOperationRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

/**
 * Declarative HTTP client for Account Service's internal debit/credit endpoints.
 * `url` is read directly from application.yml (app.account-service.url) rather
 * than via service discovery (Eureka/Consul) — this project doesn't run a
 * discovery server, services find each other via static config + Docker DNS /
 * Kubernetes Service names. In a discovery-based setup, `name` alone would
 * suffice and Spring Cloud LoadBalancer would resolve the URL dynamically.
 */
@FeignClient(
        name = "account-service",
        url = "${app.account-service.url}"
)
public interface AccountServiceClient {

    @PostMapping("/api/v1/accounts/{accountNumber}/debit")
    ApiResponse<AccountResponse> debit(
            @PathVariable("accountNumber") String accountNumber,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role,
            @RequestHeader("X-User-Email") String email,
            @RequestBody BalanceOperationRequest request
    );

    @PostMapping("/api/v1/accounts/{accountNumber}/credit")
    ApiResponse<AccountResponse> credit(
            @PathVariable("accountNumber") String accountNumber,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role,
            @RequestHeader("X-User-Email") String email,
            @RequestBody BalanceOperationRequest request
    );
}
