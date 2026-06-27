package com.neobank.transaction.service;

import com.neobank.transaction.dto.request.DepositRequest;
import com.neobank.transaction.dto.request.TransferRequest;
import com.neobank.transaction.dto.response.PagedResponse;
import com.neobank.transaction.dto.response.TransactionResponse;
import com.neobank.transaction.security.CurrentUserPrincipal;
import org.springframework.data.domain.Pageable;

public interface TransactionService {

    TransactionResponse transfer(CurrentUserPrincipal currentUser, String idempotencyKey, TransferRequest request);

    TransactionResponse deposit(CurrentUserPrincipal currentUser, DepositRequest request);

    TransactionResponse getByReference(String transactionRef);

    PagedResponse<TransactionResponse> getMyTransactions(CurrentUserPrincipal currentUser, Pageable pageable);
}
