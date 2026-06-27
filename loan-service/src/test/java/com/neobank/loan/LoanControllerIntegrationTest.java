package com.neobank.loan;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neobank.loan.client.AccountServiceClient;
import com.neobank.loan.client.dto.AccountResponse;
import com.neobank.loan.client.dto.ApiResponse;
import com.neobank.loan.dto.request.ApplyLoanRequest;
import com.neobank.loan.dto.request.RejectLoanRequest;
import com.neobank.loan.entity.LoanType;
import com.neobank.loan.repository.LoanApplicationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("LoanController Integration Tests")
class LoanControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private LoanApplicationRepository loanApplicationRepository;

    @MockBean private AccountServiceClient accountServiceClient;

    @BeforeEach
    void setUp() {
        loanApplicationRepository.deleteAll();
    }

    private ApplyLoanRequest buildValidApplyRequest() {
        ApplyLoanRequest request = new ApplyLoanRequest();
        request.setLoanType(LoanType.PERSONAL);
        request.setPrincipalAmount(new BigDecimal("75000"));
        request.setTenureMonths(18);
        request.setDisbursementAccount("40211111111111");
        return request;
    }

    private String applyAndGetRef(String userId) throws Exception {
        String json = mockMvc.perform(post("/api/v1/loans/apply")
                        .header("X-User-Id", userId)
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildValidApplyRequest())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(json).get("data").get("applicationRef").asText();
    }

    // ── Apply ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /apply - CUSTOMER can submit a loan application")
    void apply_asCustomer_succeeds() throws Exception {
        mockMvc.perform(post("/api/v1/loans/apply")
                        .header("X-User-Id", "customer-uuid-1")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildValidApplyRequest())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.emiAmount").exists());
    }

    @Test
    @DisplayName("POST /apply - MANAGER role is forbidden (CUSTOMER only)")
    void apply_asManager_isForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/loans/apply")
                        .header("X-User-Id", "manager-uuid-1")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "mgr@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(buildValidApplyRequest())))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /apply - principal below minimum returns 400 validation error")
    void apply_principalTooLow_returns400() throws Exception {
        ApplyLoanRequest request = buildValidApplyRequest();
        request.setPrincipalAmount(new BigDecimal("500"));   // below 1000 minimum

        mockMvc.perform(post("/api/v1/loans/apply")
                        .header("X-User-Id", "customer-uuid-2")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust2@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
    }

    // ── Approve / Reject RBAC ────────────────────────────────────────────────

    @Test
    @DisplayName("PATCH /{ref}/approve - CUSTOMER role is forbidden (Manager/Admin only)")
    void approve_asCustomer_isForbidden() throws Exception {
        String ref = applyAndGetRef("customer-uuid-3");

        mockMvc.perform(patch("/api/v1/loans/{ref}/approve", ref)
                        .header("X-User-Id", "customer-uuid-3")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust3@neobank.com"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PATCH /{ref}/approve - MANAGER can approve a PENDING application")
    void approve_asManager_succeeds() throws Exception {
        String ref = applyAndGetRef("customer-uuid-4");

        mockMvc.perform(patch("/api/v1/loans/{ref}/approve", ref)
                        .header("X-User-Id", "manager-uuid-2")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "mgr2@neobank.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    // ── The Big One: Full State Machine Enforcement Through Real HTTP ───────

    @Test
    @DisplayName("Disbursing a still-PENDING application (skipping approval) returns 409 CONFLICT")
    void disburse_skippingApproval_returns409() throws Exception {
        String ref = applyAndGetRef("customer-uuid-5");

        mockMvc.perform(post("/api/v1/loans/{ref}/disburse", ref)
                        .header("X-User-Id", "manager-uuid-3")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "mgr3@neobank.com"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    @DisplayName("Approving an already-REJECTED application returns 409 CONFLICT")
    void approve_alreadyRejected_returns409() throws Exception {
        String ref = applyAndGetRef("customer-uuid-6");

        RejectLoanRequest rejectRequest = new RejectLoanRequest();
        rejectRequest.setReason("Credit check failed");

        mockMvc.perform(patch("/api/v1/loans/{ref}/reject", ref)
                        .header("X-User-Id", "manager-uuid-4")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "mgr4@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(rejectRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        // Now try to approve the already-rejected application
        mockMvc.perform(patch("/api/v1/loans/{ref}/approve", ref)
                        .header("X-User-Id", "manager-uuid-4")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "mgr4@neobank.com"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ILLEGAL_STATE_TRANSITION"));
    }

    @Test
    @DisplayName("Full happy path: apply -> approve -> disburse succeeds end to end through real HTTP")
    void fullLifecycle_applyApproveDisburse_succeeds() throws Exception {
        String ref = applyAndGetRef("customer-uuid-7");

        ApiResponse<AccountResponse> creditResponse = new ApiResponse<>();
        creditResponse.setSuccess(true);
        when(accountServiceClient.credit(anyString(), any())).thenReturn(creditResponse);

        mockMvc.perform(patch("/api/v1/loans/{ref}/approve", ref)
                        .header("X-User-Id", "manager-uuid-5")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "mgr5@neobank.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));

        mockMvc.perform(post("/api/v1/loans/{ref}/disburse", ref)
                        .header("X-User-Id", "manager-uuid-5")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "mgr5@neobank.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DISBURSED"));
    }

    // ── Ownership ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("GET /{ref} - non-owner customer is forbidden from viewing another customer's application")
    void getByReference_nonOwner_isForbidden() throws Exception {
        String ref = applyAndGetRef("customer-uuid-8");

        mockMvc.perform(get("/api/v1/loans/{ref}", ref)
                        .header("X-User-Id", "different-customer-uuid")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "other@neobank.com"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /pending - CUSTOMER role is forbidden")
    void getPending_asCustomer_isForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/loans/pending")
                        .header("X-User-Id", "customer-uuid-9")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust9@neobank.com"))
                .andExpect(status().isForbidden());
    }
}
