package com.ttnails.booking_service.tse.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ttnails.booking_service.tse.config.TseProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * fiskaly SIGN DE client (S3-T10).
 *
 * <p>Chỉ được khởi tạo khi {@code fiskaly.enabled=true}. Endpoint/payload dựa trên
 * fiskaly API v2; <b>phải đối chiếu version API + fixture thật</b> trước khi bật
 * production (docs/tse/tse-design.md §12).</p>
 *
 * <p>Đặc điểm:</p>
 * <ul>
 *   <li>Access token cache trong RAM, refresh khi 401.</li>
 *   <li>Retry timeout/5xx/429 với backoff; <b>luôn dùng cùng {@code tx_id}</b>.</li>
 *   <li>409 → GET transaction hiện có thay vì tạo mới.</li>
 *   <li>Không ném lỗi mạng thô ra ngoài: {@link TseClientException} có mã retryable.</li>
 * </ul>
 */
@Component
@Slf4j
@ConditionalOnProperty(prefix = "fiskaly", name = "enabled", havingValue = "true")
public class FiskalyTseClient implements TseClient {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String AUTH_PATH = "/auth";

    private final TseProperties properties;
    private final RestClient http;
    private final Object tokenLock = new Object();

    private volatile String accessToken;
    private volatile Instant tokenExpiresAt = Instant.EPOCH;

    public FiskalyTseClient(TseProperties properties) {
        if (!properties.hasCredentials()) {
            throw new IllegalStateException(
                    "fiskaly.enabled=true nhưng thiếu FISKALY_API_KEY/API_SECRET/TSS_ID/CLIENT_ID. "
                            + "Xem docs/tse/fiskaly-setup.md.");
        }
        this.properties = properties;
        int timeoutMs = Math.max(properties.getTimeoutMs(), 500);
        // JdkClientHttpRequestFactory dùng java.net.http.HttpClient nên hỗ trợ PATCH
        // (HttpURLConnection của SimpleClientHttpRequestFactory thì không).
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));
        this.http = RestClient.builder()
                .baseUrl(stripTrailingSlash(properties.getBaseUrl()))
                .requestFactory(factory)
                .build();
    }

    @Override
    public void start(UUID txId, TseReceipt receipt) {
        if (receipt == null) {
            throw new TseClientException("TSE_INVALID_RECEIPT", "receipt is null", false);
        }
        Map<String, Object> body = Map.of(
                "state", "ACTIVE",
                "schema", Map.of("standard_v1", Map.of("receipt", toFiskalyReceipt(receipt))));
        RawResponse response = sendWithRetry(HttpMethod.PUT, txPath(txId), body, "TSE_INVALID_RECEIPT");
        if (response.status == 409) {
            // Giao dịch đã tồn tại (retry) — GET để xác nhận, không tạo mới.
            getTransaction(txId);
            return;
        }
        ensureSuccess(response, "TSE_PROVIDER_ERROR");
    }

    @Override
    public TseSignature finish(UUID txId) {
        RawResponse response = sendWithRetry(HttpMethod.PATCH, txPath(txId),
                Map.of("state", "FINISHED"), "TSE_PROVIDER_ERROR");
        if (response.status == 409) {
            response = getTransaction(txId);
        }
        ensureSuccess(response, "TSE_PROVIDER_ERROR");
        return parseSignature(txId, response.body);
    }

    @Override
    public TseProviderStatus status() {
        return new TseProviderStatus(true, properties.hasCredentials(), "FISKALY");
    }

    // ==================== HTTP ====================

    private RawResponse getTransaction(UUID txId) {
        return sendWithRetry(HttpMethod.GET, txPath(txId), null, "TSE_TX_CONFLICT");
    }

    private RawResponse sendWithRetry(HttpMethod method, String path, Object body, String errorCode) {
        int maxAttempts = Math.max(properties.getRetry().getMaxAttempts(), 1);
        long backoff = Math.max(properties.getRetry().getInitialBackoffMs(), 0);
        boolean refreshed = false;
        TseClientException last = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                RawResponse response = send(method, path, body);
                if (response.status == 401 && !refreshed) {
                    invalidateToken();
                    refreshed = true;
                    attempt--;
                    continue;
                }
                if (response.status == 409) {
                    return response;
                }
                if (response.status == 429 || response.status >= 500) {
                    last = new TseClientException(errorCode,
                            "fiskaly HTTP " + response.status + ": " + truncate(response.body), true);
                    sleep(backoff);
                    backoff *= 2;
                    continue;
                }
                return response;
            } catch (ResourceAccessException ex) {
                last = new TseClientException("TSE_TIMEOUT", ex.getMessage(), true, ex);
                sleep(backoff);
                backoff *= 2;
            }
        }
        throw last != null ? last
                : new TseClientException(errorCode, "fiskaly request failed", true);
    }

    private RawResponse send(HttpMethod method, String path, Object body) {
        String token = path.equals(AUTH_PATH) ? null : accessToken();
        RestClient.RequestBodySpec spec = http.method(method).uri(path)
                .headers(headers -> {
                    headers.setContentType(MediaType.APPLICATION_JSON);
                    headers.setAccept(List.of(MediaType.APPLICATION_JSON));
                    if (token != null) {
                        headers.setBearerAuth(token);
                    }
                });
        if (body != null) {
            spec.body(body);
        }
        return spec.exchange((request, response) -> new RawResponse(
                response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)));
    }

    private String accessToken() {
        String cached = accessToken;
        if (cached != null && Instant.now().isBefore(tokenExpiresAt.minusSeconds(30))) {
            return cached;
        }
        synchronized (tokenLock) {
            if (accessToken != null && Instant.now().isBefore(tokenExpiresAt.minusSeconds(30))) {
                return accessToken;
            }
            Map<String, String> body = Map.of(
                    "api_key", properties.getApiKey(),
                    "api_secret", properties.getApiSecret());
            RawResponse response = send(HttpMethod.POST, AUTH_PATH, body);
            if (response.status < 200 || response.status >= 300) {
                throw new TseClientException("TSE_AUTH_FAILED",
                        "fiskaly auth HTTP " + response.status + ": " + truncate(response.body), false);
            }
            JsonNode node = parse(response.body);
            String token = text(node, "access_token");
            if (token == null || token.isBlank()) {
                throw new TseClientException("TSE_AUTH_FAILED",
                        "fiskaly auth response missing access_token", false);
            }
            accessToken = token;
            tokenExpiresAt = expiry(node);
            return token;
        }
    }

    private void invalidateToken() {
        synchronized (tokenLock) {
            accessToken = null;
            tokenExpiresAt = Instant.EPOCH;
        }
    }

    private static Instant expiry(JsonNode node) {
        JsonNode expiresAt = node.get("access_token_expires_at");
        if (expiresAt != null && !expiresAt.isNull()) {
            return Instant.ofEpochSecond(expiresAt.asLong());
        }
        long expiresIn = node.path("expires_in").asLong(300);
        return Instant.now().plusSeconds(Math.max(expiresIn, 60));
    }

    // ==================== Payload mapping ====================

    private static Map<String, Object> toFiskalyReceipt(TseReceipt receipt) {
        List<Map<String, String>> vatAmounts = new ArrayList<>();
        if (receipt.amountsPerVatRate() != null) {
            receipt.amountsPerVatRate().forEach((rate, amount) -> vatAmounts.add(Map.of(
                    "vat_rate", String.valueOf(rate),
                    "amount", amount.gross().toPlainString())));
        }
        List<Map<String, String>> paymentAmounts = new ArrayList<>();
        if (receipt.amountsPerPaymentType() != null) {
            receipt.amountsPerPaymentType().forEach((type, amount) -> paymentAmounts.add(Map.of(
                    "payment_type", type.name(),
                    "amount", amount.toPlainString())));
        }
        Map<String, Object> receiptMap = new LinkedHashMap<>();
        receiptMap.put("receipt_type", receipt.receiptType().name());
        receiptMap.put("currency", receipt.currency() != null ? receipt.currency() : "EUR");
        receiptMap.put("amounts_per_vat_rate", vatAmounts);
        receiptMap.put("amounts_per_payment_type", paymentAmounts);
        return receiptMap;
    }

    private static TseSignature parseSignature(UUID txId, String body) {
        JsonNode node = parse(body);
        String state = text(node, "state");
        JsonNode signature = node.path("signature");
        String value = signature.path("value").asText(null);
        if (value == null && !"FINISHED".equalsIgnoreCase(state)) {
            return TseSignature.pending(txId, "TSE_PENDING",
                    "fiskaly state=" + state + " (signature chưa sẵn sàng)");
        }
        String txNumber = text(node, "tx_number", "tx_revision");
        String serial = text(node, "tss_serial_number", "serial_number");
        String qr = text(node, "qr_code_data", "qr_payload");
        Long counter = signature.hasNonNull("counter") ? signature.get("counter").asLong() : null;
        return new TseSignature(
                txId,
                TseTransactionStatus.SIGNED,
                txNumber,
                serial,
                signature.path("algorithm").asText(null),
                value,
                counter,
                qr,
                Instant.now(),
                null,
                null);
    }

    private static void ensureSuccess(RawResponse response, String errorCode) {
        if (response.status >= 200 && response.status < 300) {
            return;
        }
        boolean retryable = response.status == 429 || response.status >= 500;
        throw new TseClientException(errorCode,
                "fiskaly HTTP " + response.status + ": " + truncate(response.body), retryable);
    }

    private String txPath(UUID txId) {
        return "/tss/" + properties.getTssId()
                + "/client/" + properties.getClientId()
                + "/tx/" + txId;
    }

    private static String text(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && !value.isNull()) {
                return value.asText();
            }
        }
        return null;
    }

    private static JsonNode parse(String body) {
        try {
            return body == null || body.isBlank() ? JSON.createObjectNode() : JSON.readTree(body);
        } catch (Exception ex) {
            throw new TseClientException("TSE_PROVIDER_ERROR", "Cannot parse fiskaly response", false, ex);
        }
    }

    private static void sleep(long millis) {
        if (millis <= 0) return;
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String stripTrailingSlash(String value) {
        return value != null && value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String truncate(String value) {
        if (value == null) return "";
        return value.length() <= 300 ? value : value.substring(0, 300) + "...";
    }

    private record RawResponse(int status, String body) {
    }
}
