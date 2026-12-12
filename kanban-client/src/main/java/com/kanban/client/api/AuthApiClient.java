package com.kanban.client.api;

import com.kanban.client.config.ClientConfig;
import com.kanban.common.dto.ApiError;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.ChangePasswordRequest;
import com.kanban.common.dto.ForgotPasswordRequest;
import com.kanban.common.dto.ForgotPasswordResponse;
import com.kanban.common.dto.LoginRequest;
import com.kanban.common.dto.RefreshTokenRequest;
import com.kanban.common.dto.RegisterRequest;
import com.kanban.common.dto.ResetPasswordRequest;
import com.kanban.common.dto.UpdateProfileRequest;
import com.kanban.common.dto.UserProfileDto;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * HTTP client for server authentication and current-user profile REST endpoints.
 */
public class AuthApiClient {

    private final JsonHttpExecutor http;

    public AuthApiClient(ClientConfig config) {
        this(
                config.serverBaseUrl(),
                Duration.ofSeconds(config.requestTimeoutSeconds()),
                HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(config.connectTimeoutSeconds()))
                        .build(),
                JsonMapper.builder().build()
        );
    }

    public AuthApiClient(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        this.http = new JsonHttpExecutor(baseUrl, requestTimeout, httpClient, objectMapper);
    }

    public AuthResponse login(LoginRequest request) {
        return http.send("POST", "/api/v1/auth/login", request, null, AuthResponse.class);
    }

    public AuthResponse register(RegisterRequest request) {
        return http.send("POST", "/api/v1/auth/register", request, null, AuthResponse.class);
    }

    public AuthResponse refresh(RefreshTokenRequest request) {
        return http.send("POST", "/api/v1/auth/refresh", request, null, AuthResponse.class);
    }

    public void logout(String accessToken, RefreshTokenRequest request) {
        http.send("POST", "/api/v1/auth/logout", request, accessToken, Void.class);
    }

    public ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request) {
        return http.send("POST", "/api/v1/auth/forgot-password", request, null, ForgotPasswordResponse.class);
    }

    public void resetPassword(ResetPasswordRequest request) {
        http.send("POST", "/api/v1/auth/reset-password", request, null, Void.class);
    }

    public UserProfileDto getProfile(String accessToken) {
        return http.send("GET", "/api/v1/users/me", null, accessToken, UserProfileDto.class);
    }

    public UserProfileDto updateProfile(String accessToken, UpdateProfileRequest request) {
        return http.send("PUT", "/api/v1/users/me", request, accessToken, UserProfileDto.class);
    }

    public void changePassword(String accessToken, ChangePasswordRequest request) {
        http.send("PUT", "/api/v1/users/me/password", request, accessToken, Void.class);
    }

    public UserProfileDto uploadAvatar(String accessToken, String filename, String contentType, byte[] bytes) {
        return http.sendMultipartFile(
                "/api/v1/users/me/avatar",
                "file",
                filename,
                contentType,
                bytes,
                accessToken,
                UserProfileDto.class
        );
    }

    /**
     * Runtime exception representing an HTTP or transport failure from client API calls.
     */
    public static class ApiException extends RuntimeException {

        private final int statusCode;
        private final ApiError apiError;

        public ApiException(int statusCode, ApiError apiError, String message) {
            super(message);
            this.statusCode = statusCode;
            this.apiError = apiError;
        }

        public ApiException(int statusCode, ApiError apiError, String message, Throwable cause) {
            super(message, cause);
            this.statusCode = statusCode;
            this.apiError = apiError;
        }

        public int statusCode() {
            return statusCode;
        }

        public ApiError apiError() {
            return apiError;
        }
    }
}
