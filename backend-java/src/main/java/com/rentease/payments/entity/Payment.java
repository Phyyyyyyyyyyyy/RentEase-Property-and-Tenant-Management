package com.rentease.payments.entity;

import java.util.List;
import java.util.Map;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.db.Row;

/**
 * A row of the payments table: money a tenant paid for a tenancy.
 *
 * A payment counts toward the balance only once it is "confirmed". Older manual submissions wait
 * as "pending" for owner review; wallet payments and payments the owner records are confirmed
 * right away. Rejected and voided payments are kept as "rejected".
 *
 * @param amount       centavos
 * @param kind         monthly (rent), utility, reservation, or other
 * @param recordedById who entered it (the tenant, or the owner/manager who recorded it)
 */
public record Payment(long id, long tenancyId, long amount, String method, String kind, String referenceNumber, String paidOn,
        String note, String status, String ownerNote, Long recordedById, String reviewedAt, String createdAt) {

    /** Mode of payment the owner can choose when recording a payment. */
    public static final List<String[]> METHODS = List.of(
        new String[] {"cash", "Cash (in person)"},
        new String[] {"check", "Check deposit"},
        new String[] {"online_bank", "Online bank deposit"},
        new String[] {"bank", "Bank transfer"},
        new String[] {"other", "Other"});
    public static final Map<String, String> METHOD_LABEL = Map.of(
        "wallet", "RentEase Wallet", "cash", "Cash (in person)", "check", "Check deposit",
        "online_bank", "Online bank deposit", "bank", "Bank transfer", "other", "Other", "gcash", "GCash",
        "stripe", "Card (Stripe test)");

    /**
     * What the payment is for. Reservation payments count toward a rent-to-own contract price but
     * not toward the regular (monthly) bills.
     */
    public static final List<String[]> KINDS = List.of(
        new String[] {"monthly", "Rent payment"},
        new String[] {"utility", "Utility bill"},
        new String[] {"reservation", "Reservation payment"},
        new String[] {"other", "Other payment"});
    public static final Map<String, String> KIND_LABEL = Users.labels(KINDS);

    public static final Map<String, String> STATUS_LABEL = Map.of(
        "pending", "Awaiting confirmation", "confirmed", "Confirmed", "rejected", "Rejected");

    /**
     * A voided payment is kept as rejected, with a note saying who voided it, e.g. "Voided by Ana
     * Reyes (property manager)". Older rows say "Voided by owner".
     */
    public static final String VOIDED_PREFIX = "Voided by ";

    public static Payment from(Row row) {
        if (row == null) return null;
        return new Payment(row.id(), row.num("tenancy_id"), row.num("amount"), row.str("method"), kind(row),
            row.str("reference_number"), row.str("paid_on"), row.str("note"), row.str("status"), row.str("owner_note"),
            row.lng("recorded_by_id"), row.str("reviewed_at"), row.str("created_at"));
    }

    /** The kind of a payments row, or "monthly" when it has none. */
    public static String kind(Row p) {
        String kind = p.str("kind");
        return kind == null || kind.isEmpty() ? "monthly" : kind;
    }

    public static String voidNote(User user, String reason) {
        return VOIDED_PREFIX + user.displayName() + " (" + user.roleLabel().toLowerCase() + ")"
            + (reason.isEmpty() ? "" : ": " + reason);
    }

    public boolean isVoided() {
        return "rejected".equals(status) && ownerNote != null && ownerNote.startsWith(VOIDED_PREFIX);
    }
}
