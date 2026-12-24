package com.rentease.payments.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.ApiException;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.service.PaymentService;
import com.rentease.payments.service.StripeService;
import com.rentease.util.Fmt;

/** Rent payments API for tenants and owners/managers. HTTP only; the rules are in PaymentService. */
@RestController
public class PaymentsController {
    private static final List<String> DECISIONS = List.of("confirm", "reject", "void");

    private final PaymentService payments;
    private final StripeService stripe;

    public PaymentsController(PaymentService payments, StripeService stripe) {
        this.payments = payments;
        this.stripe = stripe;
    }

    @Endpoint(roles = "tenant")
    @GetMapping("/api/payments/")
    public Map<String, Object> tenantPayments(@CurrentUser User user) {
        List<Ledger> ledgers = payments.tenantLedgers(user.id());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ledgers", ledgers.stream().map(PaymentJson::ledger).toList());
        result.put("history", payments.tenantHistory(user.id()).stream().map(p -> PaymentJson.payment(p, user.id())).toList());
        result.put("utilities", payments.tenantUtilityBills(user.id()).stream().map(PaymentJson::utility).toList());
        result.put("card", Map.of("enabled", stripe.enabled(), "pending", stripe.pending(user.id())));
        return result;
    }

    @Endpoint(roles = {"owner", "manager"})
    @GetMapping("/api/owner/payments/")
    public Map<String, Object> ownerPayments(@CurrentUser User user) {
        List<Ledger> ledgers = payments.runnerLedgers(user.id());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ledgers", ledgers.stream().map(PaymentJson::ledger).toList());
        result.put("pending", payments.pendingForRunner(user.id()).stream().map(p -> PaymentJson.payment(p, user.id())).toList());
        result.put("outstanding", Fmt.money(ledgers.stream().mapToLong(Ledger::balance).sum()));
        return result;
    }

    @Endpoint(roles = {"owner", "manager"})
    @GetMapping("/api/owner/payments/tenancy/{id}/")
    public Map<String, Object> tenancy(@PathVariable String id, @CurrentUser User user) {
        Tenancy tenancy = payments.runnerTenancy(Ids.parse(id), user.id());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ledger", PaymentJson.ledger(payments.ledgerFor(tenancy)));
        result.put("history", payments.tenancyHistory(tenancy.id()).stream().map(p -> PaymentJson.payment(p, user.id())).toList());
        result.put("utilities", payments.tenancyUtilityBills(tenancy.id()).stream().map(PaymentJson::utility).toList());
        result.put("today", Fmt.today());
        return result;
    }

    /** Record money received in person, upfront, or any other way. Counts immediately. */
    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/payments/tenancy/{id}/")
    public ResponseEntity<Map<String, Object>> record(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return ResponseEntity.status(201).body(Map.of("message", payments.record(Ids.parse(id), user, body.form())));
    }

    /** Record that a utility bill was paid outside the app. */
    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/payments/utilities/{id}/paid/")
    public Map<String, Object> utilityPaid(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return Map.of("message", payments.recordUtilityPaid(Ids.parse(id), user, body.form()));
    }

    /** confirm or reject a pending payment, or void a confirmed one. */
    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/payments/{id}/{decision}/")
    public Map<String, Object> decide(@PathVariable String id, @PathVariable String decision, @CurrentUser User user,
            RequestData body) {
        if (!DECISIONS.contains(decision)) throw ApiException.notFound();
        return Map.of("message", payments.decide(Ids.parse(id), decision, user, body.get("reason")));
    }
}
