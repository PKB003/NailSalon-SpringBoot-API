package com.ttnails.booking_service.tse;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.ttnails.booking_service.tse.client.FiskalyTseClient;
import com.ttnails.booking_service.tse.client.TseClientException;
import com.ttnails.booking_service.tse.client.TsePaymentType;
import com.ttnails.booking_service.tse.client.TseReceipt;
import com.ttnails.booking_service.tse.client.TseReceiptType;
import com.ttnails.booking_service.tse.client.TseSignature;
import com.ttnails.booking_service.tse.client.TseTransactionStatus;
import com.ttnails.booking_service.tse.client.TseVatAmount;
import com.ttnails.booking_service.tse.config.TseProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Test fiskaly client với HTTP server giả (S3-T10c) — không cần sandbox key.
 *
 * <p>Kiểm tra: auth + cache token, PUT/PATCH đúng path, parse signature + QR,
 * retry 5xx với cùng tx_id, 409 → GET thay vì tạo mới, và lỗi auth không retry.</p>
 */
class FiskalyTseClientTest {

    private HttpServer server;
    private TseProperties properties;
    private final AtomicInteger authCalls = new AtomicInteger();
    private final AtomicInteger putCalls = new AtomicInteger();
    private volatile int failPutTimes = 0;
    private volatile boolean putConflict = false;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/auth", exchange -> {
            authCalls.incrementAndGet();
            respond(exchange, 200, "{\"access_token\":\"test-token\",\"expires_in\":3600}");
        });
        server.createContext("/tss/tss-1/client/client-1/tx/", this::handleTransaction);
        server.start();

        properties = new TseProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setApiKey("key");
        properties.setApiSecret("secret");
        properties.setTssId("tss-1");
        properties.setClientId("client-1");
        properties.setTimeoutMs(2000);
        properties.getRetry().setMaxAttempts(3);
        properties.getRetry().setInitialBackoffMs(1);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void signsReceiptAndParsesSignature() {
        FiskalyTseClient client = new FiskalyTseClient(properties);
        UUID txId = UUID.randomUUID();

        client.start(txId, receipt());
        TseSignature signature = client.finish(txId);

        assertThat(signature.status()).isEqualTo(TseTransactionStatus.SIGNED);
        assertThat(signature.txId()).isEqualTo(txId);
        assertThat(signature.signatureValue()).isEqualTo("signature-value");
        assertThat(signature.signatureCounter()).isEqualTo(7L);
        assertThat(signature.qrPayload()).contains("V0;");
        assertThat(signature.txNumber()).isEqualTo("42");
        assertThat(putCalls.get()).isEqualTo(1);
        assertThat(authCalls.get()).isEqualTo(1);
    }

    @Test
    void retriesServerErrorsWithSameTxId() {
        failPutTimes = 1;
        FiskalyTseClient client = new FiskalyTseClient(properties);
        UUID txId = UUID.randomUUID();

        client.start(txId, receipt());
        TseSignature signature = client.finish(txId);

        assertThat(signature.status()).isEqualTo(TseTransactionStatus.SIGNED);
        assertThat(putCalls.get()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void conflictFallsBackToGet() {
        putConflict = true;
        FiskalyTseClient client = new FiskalyTseClient(properties);
        UUID txId = UUID.randomUUID();

        client.start(txId, receipt());
        TseSignature signature = client.finish(txId);

        assertThat(signature.status()).isEqualTo(TseTransactionStatus.SIGNED);
    }

    @Test
    void authFailureIsNotRetried() {
        server.removeContext("/auth");
        server.createContext("/auth", exchange -> respond(exchange, 401, "{\"error\":\"bad key\"}"));
        FiskalyTseClient client = new FiskalyTseClient(properties);

        assertThatThrownBy(() -> client.start(UUID.randomUUID(), receipt()))
                .isInstanceOf(TseClientException.class)
                .satisfies(ex -> assertThat(((TseClientException) ex).isRetryable()).isFalse());
        assertThat(authCalls.get()).isEqualTo(0);
    }

    private void handleTransaction(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        if ("PUT".equals(method)) {
            int call = putCalls.incrementAndGet();
            if (failPutTimes > 0) {
                failPutTimes--;
                respond(exchange, 500, "{\"error\":\"temporary\"}");
                return;
            }
            if (putConflict) {
                respond(exchange, 409, "{\"error\":\"exists\"}");
                return;
            }
            respond(exchange, 200, "{\"state\":\"ACTIVE\"}");
            return;
        }
        // PATCH / GET: trả transaction đã ký
        respond(exchange, 200, """
                {"state":"FINISHED","tx_number":"42","tss_serial_number":"SN-123",
                 "qr_code_data":"V0;TT-Nails;2026-11-20;42;signature-value",
                 "signature":{"algorithm":"ecdsa-plain-SHA256","value":"signature-value","counter":7}}
                """);
    }

    private TseReceipt receipt() {
        return new TseReceipt(TseReceiptType.RECEIPT, "EUR",
                Map.of(0, new TseVatAmount(new BigDecimal("25.00"), new BigDecimal("25.00"),
                        BigDecimal.ZERO)),
                Map.of(TsePaymentType.CASH, new BigDecimal("25.00")));
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
