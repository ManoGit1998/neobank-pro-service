package com.neobank.transaction.controller;

import com.neobank.transaction.dto.request.DepositRequest;
import com.neobank.transaction.dto.request.TransferRequest;
import com.neobank.transaction.dto.response.ApiResponse;
import com.neobank.transaction.dto.response.PagedResponse;
import com.neobank.transaction.dto.response.TransactionResponse;
import com.neobank.transaction.exception.InvalidTransferException;
import com.neobank.transaction.security.CurrentUser;
import com.neobank.transaction.security.CurrentUserPrincipal;
import com.neobank.transaction.service.TransactionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/transactions")
@RequiredArgsConstructor
@Tag(name = "Transactions", description = "Fund transfers, deposits, and transaction history")
public class TransactionController {

    private final TransactionService transactionService;

    private static final String IDEMPOTENCY_HEADER = "X-Idempotency-Key";

    // ── POST /api/v1/transactions/transfer ───────────────────────────────────
    @PostMapping("/transfer")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(
        summary = "Transfer funds between accounts (idempotent)",
        description = "Client MUST supply a unique X-Idempotency-Key header (a UUID) generated " +
                      "before the request. Retrying the exact same request with the same key " +
                      "will NOT result in a duplicate transfer."
    )
    public ResponseEntity<ApiResponse<TransactionResponse>> transfer(
            @CurrentUser CurrentUserPrincipal currentUser,
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidTransferException("X-Idempotency-Key header is required for transfers");
        }

        TransactionResponse response = transactionService.transfer(currentUser, idempotencyKey, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Transfer processed", response));
    }

    // ── POST /api/v1/transactions/deposit ────────────────────────────────────
    @PostMapping("/deposit")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @Operation(summary = "Deposit funds into an account (Manager/Admin only — e.g. branch cash deposit)")
    public ResponseEntity<ApiResponse<TransactionResponse>> deposit(
            @CurrentUser CurrentUserPrincipal currentUser,
            @Valid @RequestBody DepositRequest request) {

        TransactionResponse response = transactionService.deposit(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Deposit processed", response));
    }

    // ── GET /api/v1/transactions/my ──────────────────────────────────────────
    @GetMapping("/my")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Get the logged-in customer's transaction history, paginated")
    public ResponseEntity<ApiResponse<PagedResponse<TransactionResponse>>> getMyTransactions(
            @CurrentUser CurrentUserPrincipal currentUser,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        PagedResponse<TransactionResponse> response = transactionService.getMyTransactions(currentUser, pageable);
        return ResponseEntity.ok(ApiResponse.success("Transactions retrieved successfully", response));
    }

    // ── GET /api/v1/transactions/{ref} ───────────────────────────────────────
    @GetMapping("/{ref}")
    @PreAuthorize("hasAnyRole('CUSTOMER','MANAGER','ADMIN')")
    @Operation(summary = "Get a single transaction by its reference (idempotency key)")
    public ResponseEntity<ApiResponse<TransactionResponse>> getByReference(
            @Parameter(description = "The transaction_ref / idempotency key") @PathVariable String ref) {

        TransactionResponse response = transactionService.getByReference(ref);
        return ResponseEntity.ok(ApiResponse.success("Transaction retrieved successfully", response));
    }
}
