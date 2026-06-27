package com.neobank.account;

import com.neobank.account.dto.request.BalanceOperationRequest;
import com.neobank.account.entity.AccountStatus;
import com.neobank.account.entity.AccountType;
import com.neobank.account.entity.BankAccount;
import com.neobank.account.repository.BankAccountRepository;
import com.neobank.account.service.AccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The single most important test in this service: proves that @Version-based
 * optimistic locking + @Retryable actually prevents the "lost update" problem
 * under real concurrent writes — not just that the annotations are present.
 *
 * 10 threads simultaneously debit 10 from the same account that starts at 1000.
 * Without correct locking, some debits would silently overwrite others and the
 * final balance would NOT be 1000 - (10 * 10) = 900. With it, every debit is
 * eventually applied (via retry) and the final balance is exactly correct.
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Optimistic Locking Concurrency Test")
class AccountConcurrencyTest {

    @Autowired private AccountService accountService;
    @Autowired private BankAccountRepository bankAccountRepository;

    private String testAccountNumber;

    @BeforeEach
    void setUp() {
        bankAccountRepository.deleteAll();
        BankAccount account = BankAccount.builder()
                .accountNumber("40219999000001")
                .userUuid("concurrency-test-user")
                .accountType(AccountType.SAVINGS)
                .balance(new BigDecimal("1000.00"))
                .currency("INR")
                .status(AccountStatus.ACTIVE)
                .build();
        bankAccountRepository.save(account);
        testAccountNumber = account.getAccountNumber();
    }

    @Test
    @DisplayName("10 concurrent debits of 10 each leave the balance exactly 900 — no lost updates")
    void concurrentDebits_noLostUpdates() throws InterruptedException {
        int threadCount = 10;
        BigDecimal debitAmount = new BigDecimal("10.00");

        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            final int threadIndex = i;
            executor.submit(() -> {
                try {
                    readyLatch.countDown();
                    startLatch.await();   // all threads fire as close to simultaneously as possible

                    BalanceOperationRequest request = new BalanceOperationRequest();
                    request.setAmount(debitAmount);
                    request.setReference("concurrency-test-" + threadIndex);

                    accountService.debit(testAccountNumber, request);
                    successCount.incrementAndGet();
                } catch (Exception e) {
                    failureCount.incrementAndGet();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        readyLatch.await(5, TimeUnit.SECONDS);
        startLatch.countDown();   // release all threads at once
        boolean completed = doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(completed).isTrue();
        assertThat(successCount.get())
                .as("All 10 debits should eventually succeed thanks to @Retryable")
                .isEqualTo(threadCount);
        assertThat(failureCount.get()).isZero();

        BankAccount finalAccount = bankAccountRepository.findByAccountNumber(testAccountNumber).orElseThrow();
        assertThat(finalAccount.getBalance())
                .as("Final balance must reflect ALL 10 debits with no lost updates")
                .isEqualTo(new BigDecimal("900.00"));
    }
}
