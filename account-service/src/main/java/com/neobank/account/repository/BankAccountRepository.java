package com.neobank.account.repository;

import com.neobank.account.entity.BankAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import jakarta.persistence.LockModeType;

import java.util.List;
import java.util.Optional;

@Repository
public interface BankAccountRepository extends JpaRepository<BankAccount, Long> {

    Optional<BankAccount> findByAccountNumber(String accountNumber);

    List<BankAccount> findByUserUuid(String userUuid);

    Page<BankAccount> findAll(Pageable pageable);

    boolean existsByAccountNumber(String accountNumber);

    /**
     * Pessimistic write lock variant — kept available for the Transaction Service
     * use case later (debiting/crediting two accounts in one DB transaction benefits
     * from a short-held row lock rather than relying purely on optimistic retry,
     * to avoid repeated retries under high contention on popular accounts).
     * Not used by Account Service's own CRUD endpoints — those rely on @Version.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM BankAccount a WHERE a.accountNumber = :accountNumber")
    Optional<BankAccount> findByAccountNumberForUpdate(String accountNumber);
}
