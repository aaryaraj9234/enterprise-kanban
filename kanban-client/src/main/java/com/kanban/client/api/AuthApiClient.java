package com.kanban.client.api;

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

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * HTTP client for server authentication and current-user profile REST endpoints.
 */
public class AuthApiClient {

    private final String baseUrl;
    private final Duration requestTimeout;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public AuthApiClient(com.kanban.client.config.ClientConfig config) {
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
        String normalized = Objects.requireNonNull(baseUrl, "baseUrl must not be null").trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        this.baseUrl = normalized;
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout must not be null");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    public AuthResponse login(LoginRequest request) {
        return send("POST", "/api/v1/auth/login", request, null, AuthResponse.class);
    }

    public AuthResponse register(RegisterRequest request) {
        return send("POST", "/api/v1/auth/register", request, null, AuthResponse.class);
    }

    public AuthResponse refresh(RefreshTokenRequest request) {
        return send("POST", "/api/v1/auth/refresh", request, null, AuthResponse.class);
    }

    public void logout(String accessToken, RefreshTokenRequest request) {
        send("POST", "/api/v1/auth/logout", request, accessToken, Void.class);
    }

    public ForgotPasswordResponse forgotPassword(ForgotPasswordRequest request) {
        return send("POST", "/api/v1/auth/forgot-password", request, null, ForgotPasswordResponse.class);
    }

    public void resetPassword(ResetPasswordRequest request) {
        send("POST", "/api/v1/auth/reset-password", request, null, Void.class);
    }

    public UserProfileDto getProfile(String accessToken) {
        return send("GET", "/api/v1/users/me", null, accessToken, UserProfileDto.class);
    }

    public UserProfileDto updateProfile(String accessToken, UpdateProfileRequest request) {
        return send("PUT", "/api/v1/users/me", request, accessToken, UserProfileDto.class);
    }

    public void changePassword(String accessToken, ChangePasswordRequest request) {
        send("PUT", "/api/v1/users/me/password", request, accessToken, Void.class);
    }

    private <T> T send(String method, String path, Object body, String accessToken, Class<T> responseType) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .timeout(requestTimeout)
                    .header("Accept", "application/json");

            if (accessToken != null && !accessToken.isBlank()) {
                builder.header("Authorization", "Bearer " + accessToken.trim());
            }

            if (body != null) {
                String json = objectMapper.writeValueAsString(body);
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(json));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }

            HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                if (responseType == Void.class || response.body() == null || response.body().isBlank()) {
                    return null;
                }
                return objectMapper.readValue(response.body(), responseType);
            }
            throw buildApiException(status, response.body());
        } catch (ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(0, null, "Request interrupted while contacting server", ex);
        } catch (IOException ex) {
            throw new ApiException(0, null, "Unable to reach server at " + baseUrl + ": " + ex.getMessage(), ex);
        }
    }

    private ApiException buildApiException(int status, String body) {
        ApiError apiError = tryParseApiError(body);
        if (apiError != null) {
            String message = apiError.message();
            if (apiError.fieldErrors() != null && !apiError.fieldErrors().isEmpty()) {
                String details = apiError.fieldErrors().entrySet().stream()
                        .map(e -> e.getKey() + ": " + e.getValue())
                        .collect(Collectors.joining("; "));
                message = (message == null || message.isBlank()) ? details : message + " (" + details + ")";
            }
            return new ApiException(status, apiError, message != null && !message.isBlank()
                    ? message
                    : "Request failed with status " + status);
        }
        return new ApiException(status, null, "Request failed with HTTP status " + status);
    }

    private ApiError tryParseApiError(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(body, ApiError.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Runtime exception representing an HTTP or transport failure from {@link AuthApiClient}.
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
