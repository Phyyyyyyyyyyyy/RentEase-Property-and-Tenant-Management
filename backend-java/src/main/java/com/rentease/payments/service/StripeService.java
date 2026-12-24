package com.rentease.payments.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.config.AppConfig;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.http.Json;
import com.rentease.http.RateLimits;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.payments.repository.PaymentRepository;
import com.rentease.payments.repository.StripeCheckoutRepository;
import com.rentease.util.Fmt;

/**
 * Paying rent by card on Stripe's test page: a demo, no real money moves. Off unless
 * STRIPE_SECRET_KEY holds a Stripe TEST key, and always off where the test wallet is off
 * (MOCK_WALLET, e.g. on the live site): a test card must not settle real rent.
 *
 * 1. start(): opens a Stripe checkout and remembers it as pending. Nothing counts as paid yet.
 * 2. The tenant pays on Stripe's page and comes back to Rent & Payments.
 * 3. sync(): asks Stripe about the tenant's pending checkouts and records the paid ones, once
 *    each. The browser's word is never taken for it. The page also calls this on a later visit,
 *    so a payment still counts if the tenant closed the tab before coming back.
 */
@Service
public class StripeService {
    private static final Logger log = LoggerFactory.getLogger(StripeService.class);
    private static final int MIN_PESOS = 50; // Stripe refuses very small charges
    private static final long MAX_AMOUNT = 50_000_000L; // ₱500,000
    private static final int SYNC_LIMIT = 5;

    private final Db db;
    private final StripeCheckoutRepository checkouts;
    private final PaymentRepository payments;
    private final PaymentService paymentService;
    private final NotificationService notifications;
    private final RateLimits limits;
    private volatile CardCheckout stripe;

    public StripeService(AppConfig config, Json json, Db db, StripeCheckoutRepository checkouts, PaymentRepository payments,
            PaymentService paymentService, NotificationService notifications, RateLimits limits) {
        this.db = db;
        this.checkouts = checkouts;
        this.payments = payments;
        this.paymentService = paymentService;
        this.notifications = notifications;
        this.limits = limits;
        String key = config.stripeSecretKey;
        if (allowed(config)) {
            stripe = new StripeClient(key, json.mapper());
            log.info("card payments: on (Stripe test mode, no real money)");
        } else if (!key.isEmpty() && !config.mockWallet) {
            log.warn("card payments: off, because MOCK_WALLET is off, so test cards can't settle real rent");
        } else if (!key.isEmpty()) {
            // The setting itself is not logged.
            log.warn("card payments: off, because STRIPE_SECRET_KEY is not a Stripe test key (sk_test_...)");
        }
    }

    /** Test cards need a test key, and a site where test money is allowed. */
    public static boolean allowed(AppConfig config) {
        return config.mockWallet && StripeClient.isTestKey(config.stripeSecretKey);
    }

    /** Use a different checkout (tests), or null to turn card payments off. */
    public void useCheckout(CardCheckout checkout) {
        this.stripe = checkout;
    }

    public boolean enabled() {
        return stripe != null;
    }

    /** How many of the tenant's checkouts still need a sync(). */
    public long pending(long tenantId) {
        return enabled() ? checkouts.countPending(tenantId) : 0;
    }

    private CardCheckout require() {
        CardCheckout current = stripe;
        if (current == null) throw ApiException.message(503, "Card payments are not set up.");
        return current;
    }

    /** Starts a rent payment. `site` is this website's address, where Stripe sends the tenant back. Returns Stripe's page. */
    public String start(long tenancyId, User user, Form form, String site) {
        CardCheckout provider = require();
        Tenancy tenancy = paymentService.tenantTenancy(tenancyId, user.id());
        Long amount = form.money("amount", true, MIN_PESOS);
        if (amount != null && amount > MAX_AMOUNT) form.error("amount", "Card payments are limited to ₱500,000 each.");
        form.check();
        if (!paymentService.ledgerFor(tenancy).active()) {
            throw ApiException.fail("Rent payments are unavailable because this tenancy has ended.");
        }
        String userKey = String.valueOf(user.id());
        if (limits.get("cardCheckout").retryAfter(userKey) > 0) {
            throw ApiException.message(429, "You have started a lot of card payments. Please try again in an hour.");
        }
        limits.get("cardCheckout").hit(userKey);
        CardCheckout.Session session = provider.create(amount, String.valueOf(tenancy.id()),
            site + "/payments?card=done", site + "/payments?card=cancelled");
        checkouts.insert(session.id(), tenancy.id(), user.id(), amount, Fmt.nowIso());
        return session.url();
    }

    /** A card payment sync() just recorded. */
    public record Recorded(long paymentId, long amount) {}

    /** Records the tenant's card payments that Stripe confirms. Safe to call any number of times. */
    public List<Recorded> sync(User user) {
        CardCheckout provider = require();
        List<Recorded> recorded = new ArrayList<>();
        for (Row row : checkouts.findPending(user.id(), SYNC_LIMIT)) {
            CardCheckout.Session session = provider.find(row.str("session_id"));
            if (session == null || session.expired()) {
                checkouts.close(row.id(), "expired");
            } else if (session.paid()) {
                Recorded payment = record(row, session, user);
                if (payment != null) recorded.add(payment);
            }
        }
        return recorded;
    }

    private Recorded record(Row row, CardCheckout.Session session, User user) {
        long amount = row.num("amount");
        long tenancyId = row.num("tenancy_id");
        if (session.amount() != amount || !"php".equals(session.currency())
                || !String.valueOf(tenancyId).equals(session.reference())) {
            log.warn("Stripe checkout {} does not match what was started; not recorded", row.id());
            checkouts.close(row.id(), "mismatch");
            return null;
        }
        String now = Fmt.nowIso();
        String reference = "STRIPE-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        Long paymentId = db.tx(() -> {
            // Only the first of two simultaneous syncs gets past this.
            if (!checkouts.close(row.id(), "paid")) return null;
            long id = payments.insertConfirmed(tenancyId, amount, "stripe", reference, Fmt.today(),
                "Paid by card (Stripe test mode)", user.id(), now, "monthly");
            checkouts.linkPayment(row.id(), id);
            return id;
        });
        if (paymentId == null) return null;
        Tenancy tenancy = paymentService.tenantTenancy(tenancyId, user.id());
        String where = tenancy.property().name() + " · " + tenancy.unit().name();
        notifications.notify(tenancy.owner().id(), "payment", Users.displayName(tenancy.tenant()) + " paid " + Fmt.peso(amount)
            + " rent for " + where + " by card (Stripe test mode, no real money).", "/owner/payments");
        notifications.notify(user.id(), "payment", "Your " + Fmt.peso(amount) + " card payment for " + where
            + " was received (Stripe test mode). A receipt is available in your payment history.", "/payments");
        return new Recorded(paymentId, amount);
    }
}
