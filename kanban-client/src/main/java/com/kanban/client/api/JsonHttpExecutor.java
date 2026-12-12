package com.kanban.client.api;

import com.kanban.common.dto.ApiError;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Shared JSON-over-HTTP request executor and {@link ApiError} mapper for desktop API clients.
 */
final class JsonHttpExecutor {

    private final String baseUrl;
    private final Duration requestTimeout;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    JsonHttpExecutor(String baseUrl, Duration requestTimeout, HttpClient httpClient, ObjectMapper objectMapper) {
        String normalized = Objects.requireNonNull(baseUrl, "baseUrl must not be null").trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        this.baseUrl = normalized;
        this.requestTimeout = Objects.requireNonNull(requestTimeout, "requestTimeout must not be null");
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient must not be null");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    <T> T send(String method, String path, Object body, String accessToken, Class<T> responseType) {
        String raw = executeRaw(method, path, body, accessToken);
        if (responseType == Void.class || raw == null || raw.isBlank()) {
            return null;
        }
        return objectMapper.readValue(raw, responseType);
    }

    <T> T send(String method, String path, Object body, String accessToken, TypeReference<T> responseType) {
        String raw = executeRaw(method, path, body, accessToken);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return objectMapper.readValue(raw, responseType);
    }

    byte[] sendBytes(String method, String path, String accessToken) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .timeout(requestTimeout)
                    .method(method, HttpRequest.BodyPublishers.noBody());
            if (accessToken != null && !accessToken.isBlank()) {
                builder.header("Authorization", "Bearer " + accessToken.trim());
            }
            HttpResponse<byte[]> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                return response.body();
            }
            throw new AuthApiClient.ApiException(
                    response.statusCode(), null, "Export failed with HTTP status " + response.statusCode());
        } catch (AuthApiClient.ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AuthApiClient.ApiException(0, null, "Request interrupted while contacting server", ex);
        } catch (IOException ex) {
            throw new AuthApiClient.ApiException(0, null,
                    "Unable to reach server at " + baseUrl + ": " + ex.getMessage(), ex);
        }
    }

    <T> T sendMultipartFile(
            String path,
            String fieldName,
            String filename,
            String contentType,
            byte[] fileBytes,
            String accessToken,
            Class<T> responseType
    ) {
        String boundary = "----KanbanBoundary" + UUID.randomUUID().toString().replace("-", "");
        String safeName = (filename == null ? "upload.bin" : filename).replace("\"", "_").replace("\r", "").replace("\n", "");
        String resolvedContentType = (contentType == null || contentType.isBlank())
                ? "application/octet-stream"
                : contentType;

        try {
            ByteArrayOutputStream payload = new ByteArrayOutputStream();
            String preamble = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + fieldName + "\"; filename=\"" + safeName + "\"\r\n"
                    + "Content-Type: " + resolvedContentType + "\r\n\r\n";
            payload.write(preamble.getBytes(StandardCharsets.UTF_8));
            payload.write(fileBytes);
            payload.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + path))
                    .timeout(requestTimeout)
                    .header("Accept", "application/json")
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(payload.toByteArray()));
            if (accessToken != null && !accessToken.isBlank()) {
                builder.header("Authorization", "Bearer " + accessToken.trim());
            }

            HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status >= 200 && status < 300) {
                return objectMapper.readValue(response.body(), responseType);
            }
            throw buildApiException(status, response.body());
        } catch (AuthApiClient.ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AuthApiClient.ApiException(0, null, "Request interrupted while uploading file", ex);
        } catch (IOException ex) {
            throw new AuthApiClient.ApiException(0, null,
                    "Unable to reach server at " + baseUrl + ": " + ex.getMessage(), ex);
        }
    }

    private String executeRaw(String method, String path, Object body, String accessToken) {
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
                return response.body();
            }
            throw buildApiException(status, response.body());
        } catch (AuthApiClient.ApiException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AuthApiClient.ApiException(0, null, "Request interrupted while contacting server", ex);
        } catch (IOException ex) {
            throw new AuthApiClient.ApiException(0, null,
                    "Unable to reach server at " + baseUrl + ": " + ex.getMessage(), ex);
        }
    }

    private AuthApiClient.ApiException buildApiException(int status, String body) {
        ApiError apiError = tryParseApiError(body);
        if (apiError != null) {
            String message = apiError.message();
            if (apiError.fieldErrors() != null && !apiError.fieldErrors().isEmpty()) {
                String details = apiError.fieldErrors().entrySet().stream()
                        .map(e -> e.getKey() + ": " + e.getValue())
                        .collect(Collectors.joining("; "));
                message = (message == null || message.isBlank()) ? details : message + " (" + details + ")";
            }
            return new AuthApiClient.ApiException(status, apiError,
                    message != null && !message.isBlank() ? message : "Request failed with status " + status);
        }
        return new AuthApiClient.ApiException(status, null, "Request failed with HTTP status " + status);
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
}
