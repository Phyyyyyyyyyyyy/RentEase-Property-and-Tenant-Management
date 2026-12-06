package com.rentease.leasing.entity;

import com.rentease.db.Row;
import com.rentease.util.Fmt;

/**
 * A tenancy: an approved application, joined with its unit, property, people and lease. Not a
 * table of its own; TenancyRepository builds it from applications + units + properties + users +
 * leases. Billing, payments, receipts and statements all work on tenancies.
 *
 * @param start    first day billed: the lease start, or for old tenancies without a lease the
 *                 move-in date (never before approval)
 * @param rent     centavos per month: the lease's rent, or the unit's for old tenancies
 * @param interval a bill every N months
 * @param tenant   the tenant's user columns (username, first_name, ... email, phone)
 * @param owner    the property owner's user columns
 */
public record Tenancy(long id, long tenantId, long unitId, String preferredMoveIn, String approvedAt, Lease lease,
        String start, long rent, int interval, Row tenant, Row owner, UnitInfo unit, PropertyInfo property) {

    /** The parts of the unit a tenancy needs. */
    public record UnitInfo(long id, String name, long monthlyRent, String status) {}

    /** The parts of the property a tenancy needs. */
    public record PropertyInfo(long id, String name) {}

    /** An occupied unit's latest tenancy is active through the lease end date. */
    public boolean isActive(Long latestApplicationId, String day) {
        return "occupied".equals(unit.status()) && Long.valueOf(id).equals(latestApplicationId)
            && (lease == null || lease.stateOn(day).equals("active"));
    }

    /** First day the tenant is renting: the preferred move-in date, but never before approval. */
    public static String tenancyStart(String approvedAt, String preferredMoveIn) {
        if (approvedAt == null || approvedAt.isEmpty()) return null;
        String approved = Fmt.localDate(approvedAt);
        return preferredMoveIn != null && !preferredMoveIn.isEmpty() && preferredMoveIn.compareTo(approved) > 0
            ? preferredMoveIn : approved;
    }
}
