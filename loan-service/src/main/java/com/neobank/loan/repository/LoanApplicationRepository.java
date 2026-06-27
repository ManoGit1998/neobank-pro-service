package com.neobank.loan.repository;

import com.neobank.loan.entity.LoanApplication;
import com.neobank.loan.entity.LoanStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {

    Optional<LoanApplication> findByApplicationRef(String applicationRef);

    Page<LoanApplication> findByApplicantUuid(String applicantUuid, Pageable pageable);

    Page<LoanApplication> findByStatus(LoanStatus status, Pageable pageable);
}
