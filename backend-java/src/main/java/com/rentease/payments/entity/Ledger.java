package com.rentease.payments.entity;

import java.util.List;
import java.util.Map;

import com.rentease.db.Row;
import com.rentease.leasing.entity.Tenancy;

/**
 * What a tenant owes on one tenancy: one line per bill (rent_charges row), plus totals. Not
 * stored: BillingService works it out from the charges and confirmed payments each time.
 * Confirmed money pays off the oldest bill first; anything extra is credit. All amounts in centavos.
 *
 * @param active          the tenancy is current (unit occupied by this tenant, lease not ended)
 * @param pendingTotal    payments still awaiting the owner's confirmation
 * @param current         this month's line, or null
 * @param monthsCovered   future months the credit pays for
 * @param suggestedAmount prefill for a payment form: the balance, or one bill when nothing is owed
 */
public record Ledger(Tenancy tenancy, boolean active, String today, List<Line> lines, long totalCharged,
        long totalPaid, long pendingTotal, long pendingCount, long balance, long credit, long overdue, Line current,
        long monthsCovered, long suggestedAmount) {

    public static final Map<String, String> LINE_LABELS = Map.of(
        "paid", "Paid", "partial", "Partly paid", "due", "Due", "overdue", "Overdue");

    /**
     * One bill and how much of it is paid.
     *
     * @param charge       the rent_charges row (period, amount, due_date, months)
     * @param throughTotal still owed up to and including this bill
     * @param state        paid, partial, due or overdue
     */
    public record Line(Row charge, long paid, long remaining, long throughTotal, String state, String label) {
        public long amount() {
            return charge.num("amount");
        }

        public int months() {
            Integer m = charge.integer("months");
            return m == null || m == 0 ? 1 : m;
        }
    }
}
