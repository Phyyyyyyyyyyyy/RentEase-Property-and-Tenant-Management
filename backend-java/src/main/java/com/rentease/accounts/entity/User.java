package com.rentease.accounts.entity;

import com.rentease.db.Row;
import com.rentease.accounts.service.Users;

/**
 * An account in the users table: who signs in and with what role. The person's own details
 * (name, phone, photo) are in {@link #data()}.
 *
 * @param passwordHash the stored PBKDF2 hash, never the password itself
 * @param dateJoined   ISO timestamp text, as stored
 * @param lastLogin    ISO timestamp text, or null if never signed in
 * @param referralCodeId the referral code used to sign up, or null
 */
public record User(long id, String username, String email, String passwordHash, String role, boolean active,
        String dateJoined, String lastLogin, Long referralCodeId, UserData data) {

    /** A User from a full row of the users table. */
    public static User from(Row row) {
        if (row == null) return null;
        return new User(row.id(), row.text("username"), row.text("email"), row.str("password"), row.text("role"),
            row.bool("is_active"), row.str("date_joined"), row.str("last_login"), row.lng("referral_code_id"),
            new UserData(row.text("first_name"), row.text("last_name"), row.text("phone"), row.text("profile_photo")));
    }

    /** The full name, or the username when no name is set. */
    public String displayName() {
        String full = data.fullName();
        return full.isEmpty() ? username : full;
    }

    /** Up to two letters for the avatar, e.g. "JD". */
    public String initials() {
        return Users.initialsOf(displayName());
    }

    /** "Tenant", "Property Owner", ... */
    public String roleLabel() {
        return Users.ROLE_LABEL.get(role);
    }

    public boolean isAdmin() {
        return "admin".equals(role);
    }

    /** What the welcome message calls the user: first name, else username. */
    public String greetingName() {
        return data.firstName().isEmpty() ? username : data.firstName();
    }
}
