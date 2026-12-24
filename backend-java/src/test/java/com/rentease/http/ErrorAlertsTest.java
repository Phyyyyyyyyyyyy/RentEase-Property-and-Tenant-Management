package com.rentease.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.HttpRequestMethodNotSupportedException;

import com.rentease.config.AppConfig;
import com.sun.net.httpserver.HttpServer;

import io.sentry.Sentry;

/** Error alerts, against a stand-in for Sentry on this computer. */
class ErrorAlertsTest {
    private final BlockingQueue<String> received = new LinkedBlockingQueue<>();
    private HttpServer sentry;

    @BeforeEach
    void startStandIn() throws IOException {
        sentry = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        sentry.createContext("/", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            if ("gzip".equals(exchange.getRequestHeaders().getFirst("Content-Encoding"))) {
                try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(body))) {
                    body = in.readAllBytes();
                }
            }
            received.add(new String(body, StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        sentry.start();
    }

    @AfterEach
    void stop() {
        Sentry.close();
        sentry.stop(0);
    }

    private String dsn() {
        return "http://key@127.0.0.1:" + sentry.getAddress().getPort() + "/1";
    }

    private static ResponseEntity<?> fail(String dsn, Exception error) {
        AppConfig config = AppConfig.isolated(dsn == null ? Map.of() : Map.of("SENTRY_DSN", dsn), Path.of("."));
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/profile/");
        req.addParameter("email", "maria@example.com");
        return new ApiErrors(config).unexpected(error, req);
    }

    private static void assertUsualReply(ResponseEntity<?> reply) {
        assertEquals(500, reply.getStatusCode().value());
        assertEquals(Map.of("message", "Something went wrong on the server. Please try again."), reply.getBody());
    }

    @Test
    void offWithoutTheSetting() throws Exception {
        assertUsualReply(fail(null, new IllegalStateException("boom")));
        assertFalse(Sentry.isEnabled());
        assertNull(received.poll(500, TimeUnit.MILLISECONDS));
    }

    @Test
    void sendsOneAlertWithoutPersonalData() throws Exception {
        Exception error = new IllegalStateException("Key (email)=(maria@example.com) already exists",
            new RuntimeException("Maria Santos, 09171234567"));
        assertUsualReply(fail(dsn(), error));
        String alert = received.poll(10, TimeUnit.SECONDS);
        assertTrue(alert != null && alert.contains("IllegalStateException") && alert.contains("ErrorAlertsTest"), alert);
        for (String secret : new String[] {"maria", "Maria", "Santos", "0917", "already exists"}) {
            assertFalse(alert.contains(secret), secret);
        }
        assertNull(received.poll(500, TimeUnit.MILLISECONDS));
    }

    @Test
    void requestsSpringRefusesAreNotAlerts() throws Exception {
        assertUsualReply(fail(dsn(), new HttpRequestMethodNotSupportedException("DELETE")));
        assertNull(received.poll(500, TimeUnit.MILLISECONDS));
    }

    @Test
    void sentryBeingDownDoesNotAffectTheReply() {
        String dsn = dsn();
        sentry.stop(0);
        long start = System.nanoTime();
        assertUsualReply(fail(dsn, new IllegalStateException("boom")));
        assertTrue(System.nanoTime() - start < TimeUnit.SECONDS.toNanos(5));
    }

    @Test
    void aWrongSettingOnlyTurnsAlertsOff() {
        assertUsualReply(fail("not a dsn", new IllegalStateException("boom")));
        assertFalse(new ErrorAlerts(AppConfig.isolated(Map.of("SENTRY_DSN", "https://"), Path.of("."))).isOn());
    }
}
