package com.neobank.auth;

import com.neobank.auth.dto.request.LoginRequest;
import com.neobank.auth.dto.request.RegisterRequest;
import com.neobank.auth.dto.response.AuthResponse;
import com.neobank.auth.entity.RefreshToken;
import com.neobank.auth.entity.Role;
import com.neobank.auth.entity.User;
import com.neobank.auth.exception.InvalidCredentialsException;
import com.neobank.auth.exception.UserAlreadyExistsException;
import com.neobank.auth.repository.UserRepository;
import com.neobank.auth.service.JwtService;
import com.neobank.auth.service.RefreshTokenService;
import com.neobank.auth.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthService Unit Tests")
class AuthServiceImplTest {

    @Mock private UserRepository userRepository;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private PasswordEncoder passwordEncoder;

    @InjectMocks private AuthServiceImpl authService;

    private User mockUser;
    private RefreshToken mockRefreshToken;

    @BeforeEach
    void setUp() {
        mockUser = User.builder()
                .id(1L)
                .uuid("test-uuid-123")
                .email("test@neobank.com")
                .passwordHash("$2a$12$hashedPassword")
                .firstName("John")
                .lastName("Doe")
                .role(Role.CUSTOMER)
                .isActive(true)
                .build();

        mockRefreshToken = RefreshToken.builder()
                .id(1L)
                .token("mock-refresh-token")
                .user(mockUser)
                .expiresAt(LocalDateTime.now().plusDays(7))
                .isRevoked(false)
                .build();
    }

    // ── Register Tests ────────────────────────────────────────────────────────

    @Test
    @DisplayName("Register: success - new user should get tokens")
    void register_success() {
        RegisterRequest request = new RegisterRequest();
        request.setFirstName("John");
        request.setLastName("Doe");
        request.setEmail("test@neobank.com");
        request.setPassword("Test@1234");

        when(userRepository.existsByEmail(anyString())).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$12$hashedPassword");
        when(userRepository.save(any(User.class))).thenReturn(mockUser);
        when(jwtService.generateAccessToken(any(User.class))).thenReturn("mock-access-token");
        when(jwtService.getAccessTokenExpiryMs()).thenReturn(900000L);
        when(refreshTokenService.createRefreshToken(any(User.class))).thenReturn(mockRefreshToken);

        AuthResponse response = authService.register(request);

        assertThat(response).isNotNull();
        assertThat(response.getAccessToken()).isEqualTo("mock-access-token");
        assertThat(response.getRefreshToken()).isEqualTo("mock-refresh-token");
        assertThat(response.getRole()).isEqualTo(Role.CUSTOMER);

        verify(userRepository).existsByEmail("test@neobank.com");
        verify(userRepository).save(any(User.class));
        verify(jwtService).generateAccessToken(any(User.class));
        verify(refreshTokenService).createRefreshToken(any(User.class));
    }

    @Test
    @DisplayName("Register: fail - duplicate email throws UserAlreadyExistsException")
    void register_duplicateEmail_throwsException() {
        RegisterRequest request = new RegisterRequest();
        request.setEmail("existing@neobank.com");

        when(userRepository.existsByEmail("existing@neobank.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(request))
                .isInstanceOf(UserAlreadyExistsException.class)
                .hasMessageContaining("existing@neobank.com");

        verify(userRepository, never()).save(any());
    }

    // ── Login Tests ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("Login: success - valid credentials return tokens")
    void login_success() {
        LoginRequest request = new LoginRequest();
        request.setEmail("test@neobank.com");
        request.setPassword("Test@1234");

        when(userRepository.findByEmail("test@neobank.com")).thenReturn(Optional.of(mockUser));
        when(passwordEncoder.matches("Test@1234", mockUser.getPasswordHash())).thenReturn(true);
        when(jwtService.generateAccessToken(mockUser)).thenReturn("mock-access-token");
        when(jwtService.getAccessTokenExpiryMs()).thenReturn(900000L);
        when(refreshTokenService.createRefreshToken(mockUser)).thenReturn(mockRefreshToken);

        AuthResponse response = authService.login(request);

        assertThat(response).isNotNull();
        assertThat(response.getAccessToken()).isEqualTo("mock-access-token");
        assertThat(response.getEmail()).isEqualTo("test@neobank.com");
    }

    @Test
    @DisplayName("Login: fail - wrong password throws InvalidCredentialsException")
    void login_wrongPassword_throwsException() {
        LoginRequest request = new LoginRequest();
        request.setEmail("test@neobank.com");
        request.setPassword("WrongPassword");

        when(userRepository.findByEmail("test@neobank.com")).thenReturn(Optional.of(mockUser));
        when(passwordEncoder.matches("WrongPassword", mockUser.getPasswordHash())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    @DisplayName("Login: fail - inactive user throws InvalidCredentialsException")
    void login_inactiveUser_throwsException() {
        mockUser.setIsActive(false);
        LoginRequest request = new LoginRequest();
        request.setEmail("test@neobank.com");
        request.setPassword("Test@1234");

        when(userRepository.findByEmail("test@neobank.com")).thenReturn(Optional.of(mockUser));

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class);

        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    @Test
    @DisplayName("Login: fail - unknown email throws InvalidCredentialsException")
    void login_unknownEmail_throwsException() {
        LoginRequest request = new LoginRequest();
        request.setEmail("nobody@neobank.com");
        request.setPassword("Test@1234");

        when(userRepository.findByEmail("nobody@neobank.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(request))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    // ── Logout Tests ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("Logout: success - blacklists token and revokes refresh tokens")
    void logout_success() {
        String accessToken = "valid-access-token";

        when(jwtService.extractUserUuid(accessToken)).thenReturn("test-uuid-123");
        when(userRepository.findByUuid("test-uuid-123")).thenReturn(Optional.of(mockUser));

        authService.logout(accessToken);

        verify(jwtService).blacklistToken(accessToken);
        verify(refreshTokenService).revokeAllTokensForUser(mockUser);
    }
}
