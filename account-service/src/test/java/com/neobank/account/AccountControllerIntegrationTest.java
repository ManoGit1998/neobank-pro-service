package com.neobank.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neobank.account.dto.request.CreateAccountRequest;
import com.neobank.account.dto.request.UpdateStatusRequest;
import com.neobank.account.entity.AccountStatus;
import com.neobank.account.entity.AccountType;
import com.neobank.account.entity.BankAccount;
import com.neobank.account.repository.BankAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("AccountController Integration Tests (RBAC via gateway headers)")
class AccountControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private BankAccountRepository bankAccountRepository;

    @BeforeEach
    void setUp() {
        bankAccountRepository.deleteAll();
    }

    // ── Create Account ───────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /accounts - CUSTOMER role can create an account")
    void createAccount_asCustomer_succeeds() throws Exception {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setAccountType(AccountType.SAVINGS);
        request.setCurrency("INR");

        mockMvc.perform(post("/api/v1/accounts")
                        .header("X-User-Id", "customer-uuid-1")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accountNumber").exists())
                .andExpect(jsonPath("$.data.balance").value(0));
    }

    @Test
    @DisplayName("POST /accounts - missing identity headers returns 401/403")
    void createAccount_noHeaders_returnsUnauthorized() throws Exception {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setAccountType(AccountType.SAVINGS);

        mockMvc.perform(post("/api/v1/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("POST /accounts - ADMIN role is rejected (only CUSTOMER can self-create)")
    void createAccount_asAdmin_isForbidden() throws Exception {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setAccountType(AccountType.SAVINGS);

        mockMvc.perform(post("/api/v1/accounts")
                        .header("X-User-Id", "admin-uuid-1")
                        .header("X-User-Role", "ADMIN")
                        .header("X-User-Email", "admin@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    // ── Get My Accounts ───────────────────────────────────────────────────────

    @Test
    @DisplayName("GET /accounts/my - returns only the caller's own accounts")
    void getMyAccounts_returnsOwnAccountsOnly() throws Exception {
        seedAccount("customer-uuid-2", "40219000000001");
        seedAccount("different-customer-uuid", "40219000000002");

        mockMvc.perform(get("/api/v1/accounts/my")
                        .header("X-User-Id", "customer-uuid-2")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust2@neobank.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].accountNumber").value("40219000000001"));
    }

    // ── Get All Accounts (Admin/Manager only) ───────────────────────────────

    @Test
    @DisplayName("GET /accounts/all - CUSTOMER role is forbidden")
    void getAllAccounts_asCustomer_isForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/all")
                        .header("X-User-Id", "customer-uuid-3")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust3@neobank.com"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /accounts/all - ADMIN role succeeds and returns paginated results")
    void getAllAccounts_asAdmin_succeeds() throws Exception {
        seedAccount("some-uuid-1", "40219100000001");
        seedAccount("some-uuid-2", "40219100000002");

        mockMvc.perform(get("/api/v1/accounts/all")
                        .header("X-User-Id", "admin-uuid-2")
                        .header("X-User-Role", "ADMIN")
                        .header("X-User-Email", "admin2@neobank.com"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    @Test
    @DisplayName("GET /accounts/all - MANAGER role succeeds")
    void getAllAccounts_asManager_succeeds() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/all")
                        .header("X-User-Id", "manager-uuid-1")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "manager@neobank.com"))
                .andExpect(status().isOk());
    }

    // ── Update Status (Admin/Manager only) ──────────────────────────────────

    @Test
    @DisplayName("PATCH /accounts/{id}/status - MANAGER can freeze an account")
    void updateStatus_asManager_succeeds() throws Exception {
        BankAccount account = seedAccount("customer-uuid-4", "40219200000001");

        UpdateStatusRequest request = new UpdateStatusRequest();
        request.setStatus(AccountStatus.FROZEN);
        request.setReason("Compliance hold");

        mockMvc.perform(patch("/api/v1/accounts/{id}/status", account.getId())
                        .header("X-User-Id", "manager-uuid-2")
                        .header("X-User-Role", "MANAGER")
                        .header("X-User-Email", "manager2@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FROZEN"));
    }

    @Test
    @DisplayName("PATCH /accounts/{id}/status - CUSTOMER role is forbidden")
    void updateStatus_asCustomer_isForbidden() throws Exception {
        BankAccount account = seedAccount("customer-uuid-5", "40219300000001");

        UpdateStatusRequest request = new UpdateStatusRequest();
        request.setStatus(AccountStatus.FROZEN);

        mockMvc.perform(patch("/api/v1/accounts/{id}/status", account.getId())
                        .header("X-User-Id", "customer-uuid-5")
                        .header("X-User-Role", "CUSTOMER")
                        .header("X-User-Email", "cust5@neobank.com")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private BankAccount seedAccount(String userUuid, String accountNumber) {
        BankAccount account = BankAccount.builder()
                .accountNumber(accountNumber)
                .userUuid(userUuid)
                .accountType(AccountType.SAVINGS)
                .balance(new BigDecimal("1000.00"))
                .currency("INR")
                .status(AccountStatus.ACTIVE)
                .build();
        return bankAccountRepository.save(account);
    }
}
