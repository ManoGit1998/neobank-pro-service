package com.neobank.auth.service;

import com.neobank.auth.dto.request.ChangePasswordRequest;
import com.neobank.auth.dto.request.LoginRequest;
import com.neobank.auth.dto.request.RefreshTokenRequest;
import com.neobank.auth.dto.request.RegisterRequest;
import com.neobank.auth.dto.response.AuthResponse;

public interface AuthService {

    AuthResponse register(RegisterRequest request);

    AuthResponse login(LoginRequest request);

    AuthResponse refreshToken(RefreshTokenRequest request);

    void logout(String accessToken);

    void changePassword(String userUuid, ChangePasswordRequest request);
}
