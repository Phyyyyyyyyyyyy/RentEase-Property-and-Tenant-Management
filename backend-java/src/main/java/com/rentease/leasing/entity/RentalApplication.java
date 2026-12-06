package com.rentease.leasing.entity;

import java.util.List;
import java.util.Map;

import com.rentease.accounts.service.Users;
import com.rentease.db.Row;

/**
 * A row of the applications table: a tenant asking to rent a unit.
 *
 * Status flow: pending -> approved | rejected | withdrawn. Approving one marks the unit occupied,
 * creates its lease, and rejects every other pending application for that unit. An approved
 * application is a "tenancy" (see Tenancy).
 *
 * @param preferredMoveIn the date the tenant wants to move in (YYYY-MM-DD), or null
 * @param approvedAt      when it was approved, or null
 */
public record RentalApplication(long id, long tenantId, long unitId, String message, String preferredMoveIn, String status,
        String approvedAt, String createdAt, String updatedAt) {

    public static final List<String[]> STATUSES = List.of(
        new String[] {"pending", "Pending"},
        new String[] {"approved", "Approved"},
        new String[] {"rejected", "Rejected"},
        new String[] {"withdrawn", "Withdrawn"});
    public static final Map<String, String> STATUS_LABEL = Users.labels(STATUSES);

    public static RentalApplication from(Row row) {
        if (row == null) return null;
        return new RentalApplication(row.id(), row.num("tenant_id"), row.num("unit_id"), row.str("message"),
            row.str("preferred_move_in"), row.text("status"), row.str("approved_at"), row.str("created_at"), row.str("updated_at"));
    }

    public boolean isPending() {
        return "pending".equals(status);
    }
}
