package com.rentease;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.rentease.config.AppConfig;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.payments.service.CardCheckout;
import com.rentease.payments.service.StripeService;
import com.rentease.support.ApiTest;
import com.rentease.support.Client;
import com.rentease.support.Response;
import com.rentease.util.Fmt;

/** Paying rent by card (Stripe test mode), with a stand-in for Stripe. */
class StripeTest extends ApiTest {
    /** Keeps checkouts in memory; the test decides what has been paid. */
    static class FakeStripe implements CardCheckout {
        final Map<String, Session> sessions = new HashMap<>();
        String successUrl;
        boolean down;

        @Override
        public synchronized Session create(long amount, String reference, String success, String cancel) {
            successUrl = success;
            String id = "cs_test_" + (sessions.size() + 1);
            Session s = new Session(id, "https://checkout.stripe.com/c/pay/" + id, false, false, amount, "php", reference);
            sessions.put(id, s);
            return s;
        }

        @Override
        public synchronized Session find(String id) {
            if (down) throw ApiException.message(503, "Card payments are unavailable right now. Please try again later.");
            return sessions.get(id);
        }

        void set(String id, boolean paid, boolean expired, long amount) {
            Session s = sessions.get(id);
            sessions.put(id, new Session(id, null, paid, expired, amount, s.currency(), s.reference()));
        }
    }

    @Autowired
    StripeService stripe;

    FakeStripe fake;
    Row owner;
    Row tenant;
    Row otherTenant;
    Row tenancy;

    @BeforeEach
    void setUp() {
        fake = new FakeStripe();
        stripe.useCheckout(fake);
        owner = makeUser("owner", "owner");
        tenant = makeUser("tenant", "tenant");
        otherTenant = makeUser("other", "tenant");
        Row unit = makeUnit(makeProperty(owner, "Lahug Apartments"), "101", 8000, "occupied");
        tenancy = makeApplication(tenant, unit, "status", "approved", "approved_at", Fmt.today() + "T02:00:00.000Z");
        client.login(tenant);
    }

    static boolean allowed(Map<String, String> env) {
        return StripeService.allowed(AppConfig.isolated(env, Path.of(".")));
    }

    @Test
    void testCardsAreRefusedWhereTestMoneyIsOff() {
        String key = "sk_test_" + "a".repeat(24);
        assertThat(allowed(Map.of("STRIPE_SECRET_KEY", key))).isTrue();
        assertThat(allowed(Map.of())).isFalse();
        assertThat(allowed(Map.of("STRIPE_SECRET_KEY", key.replace("test", "live")))).isFalse();
        assertThat(allowed(Map.of("STRIPE_SECRET_KEY", key, "MOCK_WALLET", "false"))).isFalse();
        assertThat(allowed(Map.of("STRIPE_SECRET_KEY", key, "DATABASE_URL", "postgresql://db"))).isFalse();
        assertThat(allowed(Map.of("STRIPE_SECRET_KEY", key, "RENDER", "true"))).isFalse();
    }

    @AfterEach
    void tearDown() {
        stripe.useCheckout(null);
    }

    Response start(Object amount) {
        return client.post("/payments/stripe/" + tenancy.id() + "/checkout/", map("amount", amount));
    }

    Response sync() {
        return client.post("/payments/stripe/sync/", map());
    }

    long payments() {
        return count("SELECT COUNT(*) AS n FROM payments");
    }

    @Test
    void offWithoutAKey() {
        stripe.useCheckout(null);
        assertThat(client.get("/payments/").bool("card.enabled")).isFalse();
        assertThat(start("8000").status()).isEqualTo(503);
        assertThat(sync().status()).isEqualTo(503);
        assertThat(count("SELECT COUNT(*) AS n FROM stripe_checkouts")).isZero();
    }

    @Test
    void startingACheckoutPaysNothing() {
        Response res = start("8000");
        assertThat(res.status()).as(res.text()).isEqualTo(200);
        assertThat(res.str("url")).startsWith("https://checkout.stripe.com/");
        assertThat(fake.successUrl).isEqualTo("http://127.0.0.1:" + port + "/payments?card=done");
        assertThat(sync().size("payment_ids")).isZero(); // coming back without paying
        assertThat(payments()).isZero();
        Response page = client.get("/payments/");
        assertThat(page.num("card.pending")).isEqualTo(1);
        assertThat(page.str("ledgers.0.balance")).isEqualTo("8000.00");
    }

    @Test
    void aPaidCheckoutCountsOnceWithAReceiptAndNotifications() {
        start("8000");
        fake.set("cs_test_1", true, false, 800_000);
        Response first = sync();
        assertThat(first.size("payment_ids")).isEqualTo(1);
        assertThat(first.str("message")).contains("₱8,000").contains("test mode");
        assertThat(sync().size("payment_ids")).isZero();
        assertThat(payments()).isEqualTo(1);

        Response page = client.get("/payments/");
        assertThat(page.str("ledgers.0.balance")).isEqualTo("0.00");
        assertThat(page.str("history.0.method_display")).isEqualTo("Card (Stripe test)");
        assertThat(page.str("history.0.status")).isEqualTo("confirmed");
        assertThat(page.num("card.pending")).isZero();
        Response receipt = client.get("/payments/" + first.num("payment_ids.0") + "/receipt/");
        assertThat(receipt.status()).isEqualTo(200);
        assertThat(receipt.str("receipt.method_display")).isEqualTo("Card (Stripe test)");
        assertThat(count("SELECT COUNT(*) AS n FROM notifications WHERE user_id = ? AND message LIKE '%by card%'", owner.id())).isEqualTo(1);
        // The sandbox wallets are not involved.
        assertThat(count("SELECT COUNT(*) AS n FROM wallet_transactions")).isZero();
    }

    @Test
    void twoChecksAtOnceRecordOnePayment() {
        start("8000");
        fake.set("cs_test_1", true, false, 800_000);
        List<CompletableFuture<Response>> both = List.of(CompletableFuture.supplyAsync(this::sync), CompletableFuture.supplyAsync(this::sync));
        assertThat(both.stream().mapToInt(f -> f.join().size("payment_ids")).sum()).isEqualTo(1);
        assertThat(payments()).isEqualTo(1);
    }

    @Test
    void aDifferentAmountIsNotRecorded() {
        start("8000");
        fake.set("cs_test_1", true, false, 100);
        assertThat(sync().size("payment_ids")).isZero();
        assertThat(payments()).isZero();
    }

    @Test
    void expiredAndUnknownCheckoutsAreClosed() {
        start("8000");
        start("8000");
        fake.set("cs_test_1", false, true, 800_000);
        fake.sessions.remove("cs_test_2");
        assertThat(sync().status()).isEqualTo(200);
        assertThat(client.get("/payments/").num("card.pending")).isZero();
        assertThat(payments()).isZero();
    }

    @Test
    void aStripeOutageKeepsTheCheckoutForLater() {
        start("8000");
        fake.set("cs_test_1", true, false, 800_000);
        fake.down = true;
        assertThat(sync().status()).isEqualTo(503);
        fake.down = false;
        assertThat(sync().size("payment_ids")).isEqualTo(1);
    }

    @Test
    void amountsAreChecked() {
        for (Object bad : new Object[] {"0", "-5", "49", "500000.01", "abc", ""}) {
            assertThat(start(bad).status()).as(String.valueOf(bad)).isEqualTo(400);
        }
        assertThat(fake.sessions).isEmpty();
    }

    @Test
    void onlyTheTenantCanPayOrCheckTheirOwnRent() {
        start("8000");
        fake.set("cs_test_1", true, false, 800_000);
        Client other = newClient();
        other.login(otherTenant);
        assertThat(other.post("/payments/stripe/" + tenancy.id() + "/checkout/", map("amount", "8000")).status()).isEqualTo(404);
        assertThat(other.post("/payments/stripe/sync/", map()).size("payment_ids")).isZero();
        Client asOwner = newClient();
        asOwner.login(owner);
        assertThat(asOwner.post("/payments/stripe/sync/", map()).status()).isEqualTo(403);
        assertThat(newClient().post("/payments/stripe/sync/", map()).status()).isIn(401, 403);
        assertThat(payments()).isZero();
    }

    @Test
    void startingTooManyIsLimited() {
        limits.configure("cardCheckout", 2, 60_000);
        assertThat(start("8000").status()).isEqualTo(200);
        assertThat(start("8000").status()).isEqualTo(200);
        assertThat(start("8000").status()).isEqualTo(429);
    }
}
