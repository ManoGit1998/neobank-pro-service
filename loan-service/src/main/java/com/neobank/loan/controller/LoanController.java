package com.neobank.loan.controller;

import com.neobank.loan.dto.request.ApplyLoanRequest;
import com.neobank.loan.dto.request.RejectLoanRequest;
import com.neobank.loan.dto.response.ApiResponse;
import com.neobank.loan.dto.response.LoanResponse;
import com.neobank.loan.dto.response.PagedResponse;
import com.neobank.loan.security.CurrentUser;
import com.neobank.loan.security.CurrentUserPrincipal;
import com.neobank.loan.service.LoanService;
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

@RestController
@RequestMapping("/api/v1/loans")
@RequiredArgsConstructor
@Tag(name = "Loans", description = "Loan application lifecycle: apply, approve, reject, disburse")
public class LoanController {

    private final LoanService loanService;

    // ── POST /api/v1/loans/apply ─────────────────────────────────────────────
    @PostMapping("/apply")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Submit a new loan application")
    public ResponseEntity<ApiResponse<LoanResponse>> apply(
            @CurrentUser CurrentUserPrincipal currentUser,
            @Valid @RequestBody ApplyLoanRequest request) {

        LoanResponse response = loanService.apply(currentUser, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Loan application submitted", response));
    }

    // ── GET /api/v1/loans/my ──────────────────────────────────────────────────
    @GetMapping("/my")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "View the logged-in customer's own loan applications")
    public ResponseEntity<ApiResponse<PagedResponse<LoanResponse>>> getMyApplications(
            @CurrentUser CurrentUserPrincipal currentUser,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        PagedResponse<LoanResponse> response = loanService.getMyApplications(currentUser, pageable);
        return ResponseEntity.ok(ApiResponse.success("Loan applications retrieved successfully", response));
    }

    // ── GET /api/v1/loans/pending ─────────────────────────────────────────────
    @GetMapping("/pending")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @Operation(summary = "List all PENDING loan applications awaiting review (Manager/Admin only)")
    public ResponseEntity<ApiResponse<PagedResponse<LoanResponse>>> getPendingApplications(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").ascending());   // oldest first — FIFO review queue
        PagedResponse<LoanResponse> response = loanService.getPendingApplications(pageable);
        return ResponseEntity.ok(ApiResponse.success("Pending applications retrieved successfully", response));
    }

    // ── GET /api/v1/loans/{ref} ──────────────────────────────────────────────
    @GetMapping("/{ref}")
    @PreAuthorize("hasAnyRole('CUSTOMER','MANAGER','ADMIN')")
    @Operation(summary = "Get a single loan application by reference (owner, or Manager/Admin)")
    public ResponseEntity<ApiResponse<LoanResponse>> getByReference(
            @CurrentUser CurrentUserPrincipal currentUser,
            @PathVariable String ref) {

        LoanResponse response = loanService.getByReference(currentUser, ref);
        return ResponseEntity.ok(ApiResponse.success("Loan application retrieved successfully", response));
    }

    // ── PATCH /api/v1/loans/{ref}/approve ────────────────────────────────────
    @PatchMapping("/{ref}/approve")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @Operation(summary = "Approve a PENDING loan application (Manager/Admin only)")
    public ResponseEntity<ApiResponse<LoanResponse>> approve(
            @CurrentUser CurrentUserPrincipal reviewer,
            @PathVariable String ref) {

        LoanResponse response = loanService.approve(reviewer, ref);
        return ResponseEntity.ok(ApiResponse.success("Loan application approved", response));
    }

    // ── PATCH /api/v1/loans/{ref}/reject ─────────────────────────────────────
    @PatchMapping("/{ref}/reject")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @Operation(summary = "Reject a PENDING or APPROVED loan application with a reason (Manager/Admin only)")
    public ResponseEntity<ApiResponse<LoanResponse>> reject(
            @CurrentUser CurrentUserPrincipal reviewer,
            @PathVariable String ref,
            @Valid @RequestBody RejectLoanRequest request) {

        LoanResponse response = loanService.reject(reviewer, ref, request);
        return ResponseEntity.ok(ApiResponse.success("Loan application rejected", response));
    }

    // ── POST /api/v1/loans/{ref}/disburse ────────────────────────────────────
    @PostMapping("/{ref}/disburse")
    @PreAuthorize("hasAnyRole('MANAGER','ADMIN')")
    @Operation(summary = "Disburse an APPROVED loan — credits the borrower's account (Manager/Admin only)")
    public ResponseEntity<ApiResponse<LoanResponse>> disburse(@PathVariable String ref) {

        LoanResponse response = loanService.disburse(ref);
        return ResponseEntity.ok(ApiResponse.success("Loan disbursed successfully", response));
    }
}
