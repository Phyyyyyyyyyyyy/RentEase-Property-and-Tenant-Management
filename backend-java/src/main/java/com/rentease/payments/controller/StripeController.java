package com.rentease.payments.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.config.AppConfig;
import com.rentease.http.ClientInfo;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;
import com.rentease.payments.service.StripeService;
import com.rentease.payments.service.StripeService.Recorded;
import com.rentease.util.Fmt;

import jakarta.servlet.http.HttpServletRequest;

/** Paying rent by card on Stripe's test page (demo). HTTP only; the rules are in StripeService. */
@RestController
public class StripeController {
    private final StripeService stripe;
    private final AppConfig config;

    public StripeController(StripeService stripe, AppConfig config) {
        this.stripe = stripe;
        this.config = config;
    }

    @Endpoint(roles = "tenant")
    @PostMapping("/api/payments/stripe/{tenancyId}/checkout/")
    public Map<String, Object> checkout(@PathVariable String tenancyId, @CurrentUser User user, RequestData body,
            HttpServletRequest req) {
        String url = stripe.start(Ids.parse(tenancyId), user, body.form(), site(req));
        return Map.of("url", url, "message", "Taking you to Stripe's test payment page…");
    }

    /** Checks the tenant's unfinished card payments with Stripe and records the paid ones. */
    @Endpoint(roles = "tenant")
    @PostMapping("/api/payments/stripe/sync/")
    public Map<String, Object> sync(@CurrentUser User user) {
        List<Recorded> recorded = stripe.sync(user);
        long total = recorded.stream().mapToLong(Recorded::amount).sum();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("payment_ids", recorded.stream().map(Recorded::paymentId).toList());
        result.put("message", recorded.isEmpty() ? null
            : "Card payment of " + Fmt.peso(total) + " received (Stripe test mode). Your owner has been notified.");
        return result;
    }

    /** This website's address as the tenant's browser sees it. ApiFilter has already checked the Origin header. */
    private String site(HttpServletRequest req) {
        String origin = req.getHeader("Origin");
        return origin != null && !origin.equals("null") ? origin
            : ClientInfo.protocol(req, config) + "://" + req.getHeader("Host");
    }
}
