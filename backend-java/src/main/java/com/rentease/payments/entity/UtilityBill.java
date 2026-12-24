package com.rentease.payments.entity;

import java.util.List;

import com.rentease.db.Row;

/**
 * A row of the utility_bills table: a bill (electricity, water, ...) the owner or manager adds
 * for a tenancy. It becomes "paid" when the tenant pays it from the RentEase Wallet, or when the
 * owner or manager records that they received the money.
 */
public record UtilityBill(long id, long tenancyId, String category, String description, long amount, String dueDate,
        String status, Long paymentId, String paidAt, Long createdById, String createdAt) {

    /** The categories the owner can choose. */
    public static final List<String> TYPES = List.of("Electricity", "Water", "Internet", "Other");

    public static UtilityBill from(Row row) {
        if (row == null) return null;
        return new UtilityBill(row.id(), row.num("tenancy_id"), row.text("category"), row.str("description"), row.num("amount"),
            row.str("due_date"), row.text("status"), row.lng("payment_id"), row.str("paid_at"), row.lng("created_by_id"),
            row.str("created_at"));
    }

    public boolean isUnpaid() {
        return "unpaid".equals(status);
    }

    /** "electricity" -> "Electricity"; anything unknown is "Other". */
    public static String label(String key) {
        return switch (key) {
            case "electricity" -> "Electricity";
            case "water" -> "Water";
            case "internet" -> "Internet";
            default -> "Other";
        };
    }
}
