package com.neobank.loan.service;

import com.neobank.loan.dto.request.ApplyLoanRequest;
import com.neobank.loan.dto.request.RejectLoanRequest;
import com.neobank.loan.dto.response.LoanResponse;
import com.neobank.loan.dto.response.PagedResponse;
import com.neobank.loan.security.CurrentUserPrincipal;
import org.springframework.data.domain.Pageable;

public interface LoanService {

    LoanResponse apply(CurrentUserPrincipal currentUser, ApplyLoanRequest request);

    LoanResponse approve(CurrentUserPrincipal reviewer, String applicationRef);

    LoanResponse reject(CurrentUserPrincipal reviewer, String applicationRef, RejectLoanRequest request);

    LoanResponse disburse(String applicationRef);

    LoanResponse getByReference(CurrentUserPrincipal currentUser, String applicationRef);

    PagedResponse<LoanResponse> getMyApplications(CurrentUserPrincipal currentUser, Pageable pageable);

    PagedResponse<LoanResponse> getPendingApplications(Pageable pageable);
}
