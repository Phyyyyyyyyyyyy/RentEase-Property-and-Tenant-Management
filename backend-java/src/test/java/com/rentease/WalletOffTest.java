package com.rentease;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.rentease.config.AppConfig;
import com.rentease.db.Row;
import com.rentease.support.ApiTest;
import com.rentease.support.Response;
import com.rentease.util.Fmt;

/** The site with MOCK_WALLET off, as on the live server: test credits can't pay for anything. */
class WalletOffTest extends ApiTest {
    @DynamicPropertySource
    static void walletOff(DynamicPropertyRegistry registry) {
        registry.add("rentease.env.MOCK_WALLET", () -> "false");
    }

    Row owner;
    Row manager;
    Row tenant;
    Row tenancy;

    @BeforeEach
    void setUp() {
        owner = makeUser("owner", "owner");
        manager = makeUser("manager", "manager");
        tenant = makeUser("tenant", "tenant");
        Row property = makeProperty(owner, "Lahug Apartments");
        db.run("UPDATE properties SET manager_id = ? WHERE id = ?", manager.id(), property.id());
        Row unit = makeUnit(property, "101", 8000, "occupied");
        tenancy = makeApplication(tenant, unit, "status", "approved", "approved_at", Fmt.nowIso());
        // Test credits left over from before the wallet was turned off.
        db.run("INSERT INTO wallets (user_id, balance, updated_at) VALUES (?, 2000000, ?)", tenant.id(), Fmt.nowIso());
        db.insert("""
            INSERT INTO wallet_transactions (user_id, type, amount, balance_after, reference, note, created_at)
            VALUES (?, 'sandbox_top_up', 2000000, 2000000, 'SANDBOX-OLD', 'Simulated GCash sandbox top-up', ?)""",
            tenant.id(), Fmt.nowIso());
    }

    long addBill() {
        client.login(owner);
        Response added = client.post("/owner/payments/tenancy/" + tenancy.id() + "/utilities/",
            map("category", "water", "amount", "450", "due_date", Fmt.today()));
        assertThat(added.status()).isEqualTo(200);
        return added.num("id");
    }

    Response markPaid(long bill, String method) {
        return client.post("/owner/payments/utilities/" + bill + "/paid/", map("method", method));
    }

    Row bill(long id) {
        return db.get("SELECT * FROM utility_bills WHERE id = ?", id);
    }

    @Test
    @DisplayName("wallet off: is the default with a real database or on Render, and can be set either way")
    void defaults() {
        assertThat(walletWith(Map.of())).isTrue();
        assertThat(walletWith(Map.of("DATABASE_URL", "postgresql://db"))).isFalse();
        assertThat(walletWith(Map.of("RENDER", "true"))).isFalse();
        assertThat(walletWith(Map.of("MOCK_WALLET", "", "DATABASE_URL", "postgresql://db"))).isFalse();
        assertThat(walletWith(Map.of("MOCK_WALLET", "true", "DATABASE_URL", "postgresql://db"))).isTrue();
        assertThat(walletWith(Map.of("MOCK_WALLET", "off"))).isFalse();
    }

    static boolean walletWith(Map<String, String> env) {
        return AppConfig.isolated(env, Path.of(".")).mockWallet;
    }

    @Test
    @DisplayName("wallet off: no top-up or payment goes through, even with an old balance")
    void nothingMoves() {
        long bill = addBill();
        client.login(tenant);
        String id = "/wallet/tenancy/" + tenancy.id();
        for (Response r : new Response[] {
                client.post("/wallet/top-ups/", map("amount", "1000", "gateway", "mock_gcash")),
                client.post("/wallet/rent/" + tenancy.id() + "/pay/", map("amount", "8000")),
                client.post(id + "/charges/pay/", map("category", "water", "amount", "100")),
                client.post("/wallet/utilities/" + bill + "/pay/", map())}) {
            assertThat(r.status()).isEqualTo(400);
            assertThat(r.text()).contains("turned off");
        }
        assertThat(count("SELECT COUNT(*) AS n FROM payments")).isZero();
        assertThat(count("SELECT COUNT(*) AS n FROM wallet_transactions")).isEqualTo(1);
        assertThat(bill(bill).str("status")).isEqualTo("unpaid");
    }

    @Test
    @DisplayName("wallet off: past activity stays readable, and the app is told")
    void historyStays() {
        client.login(tenant);
        Response wallet = client.get("/wallet/");
        assertThat(wallet.str("balance")).isEqualTo("20000.00");
        assertThat(wallet.size("history")).isEqualTo(1);
        assertThat(client.get("/auth/session/").bool("mock_wallet")).isFalse();
    }

    @Test
    @DisplayName("utility bill: the owner marks it paid once, and the tenant gets a payment and a notice")
    void ownerMarksPaid() {
        long bill = addBill();
        assertThat(db.get("SELECT message FROM notifications WHERE user_id = ?", tenant.id()).str("message"))
            .contains("pay your owner directly").doesNotContain("Wallet");
        assertThat(markPaid(bill, "nonsense").status()).isEqualTo(400);
        assertThat(markPaid(bill, "wallet").status()).isEqualTo(400);
        assertThat(bill(bill).str("status")).isEqualTo("unpaid");

        assertThat(markPaid(bill, "bank").status()).isEqualTo(200);
        assertThat(markPaid(bill, "bank").status()).isEqualTo(400);
        assertThat(bill(bill).str("status")).isEqualTo("paid");
        assertThat(count("SELECT COUNT(*) AS n FROM payments")).isEqualTo(1);

        client.login(tenant);
        Response mine = client.get("/payments/");
        assertThat(mine.str("history.0.amount")).isEqualTo("450.00");
        assertThat(mine.str("history.0.kind")).isEqualTo("utility");
        assertThat(mine.str("history.0.method")).isEqualTo("bank");
        assertThat(mine.str("ledgers.0.total_paid")).isEqualTo("0.00"); // a bill isn't rent
        assertThat(client.get("/payments/" + mine.num("history.0.id") + "/receipt/").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("utility bill: voiding the recorded payment makes the bill unpaid again")
    void voidReopens() {
        long bill = addBill();
        markPaid(bill, "cash");
        long payment = bill(bill).num("payment_id");
        assertThat(client.post("/owner/payments/" + payment + "/void/", map("reason", "wrong bill")).status()).isEqualTo(200);
        assertThat(bill(bill).str("status")).isEqualTo("unpaid");
        assertThat(bill(bill).get("payment_id")).isNull();
        assertThat(markPaid(bill, "cash").status()).isEqualTo(200);
    }

    @Test
    @DisplayName("utility bill: voiding an old wallet payment leaves the bill as it was")
    void walletVoidKeepsBill() {
        long bill = addBill();
        long payment = db.insert("""
            INSERT INTO payments (tenancy_id, amount, method, reference_number, paid_on, status, kind, created_at)
            VALUES (?, 45000, 'wallet', 'WALLET-OLD', ?, 'confirmed', 'utility', ?)""", tenancy.id(), Fmt.today(), Fmt.nowIso());
        db.run("UPDATE utility_bills SET status = 'paid', payment_id = ? WHERE id = ?", payment, bill);
        assertThat(client.post("/owner/payments/" + payment + "/void/", map()).status()).isEqualTo(200);
        assertThat(bill(bill).str("status")).isEqualTo("paid");
    }

    @Test
    @DisplayName("utility bill: only the property's owner or manager can mark it paid")
    void whoCanMarkPaid() {
        long bill = addBill();
        client.login(makeUser("other_owner", "owner"));
        assertThat(markPaid(bill, "cash").status()).isEqualTo(404);
        client.login(tenant);
        assertThat(markPaid(bill, "cash").status()).isEqualTo(403);
        assertThat(bill(bill).str("status")).isEqualTo("unpaid");
        client.login(manager);
        assertThat(markPaid(bill, "cash").status()).isEqualTo(200);
    }
}
