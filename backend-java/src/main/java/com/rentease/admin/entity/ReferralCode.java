package com.rentease.admin.entity;

import com.rentease.db.Row;

/**
 * A row of the referral_codes table. Signing up needs an active code; the new account gets the
 * code's role.
 *
 * @param createdById the admin who made the code, or null if that account is gone
 */
public record ReferralCode(long id, String code, String role, String label, boolean active, Long createdById,
        String createdAt) {

    public static ReferralCode from(Row row) {
        if (row == null) return null;
        return new ReferralCode(row.id(), row.text("code"), row.text("role"), row.text("label"), row.bool("is_active"),
            row.lng("created_by_id"), row.str("created_at"));
    }
}
