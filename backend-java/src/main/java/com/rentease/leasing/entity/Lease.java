package com.rentease.leasing.entity;

import java.util.Map;

import com.rentease.db.Row;

/**
 * A row of the leases table, created when an application is approved. Rent is billed from
 * startDate to endDate at monthlyRent (see BillingService).
 *
 * A rent-to-own lease also keeps the contract: price, term, interest rate (for reference), and
 * reservation fee. It runs for the whole term.
 *
 * @param monthlyRent           centavos per month
 * @param deposit               security deposit held, in centavos (not rent)
 * @param status                "active" or "terminated" as stored; see stateOn() for "expired"
 * @param paymentIntervalMonths a bill every N months (0 in old rows means 1)
 */
public record Lease(long id, String startDate, String endDate, long monthlyRent, long deposit, String status,
        String terminatedAt, String leaseType, Long contractPrice, Integer termYears, Long interestRateBp,
        long reservationFee, int paymentIntervalMonths) {

    /** A rent lease runs 12 months; a rent-to-own lease runs its contract term. */
    public static final int LEASE_MONTHS = 12;
    public static final Map<String, String> STATE_LABEL = Map.of(
        "active", "Active", "expired", "Expired", "terminated", "Terminated");
    public static final Map<String, String> TYPE_LABEL = Map.of("rent", "Rent", "rent_to_own", "Rent-to-own");

    public static Lease of(Row r) {
        return of(r, "");
    }

    /** From columns named `<prefix>id`, `<prefix>start_date`, ... */
    public static Lease of(Row r, String prefix) {
        return new Lease(r.num(prefix + "id"), r.str(prefix + "start_date"), r.str(prefix + "end_date"),
            r.num(prefix + "monthly_rent"), r.num(prefix + "deposit"), r.str(prefix + "status"),
            r.str(prefix + "terminated_at"), r.str(prefix + "lease_type"), r.lng(prefix + "contract_price"),
            r.integer(prefix + "term_years"), r.lng(prefix + "interest_rate_bp"), r.num(prefix + "reservation_fee"),
            r.integer(prefix + "payment_interval_months") == null ? 0 : r.integer(prefix + "payment_interval_months"));
    }

    /** Months each bill covers (1 when not set). */
    public int interval() {
        return paymentIntervalMonths > 0 ? paymentIntervalMonths : 1;
    }

    public boolean rentToOwn() {
        return "rent_to_own".equals(leaseType);
    }

    /** "active", "expired" (past its end date on `day`), or "terminated". */
    public String stateOn(String day) {
        if ("terminated".equals(status)) return "terminated";
        return endDate.compareTo(day) < 0 ? "expired" : "active";
    }

    /** "Monthly", "Every 2 months", ... */
    public static String intervalLabel(Integer months) {
        return months == null || months == 0 || months == 1 ? "Monthly" : "Every " + months + " months";
    }
}
