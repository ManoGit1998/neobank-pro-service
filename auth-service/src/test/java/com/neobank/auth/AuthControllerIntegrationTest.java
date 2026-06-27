package com.neobank.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.neobank.auth.dto.request.LoginRequest;
import com.neobank.auth.dto.request.RegisterRequest;
import com.neobank.auth.entity.Role;
import com.neobank.auth.entity.User;
import com.neobank.auth.repository.RefreshTokenRepository;
import com.neobank.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("AuthController Integration Tests")
class AuthControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private UserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;

    // Redis is mocked out — these tests focus on the HTTP + DB layer
    @MockBean private RedisTemplate<String, String> redisTemplate;
    @MockBean private ValueOperations<String, String> valueOperations;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();

        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(redisTemplate.hasKey(anyString())).thenReturn(false);
    }

    // ── Register ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /register - valid payload returns 201 with tokens")
    void register_validPayload_returns201() throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setFirstName("Jane");
        request.setLastName("Smith");
        request.setEmail("jane.smith@neobank.com");
        request.setPassword("Secure@123");
        request.setPhoneNumber("9876543210");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andExpect(jsonPath("$.data.refreshToken").exists())
                .andExpect(jsonPath("$.data.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.data.email").value("jane.smith@neobank.com"));
    }

    @Test
    @DisplayName("POST /register - duplicate email returns 409")
    void register_duplicateEmail_returns409() throws Exception {
        seedUser("existing@neobank.com", "Existing@123");

        RegisterRequest request = new RegisterRequest();
        request.setFirstName("Jane");
        request.setLastName("Smith");
        request.setEmail("existing@neobank.com");
        request.setPassword("Secure@123");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value("USER_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("POST /register - weak password returns 400 with field error")
    void register_weakPassword_returns400() throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setFirstName("Jane");
        request.setLastName("Smith");
        request.setEmail("jane@neobank.com");
        request.setPassword("weak");   // fails pattern + size validation

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.data.password").exists());
    }

    @Test
    @DisplayName("POST /register - invalid email format returns 400")
    void register_invalidEmail_returns400() throws Exception {
        RegisterRequest request = new RegisterRequest();
        request.setFirstName("Jane");
        request.setLastName("Smith");
        request.setEmail("not-an-email");
        request.setPassword("Secure@123");

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.email").exists());
    }

    // ── Login ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /login - correct credentials returns 200 with tokens")
    void login_correctCredentials_returns200() throws Exception {
        seedUser("login.test@neobank.com", "Correct@123");

        LoginRequest request = new LoginRequest();
        request.setEmail("login.test@neobank.com");
        request.setPassword("Correct@123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").exists())
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"));
    }

    @Test
    @DisplayName("POST /login - wrong password returns 401")
    void login_wrongPassword_returns401() throws Exception {
        seedUser("login.test2@neobank.com", "Correct@123");

        LoginRequest request = new LoginRequest();
        request.setEmail("login.test2@neobank.com");
        request.setPassword("WrongPassword@123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("POST /login - non-existent user returns 401 (no info leak)")
    void login_nonExistentUser_returns401() throws Exception {
        LoginRequest request = new LoginRequest();
        request.setEmail("ghost@neobank.com");
        request.setPassword("Whatever@123");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("INVALID_CREDENTIALS"));
    }

    // ── Protected endpoint without token ─────────────────────────────────────

    @Test
    @DisplayName("POST /change-password without Authorization header returns 401/403")
    void changePassword_noToken_returnsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"a\",\"newPassword\":\"Secure@123\"}"))
                .andExpect(status().is4xxClientError());
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private User seedUser(String email, String rawPassword) {
        User user = User.builder()
                .email(email)
                .passwordHash(new BCryptPasswordEncoder(12).encode(rawPassword))
                .firstName("Seed")
                .lastName("User")
                .role(Role.CUSTOMER)
                .isActive(true)
                .build();
        return userRepository.save(user);
    }
}
