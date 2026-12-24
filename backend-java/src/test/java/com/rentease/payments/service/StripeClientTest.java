package com.rentease.payments.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rentease.http.ApiException;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** What is sent to Stripe and which answers are accepted, against a stand-in on this computer. */
class StripeClientTest {
    private static final String OPEN = """
        {"id":"cs_test_a1","object":"checkout.session","livemode":false,"status":"open","payment_status":"unpaid",
         "amount_total":800000,"currency":"php","client_reference_id":"7","url":"https://checkout.stripe.com/c/pay/cs_test_a1"}""";

    private HttpServer server;
    private int status = 200;
    private String answer = OPEN;
    private String request;
    private String sent;
    private String authorization;
    private String version;

    @BeforeEach
    void startStandIn() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            request = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            version = exchange.getRequestHeaders().getFirst("Stripe-Version");
            sent = URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), StandardCharsets.UTF_8);
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private StripeClient stripe() {
        return new StripeClient("sk_test_abc123", JsonMapper.builder().build(), "http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Test
    void onlyTestKeysAreAccepted() {
        for (String ok : new String[] {"sk_test_abc", "rk_test_abc", "rkcs_test_abc"}) assertTrue(StripeClient.isTestKey(ok), ok);
        for (String bad : new String[] {"sk_live_abc", "rk_live_abc", "pk_test_abc", "", "sk_test_", "sk_test_a\nb", null}) {
            assertFalse(StripeClient.isTestKey(bad), String.valueOf(bad));
        }
        assertThrows(IllegalArgumentException.class, () -> new StripeClient("sk_live_abc", JsonMapper.builder().build()));
    }

    @Test
    void createsACardCheckoutInPesos() {
        CardCheckout.Session s = stripe().create(800_000, "7", "http://site/payments?card=done", "http://site/payments?card=cancelled");
        assertEquals("cs_test_a1", s.id());
        assertFalse(s.paid());
        assertEquals("POST /v1/checkout/sessions", request);
        assertEquals("Bearer sk_test_abc123", authorization);
        assertEquals(StripeClient.VERSION, version);
        for (String part : new String[] {"mode=payment", "&allowed_payment_method_types[0]=card", "[currency]=php", "[unit_amount]=800000",
            "client_reference_id=7", "success_url=http://site/payments?card=done"}) {
            assertTrue(sent.contains(part), part + " in " + sent);
        }
    }

    @Test
    void readsAPaidCheckout() {
        answer = OPEN.replace("unpaid", "paid").replace("\"open\"", "\"complete\"")
            .replace("\"https://checkout.stripe.com/c/pay/cs_test_a1\"", "null");
        CardCheckout.Session s = stripe().find("cs_test_a1");
        assertEquals("GET /v1/checkout/sessions/cs_test_a1", request);
        assertTrue(s.paid());
        assertEquals(800_000, s.amount());
        assertEquals("7", s.reference());
        assertNull(s.url());
    }

    @Test
    void refusesLiveCheckoutsAndOtherPages() {
        answer = OPEN.replace("\"livemode\":false", "\"livemode\":true");
        assertEquals(503, assertThrows(ApiException.class, () -> stripe().find("cs_test_a1")).status());
        answer = OPEN.replace("checkout.stripe.com", "evil.example");
        assertEquals(503, assertThrows(ApiException.class, () -> stripe().create(5000, "7", "a", "b")).status());
    }

    @Test
    void errorsNeverShowStripesMessage() {
        status = 401;
        answer = "{\"error\":{\"type\":\"invalid_request_error\",\"message\":\"Invalid API Key provided: sk_test_***123\"}}";
        ApiException e = assertThrows(ApiException.class, () -> stripe().create(5000, "7", "a", "b"));
        assertEquals(503, e.status());
        assertFalse(e.getMessage().contains("sk_test"));
        status = 404;
        assertNull(stripe().find("cs_test_gone"));
        assertNull(stripe().find("../accounts"));
    }
}
