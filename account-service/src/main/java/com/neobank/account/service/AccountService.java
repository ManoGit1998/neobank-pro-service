package com.neobank.account.service;

import com.neobank.account.dto.request.BalanceOperationRequest;
import com.neobank.account.dto.request.CreateAccountRequest;
import com.neobank.account.dto.request.UpdateStatusRequest;
import com.neobank.account.dto.response.AccountResponse;
import com.neobank.account.dto.response.PagedResponse;
import com.neobank.account.security.CurrentUserPrincipal;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface AccountService {

    AccountResponse createAccount(CurrentUserPrincipal currentUser, CreateAccountRequest request);

    List<AccountResponse> getMyAccounts(CurrentUserPrincipal currentUser);

    AccountResponse getAccountById(CurrentUserPrincipal currentUser, Long accountId);

    PagedResponse<AccountResponse> getAllAccounts(Pageable pageable);

    AccountResponse updateStatus(Long accountId, UpdateStatusRequest request);

    // ── Internal balance mutation APIs (called by Transaction Service via Feign) ──
    AccountResponse debit(String accountNumber, BalanceOperationRequest request);

    AccountResponse credit(String accountNumber, BalanceOperationRequest request);
}
