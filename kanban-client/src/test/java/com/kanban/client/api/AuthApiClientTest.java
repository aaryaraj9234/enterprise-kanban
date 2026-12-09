package com.kanban.client.api;

import com.kanban.common.dto.ApiError;
import com.kanban.common.dto.AuthResponse;
import com.kanban.common.dto.LoginRequest;
import com.kanban.common.dto.UserProfileDto;
import com.kanban.common.enums.Role;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthApiClientTest {

    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Test
    @SuppressWarnings("unchecked")
    void loginSerializesRequestAndParsesAuthResponse() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        AuthResponse expected = new AuthResponse(
                "jwt-access",
                "opaque-refresh",
                900L,
                new UserProfileDto(1L, "alice", "alice@example.com", "Alice", null, Role.SUPER_ADMIN, "ACTIVE", 0L, Instant.now())
        );

        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(expected));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        AuthApiClient client = new AuthApiClient("http://localhost:8080/", Duration.ofSeconds(5), httpClient, objectMapper);
        AuthResponse actual = client.login(new LoginRequest("alice", "StrongPass123!"));

        assertEquals("jwt-access", actual.accessToken());
        assertEquals("opaque-refresh", actual.refreshToken());
        assertEquals("alice", actual.user().username());

        ArgumentCaptor<HttpRequest> requestCaptor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient).send(requestCaptor.capture(), any(HttpResponse.BodyHandler.class));
        assertEquals("http://localhost:8080/api/v1/auth/login", requestCaptor.getValue().uri().toString());
        assertEquals("POST", requestCaptor.getValue().method());
    }

    @Test
    @SuppressWarnings("unchecked")
    void errorResponseThrowsApiExceptionWithFieldDetails() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        HttpResponse<String> response = mock(HttpResponse.class);

        ApiError error = ApiError.validation(400, "Input validation failed", "/api/v1/auth/register",
                Map.of("password", "Password must be at least 8 characters"));
        when(response.statusCode()).thenReturn(400);
        when(response.body()).thenReturn(objectMapper.writeValueAsString(error));
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        AuthApiClient client = new AuthApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        AuthApiClient.ApiException ex = assertThrows(
                AuthApiClient.ApiException.class,
                () -> client.login(new LoginRequest("a", "b"))
        );

        assertEquals(400, ex.statusCode());
        assertNotNull(ex.apiError());
        assertTrue(ex.getMessage().contains("Input validation failed"));
        assertTrue(ex.getMessage().contains("password"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void ioExceptionIsWrappedInApiException() throws Exception {
        HttpClient httpClient = mock(HttpClient.class);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new IOException("Connection refused"));

        AuthApiClient client = new AuthApiClient("http://localhost:8080", Duration.ofSeconds(5), httpClient, objectMapper);
        AuthApiClient.ApiException ex = assertThrows(
                AuthApiClient.ApiException.class,
                () -> client.getProfile("token")
        );

        assertEquals(0, ex.statusCode());
        assertTrue(ex.getMessage().contains("Unable to reach server"));
    }
}
