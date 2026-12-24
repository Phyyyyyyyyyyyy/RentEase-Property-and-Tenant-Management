package com.rentease.payments.service;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.config.AppConfig;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.entity.UtilityBill;
import com.rentease.payments.entity.WalletTransaction;
import com.rentease.payments.repository.PaymentRepository;
import com.rentease.payments.repository.UtilityBillRepository;
import com.rentease.payments.repository.WalletRepository;
import com.rentease.util.Fmt;

/**
 * The sandbox RentEase Wallet (this replaced the old GCash gateway): balances and movements are
 * internal test credits only. Tenants top up with a simulated GCash/Maya checkout, then pay rent
 * and utility bills from the wallet; the money moves to the owner's wallet and the payment is
 * confirmed at once, with a receipt.
 *
 * Every money movement runs in a transaction with the wallet row locked, so two payments at the
 * same moment can't overspend.
 *
 * With MOCK_WALLET off (the default on a real database) nothing can be topped up or paid from the
 * wallet; balances and history stay readable, and owners record payments themselves.
 */
@Service
public class WalletService {
    private static final long MAX_TOP_UP = 5_000_000L; // ₱50,000 per simulated checkout
    private static final String NOT_ENOUGH = "Your wallet does not have enough funds.";

    private static final String TURNED_OFF = "The test wallet is turned off on this site. Please pay your owner directly; "
        + "they will record the payment and you'll get a receipt.";

    private final AppConfig config;
    private final Db db;
    private final WalletRepository wallets;
    private final PaymentRepository payments;
    private final UtilityBillRepository utilities;
    private final PaymentService paymentService;
    private final BillingService billing;
    private final NotificationService notifications;

    public WalletService(AppConfig config, Db db, WalletRepository wallets, PaymentRepository payments,
            UtilityBillRepository utilities, PaymentService paymentService, BillingService billing, NotificationService notifications) {
        this.config = config;
        this.db = db;
        this.wallets = wallets;
        this.payments = payments;
        this.utilities = utilities;
        this.paymentService = paymentService;
        this.billing = billing;
        this.notifications = notifications;
    }

    /** Every action that adds or spends test credits starts here. */
    private void requireOn() {
        if (!config.mockWallet) throw ApiException.fail(TURNED_OFF);
    }

    private static String newReference(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private long lockBalance(long userId) {
        wallets.ensure(userId, Fmt.nowIso());
        return wallets.lockBalance(userId);
    }

    /** Adds `delta` (negative to take money out) and records the movement. Call inside db.tx. */
    private long changeBalance(long userId, long delta, String type, long paymentId, Long utilityBillId,
            String reference, String note, String at) {
        long current = lockBalance(userId);
        if (current + delta < 0) throw ApiException.fail(NOT_ENOUGH);
        long next = current + delta;
        wallets.setBalance(userId, next, at);
        wallets.insertTransaction(userId, type, Math.abs(delta), next, paymentId == 0 ? null : paymentId, utilityBillId,
            reference, note, at);
        return next;
    }

    // --------------------------------------------------------------- reads

    public long balance(long userId) {
        wallets.ensure(userId, Fmt.nowIso());
        return wallets.balance(userId);
    }

    public List<WalletTransaction> history(long userId) {
        return wallets.history(userId);
    }

    // ------------------------------------------------------------- actions

    /** What a top-up added, and its reference. */
    public record TopUp(long amount, String reference) {}

    /** A simulated GCash or Maya top-up. */
    public TopUp topUp(User user, Form form) {
        requireOn();
        Long amount = form.money("amount", true, 1);
        String gateway = form.choice("gateway", List.of(new String[] {"mock_gcash", "Mock GCash"}, new String[] {"mock_maya", "Mock Maya"}));
        if (amount != null && amount > MAX_TOP_UP) form.error("amount", "Sandbox top-ups are limited to ₱50,000 each.");
        form.check();
        String at = Fmt.nowIso();
        String reference = newReference("SANDBOX-");
        db.tx(() -> changeBalance(user.id(), amount, "sandbox_top_up", 0, null, reference,
            "Simulated " + ("mock_maya".equals(gateway) ? "Maya" : "GCash") + " sandbox top-up", at));
        return new TopUp(amount, reference);
    }


    /** The tenant pays rent from the wallet: it moves to the owner and counts as a confirmed payment. */
    public void payRent(long tenancyId, User user, Form form) {
        requireOn();
        Tenancy tenancy = paymentService.tenantTenancy(tenancyId, user.id());
        Long amount = form.money("amount", true, 1);
        form.check();
        String at = Fmt.nowIso();
        String reference = newReference("WALLET-");
        db.tx(() -> {
            long available = lockBalance(user.id());
            Ledger ledger = billing.ledgerFor(tenancy);
            if (!ledger.active()) throw ApiException.fail("Rent payments are unavailable because this tenancy has ended.");
            if (amount > available) throw ApiException.fail(NOT_ENOUGH);
            changeBalance(user.id(), -amount, "rent_payment", 0, null, reference,
                tenancy.property().name() + " · " + tenancy.unit().name(), at);
            long paymentId = payments.insertConfirmed(tenancy.id(), amount, "wallet", reference, Fmt.today(),
                "Paid from RentEase Wallet", user.id(), at, "monthly");
            // Store the same reference on wallet history and the payment receipt.
            wallets.linkPayment(user.id(), reference, paymentId);
            changeBalance(tenancy.owner().id(), amount, "rent_received", paymentId, null, reference,
                "Rent from " + Users.displayName(tenancy.tenant()), at);
            return paymentId;
        });
        notifications.notify(tenancy.owner().id(), "payment", Users.displayName(tenancy.tenant()) + " paid "
            + Fmt.peso(amount) + " rent for " + tenancy.property().name() + " · " + tenancy.unit().name()
            + " from their RentEase Wallet. The bill is marked paid.", "/owner/payments");
        notifications.notify(user.id(), "payment", "Your owner has been notified: " + Fmt.peso(amount)
            + " rent payment for " + tenancy.property().name() + " · " + tenancy.unit().name()
            + " was received and recorded. A receipt is available in your payment history.", "/payments");
    }

    /** The tenant pays a utility charge they enter themselves (electricity, water, other). Returns the category name. */
    public String payTenantCharge(long tenancyId, User user, Form form) {
        requireOn();
        Tenancy tenancy = paymentService.tenantTenancy(tenancyId, user.id());
        String category = form.choice("category", List.of(
            new String[] {"electricity", "Electricity"}, new String[] {"water", "Water"}, new String[] {"other", "Other"}));
        Long amount = form.money("amount", true, 1);
        String reason = form.optionalText("reason", 200);
        form.check();
        String categoryName = UtilityBill.label(category);
        String note = categoryName + " bill" + (reason.isEmpty() ? "" : " · " + reason);
        String at = Fmt.nowIso();
        String reference = newReference("WALLET-");
        db.tx(() -> {
            long available = lockBalance(user.id());
            if (amount > available) throw ApiException.fail(NOT_ENOUGH);
            changeBalance(user.id(), -amount, "utility_payment", 0, null, reference, note, at);
            long paymentId = payments.insertConfirmed(tenancy.id(), amount, "wallet", reference, Fmt.today(), note, user.id(), at,
                "utility");
            wallets.linkPayment(user.id(), reference, paymentId);
            changeBalance(tenancy.owner().id(), amount, "utility_received", paymentId, null, reference,
                note + " · from " + Users.displayName(tenancy.tenant()), at);
        });
        notifications.notify(tenancy.owner().id(), "payment", Users.displayName(tenancy.tenant()) + " paid "
            + Fmt.peso(amount) + " for " + note + " at " + tenancy.property().name() + " · " + tenancy.unit().name()
            + " from their RentEase Wallet.", "/owner/payments");
        notifications.notify(user.id(), "payment", "Your " + categoryName + " payment of " + Fmt.peso(amount)
            + (reason.isEmpty() ? "" : " for “" + reason + "”") + " was received. Your owner has been notified.", "/payments");
        return categoryName;
    }

    /** The tenant pays a utility bill the owner added. */
    public void payUtilityBill(long billId, User user) {
        requireOn();
        Row bill = utilities.findTenantBill(billId, user.id()).orElseThrow(ApiException::notFound);
        String at = Fmt.nowIso();
        String reference = newReference("WALLET-");
        db.tx(() -> {
            UtilityBill current = utilities.lock(billId).orElse(null);
            if (current == null || !current.isUnpaid()) throw ApiException.fail("This utility bill has already been paid.");
            long amount = current.amount();
            String category = UtilityBill.label(current.category());
            changeBalance(user.id(), -amount, "utility_payment", 0, billId, reference, category + " bill", at);
            long paymentId = payments.insertConfirmed(current.tenancyId(), amount, "wallet", reference, Fmt.today(),
                category + " bill paid from wallet", user.id(), at, "utility");
            wallets.linkPayment(user.id(), reference, paymentId);
            changeBalance(bill.num("owner_id"), amount, "utility_received", paymentId, billId, reference,
                category + " bill received", at);
            utilities.markPaid(billId, paymentId, at);
        });
        String where = bill.str("property_name") + " · " + bill.str("unit_name");
        notifications.notify(bill.num("owner_id"), "payment", user.displayName() + " paid "
            + Fmt.peso(bill.num("amount")) + " for the " + UtilityBill.label(bill.str("category")) + " bill at " + where
            + " from their RentEase Wallet.", "/owner/payments");
        notifications.notify(user.id(), "payment", "Your owner has been notified: your " + UtilityBill.label(bill.str("category"))
            + " bill payment for " + where + " was received. A receipt is available in your payment history.", "/payments");
    }

    /** The owner or manager adds a utility bill for a tenancy. Returns the new bill's id. */
    public long createUtilityBill(long tenancyId, User user, Form form) {
        Tenancy tenancy = paymentService.runnerTenancy(tenancyId, user.id());
        String category = form.choice("category", UtilityBill.TYPES.stream().map(s -> new String[] {s.toLowerCase(), s}).toList());
        Long amount = form.money("amount", true, 1);
        String dueDate = form.date("due_date");
        String description = form.optionalText("description", 200);
        form.check();
        long billId = utilities.insert(tenancy.id(), category, description, amount, dueDate, user.id(), Fmt.nowIso());
        notifications.notify(tenancy.tenantId(), "payment", "A new " + category + " bill of " + Fmt.peso(amount)
            + " is due " + dueDate + (description.isEmpty() ? "" : ": " + description)
            + (config.mockWallet ? ". Pay it from your RentEase Wallet." : ". Please pay your owner directly."), "/payments");
        return billId;
    }
}
