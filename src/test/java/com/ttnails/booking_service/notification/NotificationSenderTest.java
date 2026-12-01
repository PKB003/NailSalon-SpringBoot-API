package com.ttnails.booking_service.notification;

import com.ttnails.booking_service.notification.config.NotificationProperties;
import com.ttnails.booking_service.notification.model.NotificationChannel;
import com.ttnails.booking_service.notification.sender.NotificationMessage;
import com.ttnails.booking_service.notification.sender.SmtpEmailSender;
import com.ttnails.booking_service.notification.sender.TwilioSmsSender;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Kiểm tra adapter gửi thật (S5-02) mà không cần dịch vụ ngoài:
 * SMTP dùng server loopback tối giản, Twilio dùng MockRestServiceServer.
 */
class NotificationSenderTest {

    @Test
    void smtpSenderDeliversRenderedMessageToServer() throws Exception {
        try (MiniSmtpServer server = new MiniSmtpServer()) {
            NotificationProperties properties = new NotificationProperties();
            properties.setEmailProvider("SMTP");
            properties.setSmtpHost("127.0.0.1");
            properties.setSmtpPort(server.port());
            properties.setSmtpAuth(false);
            properties.setSmtpStarttls(false);
            properties.setSmtpSsl(false);
            properties.setSmtpTimeoutMs(5_000L);
            properties.setFromEmail("no-reply@ttnails.de");

            new SmtpEmailSender(properties).send(new NotificationMessage(
                    NotificationChannel.EMAIL, "kunde@example.de",
                    "Ihr Termin bei TT Nails", "Hallo Anna, Ihr Termin ist bestätigt.",
                    "BOOKING_CREATED", "BOOKING_CREATED", "BOOKING:1:CREATED:EMAIL"));

            String raw = server.received().get(10, TimeUnit.SECONDS);
            assertThat(raw).contains("To: kunde@example.de");
            assertThat(raw).contains("Subject: Ihr Termin bei TT Nails");
            assertThat(raw).contains("Hallo Anna");
        }
    }

    @Test
    void twilioSenderPostsFormWithBasicAuth() {
        NotificationProperties properties = new NotificationProperties();
        properties.setSmsProvider("TWILIO");
        properties.setTwilioBaseUrl("https://api.twilio.com");
        properties.setTwilioAccountSid("AC123");
        properties.setTwilioAuthToken("secret-token");
        properties.setFromSms("TTNails");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TwilioSmsSender sender = new TwilioSmsSender(properties, builder);

        server.expect(requestTo("https://api.twilio.com/2010-04-01/Accounts/AC123/Messages.json"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", startsWith("Basic ")))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(containsString("To=%2B4915112345678")))
                .andExpect(content().string(containsString("Body=Hallo")))
                .andRespond(withSuccess("{\"sid\":\"SM123\"}", MediaType.APPLICATION_JSON));

        sender.send(new NotificationMessage(NotificationChannel.SMS, "+4915112345678",
                null, "Hallo", "BOOKING_CREATED", "BOOKING_CREATED", "BOOKING:2:CREATED:SMS"));

        server.verify();
    }

    /** SMTP server tối giản: chỉ đủ để JavaMail hoàn tất một phiên gửi. */
    private static final class MiniSmtpServer implements AutoCloseable {

        private final ServerSocket server;
        private final CompletableFuture<String> received = new CompletableFuture<>();

        private MiniSmtpServer() throws IOException {
            this.server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
            Thread thread = new Thread(this::serve, "mini-smtp");
            thread.setDaemon(true);
            thread.start();
        }

        private int port() {
            return server.getLocalPort();
        }

        private CompletableFuture<String> received() {
            return received;
        }

        private void serve() {
            try (Socket socket = server.accept()) {
                socket.setSoTimeout(10_000);
                BufferedReader in = new BufferedReader(new InputStreamReader(
                        socket.getInputStream(), StandardCharsets.UTF_8));
                BufferedWriter out = new BufferedWriter(new OutputStreamWriter(
                        socket.getOutputStream(), StandardCharsets.UTF_8));
                write(out, "220 localhost ESMTP");
                String line;
                boolean inData = false;
                StringBuilder payload = new StringBuilder();
                while ((line = in.readLine()) != null) {
                    if (inData) {
                        if (".".equals(line)) {
                            inData = false;
                            received.complete(payload.toString());
                            write(out, "250 OK queued");
                        } else {
                            payload.append(line).append('\n');
                        }
                        continue;
                    }
                    String command = line.toUpperCase(Locale.ROOT);
                    if (command.startsWith("EHLO") || command.startsWith("HELO")) {
                        write(out, "250-localhost");
                        write(out, "250 OK");
                    } else if (command.startsWith("DATA")) {
                        inData = true;
                        write(out, "354 End data with <CR><LF>.<CR><LF>");
                    } else if (command.startsWith("QUIT")) {
                        write(out, "221 Bye");
                        break;
                    } else {
                        write(out, "250 OK");
                    }
                }
            } catch (IOException ignored) {
                // client đóng kết nối — test đã nhận dữ liệu hoặc sẽ timeout ở assert
            }
        }

        private static void write(BufferedWriter out, String line) throws IOException {
            out.write(line + "\r\n");
            out.flush();
        }

        @Override
        public void close() throws IOException {
            server.close();
        }
    }
}
