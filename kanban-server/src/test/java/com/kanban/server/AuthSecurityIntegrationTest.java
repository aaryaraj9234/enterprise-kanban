package com.kanban.server;

import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.ChangePasswordRequest;
import com.kanban.common.dto.ForgotPasswordRequest;
import com.kanban.common.dto.ForgotPasswordResponse;
import com.kanban.common.dto.LoginRequest;
import com.kanban.common.dto.RefreshTokenRequest;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.ResetPasswordRequest;
import com.kanban.common.dto.UpdateProfileRequest;
import com.kanban.common.enums.Role;
import com.kanban.server.repository.PasswordResetTokenRepository;
import com.kanban.server.repository.RefreshTokenRepository;
import com.kanban.server.repository.UserRepository;
import com.kanban.server.security.AuthRateLimitFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class AuthSecurityIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private AuthRateLimitFilter authRateLimitFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        passwordResetTokenRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        authRateLimitFilter.resetBuckets();
    }

    @Test
    void protectedEndpointRejectsUnauthenticatedAndInvalidTokens() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"));

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void registerAssignsSuperAdminThenDeveloperAndRejectsDuplicates() throws Exception {
        AuthResponse first = registerUser("alice", "alice@example.com", "StrongPass123!", "Alice Admin");
        assertEquals(Role.SUPER_ADMIN, first.user().systemRole());
        assertNotNull(first.accessToken());
        assertNotNull(first.refreshToken());

        AuthResponse second = registerUser("bob", "bob@example.com", "StrongPass123!", "Bob Dev");
        assertEquals(Role.DEVELOPER, second.user().systemRole());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("ALICE", "alice2@example.com", "StrongPass123!", "Dup User"))))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("charlie", "BOB@example.com", "StrongPass123!", "Dup Email"))))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest("ab", "bad-email", "short", "A"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.username").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void refreshTokenRotatesAndRevokesSessionOnReuse() throws Exception {
        AuthResponse registered = registerUser("rotator", "rotator@example.com", "StrongPass123!", "Token Rotator");

        MvcResult refreshResult = mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(registered.refreshToken()))))
                .andExpect(status().isOk())
                .andReturn();

        AuthResponse rotated = objectMapper.readValue(refreshResult.getResponse().getContentAsString(), AuthResponse.class);
        assertNotEquals(registered.refreshToken(), rotated.refreshToken());

        // Reusing the already-rotated token triggers token-family revocation
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(registered.refreshToken()))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(rotated.refreshToken()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesRefreshTokens() throws Exception {
        AuthResponse registered = registerUser("logger", "logger@example.com", "StrongPass123!", "Logout User");

        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + registered.accessToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(registered.refreshToken()))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(registered.refreshToken()))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void failedLoginsLockAccountAndPasswordResetUnlocksIt() throws Exception {
        registerUser("lockme", "lockme@example.com", "InitialPass123!", "Lockable User");

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new LoginRequest("lockme", "WrongPass123!"))))
                    .andExpect(status().isUnauthorized());
        }

        // 5th failed attempt triggers lockout
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("lockme", "WrongPass123!"))))
                .andExpect(status().isLocked());

        // Correct password is still rejected while locked
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("lockme", "InitialPass123!"))))
                .andExpect(status().isLocked());

        // Forgot password + reset unlocks account
        MvcResult forgotResult = mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ForgotPasswordRequest("lockme@example.com"))))
                .andExpect(status().isOk())
                .andReturn();

        ForgotPasswordResponse forgot = objectMapper.readValue(
                forgotResult.getResponse().getContentAsString(),
                ForgotPasswordResponse.class
        );
        assertNotNull(forgot.devResetToken());

        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResetPasswordRequest(forgot.devResetToken(), "RecoveredPass123!"))))
                .andExpect(status().isOk());

        // Reset token is single-use
        mockMvc.perform(post("/api/v1/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ResetPasswordRequest(forgot.devResetToken(), "AnotherPass123!"))))
                .andExpect(status().isUnauthorized());

        // Login succeeds with new password
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("lockme@example.com", "RecoveredPass123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.accountStatus").value("ACTIVE"));
    }

    @Test
    void authenticatedUserCanManageProfilePasswordAndValidatedAvatar() throws Exception {
        AuthResponse session = registerUser("profile_user", "profile@example.com", "StrongPass123!", "Profile User");
        String bearer = "Bearer " + session.accessToken();

        mockMvc.perform(get("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("profile_user"))
                .andExpect(jsonPath("$.email").value("profile@example.com"));

        mockMvc.perform(put("/api/v1/users/me")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateProfileRequest("Updated Name", "updated@example.com"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Updated Name"))
                .andExpect(jsonPath("$.email").value("updated@example.com"));

        // Reject spoofed image bytes
        MockMultipartFile spoofed = new MockMultipartFile(
                "file",
                "evil.png",
                MediaType.IMAGE_PNG_VALUE,
                "not-a-png".getBytes()
        );
        mockMvc.perform(multipart("/api/v1/users/me/avatar")
                        .file(spoofed)
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isBadRequest());

        // Accept valid PNG magic bytes
        byte[] validPngHeader = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        MockMultipartFile validPng = new MockMultipartFile(
                "file",
                "avatar.png",
                MediaType.IMAGE_PNG_VALUE,
                validPngHeader
        );
        mockMvc.perform(multipart("/api/v1/users/me/avatar")
                        .file(validPng)
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.avatarPath", startsWith("avatars/")));

        // Wrong current password fails
        mockMvc.perform(put("/api/v1/users/me/password")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ChangePasswordRequest("WrongPass123!", "NewStrongPass123!"))))
                .andExpect(status().isUnauthorized());

        // Correct current password succeeds and revokes prior refresh token
        mockMvc.perform(put("/api/v1/users/me/password")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ChangePasswordRequest("StrongPass123!", "NewStrongPass123!"))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RefreshTokenRequest(session.refreshToken()))))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("profile_user", "NewStrongPass123!"))))
                .andExpect(status().isOk());
    }

    private AuthResponse registerUser(String username, String email, String password, String fullName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterRequest(username, email, password, fullName))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readValue(result.getResponse().getContentAsString(), AuthResponse.class);
    }
}
