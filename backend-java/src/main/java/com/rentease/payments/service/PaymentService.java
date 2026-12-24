package com.rentease.payments.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.leasing.repository.TenancyRepository;
import com.rentease.leasing.repository.TenancyRepository.Filter;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.entity.Payment;
import com.rentease.payments.entity.UtilityBill;
import com.rentease.payments.repository.PaymentRepository;
import com.rentease.payments.repository.UtilityBillRepository;
import com.rentease.util.Fmt;

/**
 * Rent payments: what tenants owe and paid, and the owner's side (recording payments received
 * in person, confirming, rejecting or voiding them).
 *
 * Tenant lookups are filtered by the signed-in tenant and owner lookups by the properties the
 * signed-in owner or manager runs, so nobody can see or change another person's payments (404).
 */
@Service
public class PaymentService {
    /** Which status a payment must have for each owner action. */
    private static final Map<String, String> ALLOWED = Map.of("confirm", "pending", "reject", "pending", "void", "confirmed");

    private final Db db;
    private final BillingService billing;
    private final PaymentRepository payments;
    private final UtilityBillRepository utilities;
    private final NotificationService notifications;

    public PaymentService(Db db, BillingService billing, PaymentRepository payments, UtilityBillRepository utilities,
            NotificationService notifications) {
        this.db = db;
        this.billing = billing;
        this.payments = payments;
        this.utilities = utilities;
        this.notifications = notifications;
    }

    // ------------------------------------------------------------- lookups

    /** One of the tenant's own tenancies; 404 otherwise. */
    public Tenancy tenantTenancy(long id, long tenantId) {
        List<Tenancy> found = billing.tenanciesFor(Filter.tenant(tenantId).andId(id));
        if (found.isEmpty()) throw ApiException.notFound();
        return found.get(0);
    }

    /** A tenancy on a property the user owns or manages; 404 otherwise. */
    public Tenancy runnerTenancy(long id, long userId) {
        List<Tenancy> found = billing.tenanciesFor(Filter.runner(userId).andId(id));
        if (found.isEmpty()) throw ApiException.notFound();
        return found.get(0);
    }

    public List<Ledger> tenantLedgers(long tenantId) {
        return billing.ledgersFor(billing.tenanciesFor(Filter.tenant(tenantId)));
    }

    /** Ledgers of the properties the user runs: active first, then biggest balance, then by property and unit name. */
    public List<Ledger> runnerLedgers(long userId) {
        List<Ledger> ledgers = new ArrayList<>(billing.ledgersFor(billing.tenanciesFor(Filter.runner(userId))));
        ledgers.sort(Comparator.<Ledger>comparingInt(l -> l.active() ? 0 : 1)
            .thenComparing(Comparator.<Ledger>comparingLong(Ledger::balance).reversed())
            .thenComparing((a, b) -> Fmt.localeCompare(a.tenancy().property().name(), b.tenancy().property().name()))
            .thenComparing((a, b) -> Fmt.localeCompare(a.tenancy().unit().name(), b.tenancy().unit().name())));
        return ledgers;
    }

    public Ledger ledgerFor(Tenancy tenancy) {
        return billing.ledgerFor(tenancy);
    }

    /** Views of the tenant's payment history, newest first. */
    public List<Row> tenantHistory(long tenantId) {
        return payments.findTenantViews(tenantId);
    }

    public List<Row> tenancyHistory(long tenancyId) {
        return payments.findTenancyViews(tenancyId);
    }

    /** Payments awaiting the user's confirmation, oldest first. */
    public List<Row> pendingForRunner(long userId) {
        return payments.findPendingRunViews(userId);
    }

    public List<Row> tenantUtilityBills(long tenantId) {
        return utilities.findTenantViews(tenantId);
    }

    public List<Row> tenancyUtilityBills(long tenancyId) {
        return utilities.findTenancyViews(tenancyId);
    }

    // ------------------------------------------------------------- actions

    private static String paidOn(Form form) {
        String date = form.date("paid_on");
        if (date != null && date.compareTo(Fmt.today()) > 0) form.error("paid_on", "The payment date cannot be in the future.");
        return date;
    }

    /** The owner or manager records money received in person, upfront, or any other way. Counts immediately. */
    public String record(long tenancyId, User user, Form form) {
        Tenancy tenancy = runnerTenancy(tenancyId, user.id());
        Long amount = form.money("amount", true, 1);
        String method = form.choice("method", Payment.METHODS);
        String kind = form.has("kind") ? form.choice("kind", Payment.KINDS) : "monthly";
        String date = paidOn(form);
        String reference = form.optionalText("reference_number", 20);
        String note = form.optionalText("note", 255);
        form.check();
        payments.insertConfirmed(tenancy.id(), amount, method, reference, date, note, user.id(), Fmt.nowIso(), kind);
        Ledger after = billing.ledgerFor(tenancy);
        String status = "Fully paid.";
        if (after.balance() != 0) status = Fmt.peso(after.balance()) + " still owed.";
        else if (after.credit() != 0) status = "Fully paid, with " + Fmt.peso(after.credit()) + " credit for future months.";
        notifications.notify(tenancy.tenantId(), "payment", "A " + Fmt.peso(amount) + " payment for " + tenancy.property().name()
            + " " + tenancy.unit().name() + " was recorded. " + status, "/payments");
        return "Recorded " + Fmt.peso(amount) + " from " + Users.displayName(tenancy.tenant()) + ". " + status;
    }

    /** The owner or manager received the money for a utility bill: records the payment and marks the bill paid. */
    public String recordUtilityPaid(long billId, User user, Form form) {
        Row bill = utilities.findRunBill(billId, user.id()).orElseThrow(ApiException::notFound);
        String method = form.choice("method", Payment.METHODS);
        form.check();
        String category = UtilityBill.label(bill.str("category"));
        String amount = Fmt.peso(bill.num("amount"));
        String at = Fmt.nowIso();
        db.tx(() -> {
            UtilityBill current = utilities.lock(billId).orElseThrow(ApiException::notFound);
            if (!current.isUnpaid()) throw ApiException.fail("This utility bill has already been paid.");
            long paymentId = payments.insertConfirmed(current.tenancyId(), current.amount(), method, "", Fmt.today(),
                category + " bill", user.id(), at, "utility");
            utilities.markPaid(billId, paymentId, at);
        });
        notifications.notify(bill.lng("tenant_id"), "payment", "Your " + amount + " payment for the " + category + " bill at "
            + bill.str("property_name") + " · " + bill.str("unit_name") + " was recorded. A receipt is in your payment history.",
            "/payments");
        return category + " bill marked paid. " + amount + " was recorded.";
    }

    /**
     * confirm or reject a pending payment, or void a confirmed one. Returns the message to show.
     * `reasonValue` is the request's "reason" (used for reject and void).
     */
    public String decide(long paymentId, String decision, User user, Object reasonValue) {
        String allowed = ALLOWED.get(decision);
        if (allowed == null) throw ApiException.notFound();
        Row payment = payments.findRunView(paymentId, user.id()).orElseThrow(ApiException::notFound);
        String tenant = Users.displayName(TenancyRepository.person(payment, "t", payment.get("tenant_id")));
        String handled = "That payment has already been handled.";
        if (!allowed.equals(payment.str("status"))) throw ApiException.fail(handled);

        long amount = payment.num("amount");
        String status;
        String ownerNote = payment.str("owner_note");
        String message;
        if (decision.equals("confirm")) {
            status = "confirmed";
            message = "Confirmed " + Fmt.peso(amount) + " " + payment.str("method_display") + " payment from " + tenant + ".";
        } else {
            String reason = reasonValue instanceof String s && s.length() <= 255 ? s.strip() : "";
            status = "rejected";
            ownerNote = decision.equals("void") ? Payment.voidNote(user, reason) : reason;
            String verb = decision.equals("void") ? "Voided" : "Rejected";
            message = verb + " " + Fmt.peso(amount) + " payment from " + tenant + ". It no longer counts toward the balance.";
        }
        String newStatus = status;
        String newNote = ownerNote;
        db.tx(() -> {
            // Only applies if nobody handled the payment in the meantime.
            if (!payments.review(payment.id(), allowed, newStatus, newNote, Fmt.nowIso())) throw ApiException.fail(handled);
            // The bill is owed again. Not for wallet payments: voiding those doesn't return the credits.
            if (decision.equals("void") && !"wallet".equals(payment.str("method"))) utilities.reopen(payment.id());
        });
        String where = payment.str("property_name") + " " + payment.str("unit_name");
        String tenantMessage = switch (decision) {
            case "confirm" -> "Your " + Fmt.peso(amount) + " " + payment.str("method_display") + " payment for " + where + " was confirmed.";
            case "reject" -> "Your " + Fmt.peso(amount) + " payment for " + where + " was rejected"
                + (ownerNote != null && !ownerNote.isEmpty() ? ": " + ownerNote : ".");
            default -> "A " + Fmt.peso(amount) + " payment for " + where + " was voided and no longer counts toward your balance.";
        };
        notifications.notify(payment.lng("tenant_id"), "payment", tenantMessage, "/payments");
        return message;
    }
}
