//package com.neobank.transaction;
//
//import com.fasterxml.jackson.databind.ObjectMapper;
//import com.neobank.transaction.client.AccountOperationsService;
//import com.neobank.transaction.client.dto.AccountResponse;
//import com.neobank.transaction.dto.request.TransferRequest;
//import com.neobank.transaction.kafka.TransactionEventProducer;
//import com.neobank.transaction.repository.TransactionRepository;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.DisplayName;
//import org.junit.jupiter.api.Test;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
//import org.springframework.boot.test.context.SpringBootTest;
//import org.springframework.boot.test.mock.mockito.MockBean;
//import org.springframework.http.MediaType;
//import org.springframework.test.context.ActiveProfiles;
//import org.springframework.test.web.servlet.MockMvc;
//
//import java.math.BigDecimal;
//import java.util.concurrent.CompletableFuture;
//
//import static org.mockito.ArgumentMatchers.any;
//import static org.mockito.ArgumentMatchers.eq;
//import static org.mockito.Mockito.doNothing;
//import static org.mockito.Mockito.when;
//import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
//import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
//
//@SpringBootTest
//@AutoConfigureMockMvc
//@ActiveProfiles("test")
//@DisplayName("TransactionController Integration Tests")
//class TransactionControllerIntegrationTest {
//
//    @Autowired private MockMvc mockMvc;
//    @Autowired private ObjectMapper objectMapper;
//    @Autowired private TransactionRepository transactionRepository;
//
//    // Mock the Feign-backed service and Kafka producer — this test focuses on
//    // HTTP routing, validation, RBAC, and the idempotency-header contract,
//    // not on actually reaching Account Service or a real Kafka broker.
//    @MockBean private AccountOperationsService accountOperationsService;
//    @MockBean private TransactionEventProducer transactionEventProducer;
//
//    @BeforeEach
//    void setUp() {
//        transactionRepository.deleteAll();
//        doNothing().when(transactionEventProducer).publishTransactionEvent(any());
//    }
//
//    private TransferRequest buildValidTransferRequest() {
//        TransferRequest request = new TransferRequest();
//        request.setFromAccount("40211111111111");
//        request.setToAccount("40212222222222");
//        request.setAmount(new BigDecimal("250.00"));
//        request.setCurrency("INR");
//        return request;
//    }
//
//    private AccountResponse mockAccountResponse(String accountNumber) {
//        AccountResponse response = new AccountResponse();
//        response.setAccountNumber(accountNumber);
//        response.setBalance(new BigDecimal("1000.00"));
//        response.setStatus("ACTIVE");
//        return response;
//    }
//
//    // ── Idempotency Header Validation ────────────────────────────────────────
//
//    @Test
//    @DisplayName("POST /transfer - missing X-Idempotency-Key header returns 400")
//    void transfer_missingIdempotencyHeader_returns400() throws Exception {
//        mockMvc.perform(post("/api/v1/transactions/transfer")
//                        .header("X-User-Id", "customer-uuid-1")
//                        .header("X-User-Role", "CUSTOMER")
//                        .header("X-User-Email", "cust@neobank.com")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(objectMapper.writeValueAsString(buildValidTransferRequest())))
//                .andExpect(status().isBadRequest())
//                .andExpect(jsonPath("$.errorCode").value("INVALID_TRANSFER"));
//    }
//
//    @Test
//    @DisplayName("POST /transfer - valid request with idempotency key succeeds")
//    void transfer_withIdempotencyKey_succeeds() throws Exception {
//        when(accountOperationsService.debit(eq("40211111111111"), any(), userId, role, email))
//                .thenReturn(CompletableFuture.completedFuture(mockAccountResponse("40211111111111")));
//        when(accountOperationsService.credit(eq("40212222222222"), any()))
//                .thenReturn(CompletableFuture.completedFuture(mockAccountResponse("40212222222222")));
//
//        mockMvc.perform(post("/api/v1/transactions/transfer")
//                        .header("X-User-Id", "customer-uuid-2")
//                        .header("X-User-Role", "CUSTOMER")
//                        .header("X-User-Email", "cust2@neobank.com")
//                        .header("X-Idempotency-Key", "test-idem-key-001")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(objectMapper.writeValueAsString(buildValidTransferRequest())))
//                .andExpect(status().isCreated())
//                .andExpect(jsonPath("$.data.status").value("SUCCESS"))
//                .andExpect(jsonPath("$.data.transactionRef").value("test-idem-key-001"));
//    }
//
//    @Test
//    @DisplayName("POST /transfer - calling twice with the SAME idempotency key does not double-debit")
//    void transfer_calledTwiceWithSameKey_isIdempotent() throws Exception {
//        when(accountOperationsService.debit(eq("40211111111111"), any(), userId, role, email))
//                .thenReturn(CompletableFuture.completedFuture(mockAccountResponse("40211111111111")));
//        when(accountOperationsService.credit(eq("40212222222222"), any()))
//                .thenReturn(CompletableFuture.completedFuture(mockAccountResponse("40212222222222")));
//
//        TransferRequest request = buildValidTransferRequest();
//
//        // First call
//        mockMvc.perform(post("/api/v1/transactions/transfer")
//                        .header("X-User-Id", "customer-uuid-3")
//                        .header("X-User-Role", "CUSTOMER")
//                        .header("X-User-Email", "cust3@neobank.com")
//                        .header("X-Idempotency-Key", "test-idem-key-002")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(objectMapper.writeValueAsString(request)))
//                .andExpect(status().isCreated());
//
//        // Second call, identical key — should return the SAME stored result,
//        // not attempt to debit/credit again.
//        mockMvc.perform(post("/api/v1/transactions/transfer")
//                        .header("X-User-Id", "customer-uuid-3")
//                        .header("X-User-Role", "CUSTOMER")
//                        .header("X-User-Email", "cust3@neobank.com")
//                        .header("X-Idempotency-Key", "test-idem-key-002")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(objectMapper.writeValueAsString(request)))
//                .andExpect(status().isCreated())
//                .andExpect(jsonPath("$.data.transactionRef").value("test-idem-key-002"));
//
//        // debit/credit should each have fired exactly ONCE total across both HTTP calls
//        org.mockito.Mockito.verify(accountOperationsService, org.mockito.Mockito.times(1))
//                .debit(eq("40211111111111"), any(), userId, role, email);
//        org.mockito.Mockito.verify(accountOperationsService, org.mockito.Mockito.times(1))
//                .credit(eq("40212222222222"), any());
//    }
//
//    // ── RBAC ──────────────────────────────────────────────────────────────────
//
//    @Test
//    @DisplayName("POST /transfer - MANAGER role is forbidden (CUSTOMER only)")
//    void transfer_asManager_isForbidden() throws Exception {
//        mockMvc.perform(post("/api/v1/transactions/transfer")
//                        .header("X-User-Id", "manager-uuid-1")
//                        .header("X-User-Role", "MANAGER")
//                        .header("X-User-Email", "manager@neobank.com")
//                        .header("X-Idempotency-Key", "test-idem-key-003")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(objectMapper.writeValueAsString(buildValidTransferRequest())))
//                .andExpect(status().isForbidden());
//    }
//
//    @Test
//    @DisplayName("POST /deposit - CUSTOMER role is forbidden (Manager/Admin only)")
//    void deposit_asCustomer_isForbidden() throws Exception {
//        var depositRequest = new com.neobank.transaction.dto.request.DepositRequest();
//        depositRequest.setToAccount("40211111111111");
//        depositRequest.setAmount(new BigDecimal("500.00"));
//
//        mockMvc.perform(post("/api/v1/transactions/deposit")
//                        .header("X-User-Id", "customer-uuid-4")
//                        .header("X-User-Role", "CUSTOMER")
//                        .header("X-User-Email", "cust4@neobank.com")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(objectMapper.writeValueAsString(depositRequest)))
//                .andExpect(status().isForbidden());
//    }
//
//    @Test
//    @DisplayName("GET /transactions/{ref} - non-existent reference returns 404")
//    void getByReference_notFound_returns404() throws Exception {
//        mockMvc.perform(get("/api/v1/transactions/{ref}", "nonexistent-ref")
//                        .header("X-User-Id", "customer-uuid-5")
//                        .header("X-User-Role", "CUSTOMER")
//                        .header("X-User-Email", "cust5@neobank.com"))
//                .andExpect(status().isNotFound())
//                .andExpect(jsonPath("$.errorCode").value("TRANSACTION_NOT_FOUND"));
//    }
//
//    @Test
//    @DisplayName("POST /transfer - invalid amount (zero) returns 400 validation error")
//    void transfer_zeroAmount_returns400() throws Exception {
//        TransferRequest request = buildValidTransferRequest();
//        request.setAmount(BigDecimal.ZERO);
//
//        mockMvc.perform(post("/api/v1/transactions/transfer")
//                        .header("X-User-Id", "customer-uuid-6")
//                        .header("X-User-Role", "CUSTOMER")
//                        .header("X-User-Email", "cust6@neobank.com")
//                        .header("X-Idempotency-Key", "test-idem-key-004")
//                        .contentType(MediaType.APPLICATION_JSON)
//                        .content(objectMapper.writeValueAsString(request)))
//                .andExpect(status().isBadRequest())
//                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"));
//    }
//}
