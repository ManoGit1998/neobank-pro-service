package com.neobank.transaction.repository;

import com.neobank.transaction.entity.Transaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, Long> {

    Optional<Transaction> findByTransactionRef(String transactionRef);

    Page<Transaction> findByInitiatedBy(String initiatedBy, Pageable pageable);

    boolean existsByTransactionRef(String transactionRef);
}
