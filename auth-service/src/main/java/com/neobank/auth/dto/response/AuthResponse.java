package com.neobank.auth.dto.response;

import com.neobank.auth.entity.Role;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AuthResponse {

    private String accessToken;
    private String refreshToken;

    @Builder.Default
    private String tokenType = "Bearer";

    private long accessTokenExpiresIn;   // milliseconds

    // Basic user info embedded in login response
    private String userUuid;
    private String email;
    private String firstName;
    private String lastName;
    private Role role;
}
