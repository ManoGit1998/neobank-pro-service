package com.neobank.account.dto.request;

import com.neobank.account.entity.AccountStatus;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class UpdateStatusRequest {

    @NotNull(message = "Status is required")
    private AccountStatus status;

    private String reason;   // optional, e.g. "Suspicious activity reported"
}
