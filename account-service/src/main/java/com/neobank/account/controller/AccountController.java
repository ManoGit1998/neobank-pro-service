package com.neobank.account.controller;

import com.neobank.account.dto.request.BalanceOperationRequest;
import com.neobank.account.dto.request.CreateAccountRequest;
import com.neobank.account.dto.request.UpdateStatusRequest;
import com.neobank.account.dto.response.AccountResponse;
import com.neobank.account.dto.response.ApiResponse;
import com.neobank.account.dto.response.PagedResponse;
import com.neobank.account.security.CurrentUser;
import com.neobank.account.security.CurrentUserPrincipal;
import com.neobank.account.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
@Tag(name = "Accounts", description = "Bank account management APIs")
public class AccountController {

    private final AccountService accountService;

    // ── POST /api/v1/accounts ────────────────────────────────────────────────
    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Create a new bank account for the logged-in customer")
    public ResponseEntity<ApiResponse<AccountResponse>> createAccount(
            @CurrentUser CurrentUserPrincipal currentUser,
            @Valid @RequestBody CreateAccountRequest request) {

        AccountResponse response = accountService.createAccount(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Account created successfully", response));
    }

    // ── GET /api/v1/accounts/my ──────────────────────────────────────────────
    @GetMapping("/my")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Get all accounts owned by the logged-in customer")
    public ResponseEntity<ApiResponse<List<AccountResponse>>> getMyAccounts(
            @CurrentUser CurrentUserPrincipal currentUser) {

        List<AccountResponse> accounts = accountService.getMyAccounts(currentUser);
        return ResponseEntity.ok(ApiResponse.success("Accounts retrieved successfully", accounts));
    }

    // ── GET /api/v1/accounts/{id} ────────────────────────────────────────────
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('CUSTOMER','MANAGER','ADMIN')")
    @Operation(summary = "Get account details by ID (owner, or Manager/Admin)")
    public ResponseEntity<ApiResponse<AccountResponse>> getAccountById(
            @CurrentUser CurrentUserPrincipal currentUser,
            @PathVariable Long id) {

        AccountResponse response = accountService.getAccountById(currentUser, id);
        return ResponseEntity.ok(ApiResponse.success("Account retrieved successfully", response));
    }

    // ── GET /api/v1/accounts/all ─────────────────────────────────────────────
    @GetMapping("/all")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    @Operation(summary = "List all accounts in the system, paginated (Admin/Manager only)")
    public ResponseEntity<ApiResponse<PagedResponse<AccountResponse>>> getAllAccounts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        PagedResponse<AccountResponse> response = accountService.getAllAccounts(pageable);
        return ResponseEntity.ok(ApiResponse.success("Accounts retrieved successfully", response));
    }

    // ── PATCH /api/v1/accounts/{id}/status ───────────────────────────────────
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN','MANAGER')")
    @Operation(summary = "Freeze, activate, or close an account (Admin/Manager only)")
    public ResponseEntity<ApiResponse<AccountResponse>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateStatusRequest request) {

        AccountResponse response = accountService.updateStatus(id, request);
        return ResponseEntity.ok(ApiResponse.success("Account status updated successfully", response));
    }

    // ── Internal endpoints — called by Transaction Service via Feign, never by the UI ──

    // POST /api/v1/accounts/{accountNumber}/debit
    @PostMapping("/{accountNumber}/debit")
    @PreAuthorize("hasAnyRole('CUSTOMER','MANAGER','ADMIN')")
    @Operation(summary = "[Internal] Debit an account — invoked by Transaction Service during a transfer")
    public ResponseEntity<ApiResponse<AccountResponse>> debit(
            @PathVariable String accountNumber,
            @Valid @RequestBody BalanceOperationRequest request) {

        AccountResponse response = accountService.debit(accountNumber, request);
        return ResponseEntity.ok(ApiResponse.success("Account debited successfully", response));
    }

    // POST /api/v1/accounts/{accountNumber}/credit
    @PostMapping("/{accountNumber}/credit")
    @PreAuthorize("hasAnyRole('CUSTOMER','MANAGER','ADMIN')")
    @Operation(summary = "[Internal] Credit an account — invoked by Transaction Service during a transfer")
    public ResponseEntity<ApiResponse<AccountResponse>> credit(
            @PathVariable String accountNumber,
            @Valid @RequestBody BalanceOperationRequest request) {

        AccountResponse response = accountService.credit(accountNumber, request);
        return ResponseEntity.ok(ApiResponse.success("Account credited successfully", response));
    }
}
