package com.rentease.accounts.repository;

import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.accounts.entity.User;
import com.rentease.util.Fmt;

/** Accounts: every SQL statement on the users table that the Accounts service needs. */
@Repository
public class AccountsRepository {
    /** Columns a profile update may change. Anything else is refused, so no column name comes from outside. */
    private static final Set<String> PROFILE_COLUMNS = Set.of("first_name", "last_name", "email", "phone", "profile_photo");

    private final Db db;

    public AccountsRepository(Db db) {
        this.db = db;
    }

    /** The account with this id, or null. */
    public User findById(long id) {
        return User.from(db.get("SELECT * FROM users WHERE id = ?", id));
    }

    /** An active Property Manager with this id, or null (the only accounts an owner can assign). */
    public User findActiveManager(long id) {
        return User.from(db.get("SELECT * FROM users WHERE id = ? AND role = 'manager' AND is_active = 1", id));
    }

    /** Every active Property Manager, by name. */
    public java.util.List<User> findActiveManagers() {
        return db.all("SELECT * FROM users WHERE role = 'manager' AND is_active = 1 ORDER BY first_name, last_name, username")
            .stream().map(User::from).toList();
    }

    /**
     * The account whose username or email is `login`, or null. Usernames may contain '@', so both
     * are tried; a username match wins over another account whose email is the same text.
     */
    public User findByUsernameOrEmail(String login) {
        return User.from(db.get("""
            SELECT * FROM users WHERE LOWER(username) = LOWER(?) OR LOWER(email) = LOWER(?)
            ORDER BY CASE WHEN LOWER(username) = LOWER(?) THEN 0 ELSE 1 END, id LIMIT 1""", login, login, login));
    }

    /** True when another account (not `exceptId`) already has this username. */
    public boolean usernameTaken(String username, long exceptId) {
        return db.get("SELECT 1 AS x FROM users WHERE LOWER(username) = LOWER(?) AND id <> ?", username, exceptId) != null;
    }

    /** True when another account (not `exceptId`) already has this email. */
    public boolean emailTaken(String email, long exceptId) {
        return db.get("SELECT 1 AS x FROM users WHERE LOWER(email) = LOWER(?) AND id <> ?", email, exceptId) != null;
    }

    /** What a sign-up stores. The password arrives already hashed. */
    public record NewAccount(String username, String email, String passwordHash, String firstName, String lastName,
            String role, String phone, Long referralCodeId) {}

    /** Adds the account and returns its id. Throws on a duplicate username or email (see Db.isUniqueViolation). */
    public long insert(NewAccount a) {
        return db.insert("""
            INSERT INTO users (username, email, password, first_name, last_name, role, phone, date_joined, referral_code_id)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            a.username(), a.email(), a.passwordHash(), a.firstName(), a.lastName(), a.role(), a.phone(), Fmt.nowIso(),
            a.referralCodeId());
    }

    /** Sets the given profile columns (names from {@link #PROFILE_COLUMNS} only) on one account. */
    public void updateProfile(long id, Map<String, Object> columns) {
        if (columns.isEmpty()) return;
        StringBuilder sets = new StringBuilder();
        Object[] params = new Object[columns.size() + 1];
        int i = 0;
        for (Map.Entry<String, Object> column : columns.entrySet()) {
            if (!PROFILE_COLUMNS.contains(column.getKey())) {
                throw new IllegalArgumentException("Not a profile column: " + column.getKey());
            }
            sets.append(sets.isEmpty() ? "" : ", ").append(column.getKey()).append(" = ?");
            params[i++] = column.getValue();
        }
        params[i] = id;
        db.run("UPDATE users SET " + sets + " WHERE id = ?", params);
    }
}
