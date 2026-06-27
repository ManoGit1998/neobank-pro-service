package com.neobank.loan.client;

import com.neobank.loan.client.dto.AccountResponse;
import com.neobank.loan.client.dto.ApiResponse;
import com.neobank.loan.client.dto.BalanceOperationRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Same pattern as Transaction Service's AccountServiceClient — disbursement
 * is simply a credit operation on the borrower's chosen account, reusing
 * Account Service's existing internal credit endpoint rather than building
 * a parallel "give this account money" mechanism.
 */
@FeignClient(
        name = "account-service",
        url = "${app.account-service.url}"
)
public interface AccountServiceClient {

    @PostMapping("/api/v1/accounts/{accountNumber}/credit")
    ApiResponse<AccountResponse> credit(
            @PathVariable("accountNumber") String accountNumber,
            @RequestBody BalanceOperationRequest request
    );
}
