package com.rentease.payments.service;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.rentease.http.ApiException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Stripe Checkout through its REST API, in TEST MODE ONLY: live keys and live checkouts are
 * refused, so this can never charge a real card. The card is typed on Stripe's page, never here.
 */
public class StripeClient implements CardCheckout {
    private static final Logger log = LoggerFactory.getLogger(StripeClient.class);
    static final String API = "https://api.stripe.com";
    /** The API version this code was written for, so later changes at Stripe don't affect it. */
    static final String VERSION = "2026-12-16.endive";
    static final String CHECKOUT_PAGE = "https://checkout.stripe.com/";
    /** sk_test_ (secret), rk_test_ (restricted) and rkcs_test_ (a temporary Stripe CLI sandbox). */
    private static final Pattern TEST_KEY = Pattern.compile("^(sk|rk|rkcs)_test_\\w+$");
    private static final Pattern SESSION_ID = Pattern.compile("^cs_test_\\w+$");
    /** Stripe allows 30 minutes to 24 hours. */
    private static final Duration LIFETIME = Duration.ofHours(1);

    private final String key;
    private final String api;
    private final JsonMapper mapper;
    private final HttpClient http;

    public StripeClient(String key, JsonMapper mapper) {
        this(key, mapper, API);
    }

    /** `api` is Stripe's address (tests use a stand-in). */
    StripeClient(String key, JsonMapper mapper, String api) {
        if (!isTestKey(key)) throw new IllegalArgumentException("Only Stripe test keys are allowed.");
        this.key = key;
        this.api = api;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    }

    public static boolean isTestKey(String key) {
        return key != null && TEST_KEY.matcher(key).matches();
    }

    @Override
    public Session create(long amount, String reference, String successUrl, String cancelUrl) {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("mode", "payment");
        form.put("allowed_payment_method_types[0]", "card");
        form.put("line_items[0][quantity]", "1");
        form.put("line_items[0][price_data][currency]", "php");
        form.put("line_items[0][price_data][unit_amount]", String.valueOf(amount));
        form.put("line_items[0][price_data][product_data][name]", "Rent payment (test)");
        form.put("client_reference_id", reference);
        form.put("success_url", successUrl);
        form.put("cancel_url", cancelUrl);
        form.put("expires_at", String.valueOf(Instant.now().plus(LIFETIME).getEpochSecond()));
        String body = form.entrySet().stream().map(e -> encode(e.getKey()) + "=" + encode(e.getValue()))
            .collect(Collectors.joining("&"));
        Session session = send(request("/v1/checkout/sessions")
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body)));
        if (session == null || session.url() == null || !session.url().startsWith(CHECKOUT_PAGE)) {
            log.warn("Stripe did not return a checkout page");
            throw unavailable();
        }
        return session;
    }

    @Override
    public Session find(String id) {
        if (!SESSION_ID.matcher(id).matches()) return null;
        return send(request("/v1/checkout/sessions/" + id).GET());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(api + path)).timeout(Duration.ofSeconds(20))
            .header("Authorization", "Bearer " + key).header("Stripe-Version", VERSION);
    }

    /** The checkout Stripe answers with, or null on a 404. */
    private Session send(HttpRequest.Builder request) {
        HttpResponse<byte[]> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException e) {
            log.warn("Stripe request failed: {}", e.toString());
            throw unavailable();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
        JsonNode json;
        try {
            json = mapper.readTree(response.body());
        } catch (RuntimeException e) {
            log.warn("Stripe answered {} with something other than JSON", response.statusCode());
            throw unavailable();
        }
        if (response.statusCode() == 404) return null;
        if (response.statusCode() / 100 != 2) {
            // Not Stripe's message: it can quote part of the key.
            JsonNode error = json.path("error");
            log.warn("Stripe error {}: {} {} {}", response.statusCode(), error.path("type").asString(""),
                error.path("code").asString(""), error.path("param").asString(""));
            throw unavailable();
        }
        String id = json.path("id").asString("");
        if (json.path("livemode").asBoolean(true) || !SESSION_ID.matcher(id).matches()) {
            log.warn("Refused a Stripe checkout that is not in test mode");
            throw unavailable();
        }
        return new Session(id, json.path("url").asString(null), "paid".equals(json.path("payment_status").asString("")),
            "expired".equals(json.path("status").asString("")), json.path("amount_total").asLong(-1),
            json.path("currency").asString(""), json.path("client_reference_id").asString(""));
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static ApiException unavailable() {
        return ApiException.message(503, "Card payments are unavailable right now. Please try again later.");
    }
}
