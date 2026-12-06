package com.rentease.admin.repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Repository;

import com.rentease.accounts.entity.User;
import com.rentease.db.Db;
import com.rentease.db.Row;

/** The SQL behind the admin's Users & Access page. */
@Repository
public class AdminUserRepository {
    private final Db db;

    public AdminUserRepository(Db db) {
        this.db = db;
    }

    /** Users matching `q` (username, email or name, any case) and `role` (null for all), newest first. */
    public List<User> search(String q, String role) {
        List<String> where = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (!q.isEmpty()) {
            String like = "%" + q.replaceAll("([\\\\%_])", "\\\\$1") + "%";
            where.add("(LOWER(username) LIKE ? ESCAPE '\\' OR LOWER(email) LIKE ? ESCAPE '\\' "
                + "OR LOWER(first_name) LIKE ? ESCAPE '\\' OR LOWER(last_name) LIKE ? ESCAPE '\\')");
            for (int i = 0; i < 4; i++) params.add(like);
        }
        if (role != null) {
            where.add("role = ?");
            params.add(role);
        }
        return db.all("SELECT * FROM users " + (where.isEmpty() ? "" : "WHERE " + String.join(" AND ", where))
            + " ORDER BY date_joined DESC, id DESC", params.toArray()).stream().map(User::from).toList();
    }

    /** How many users have each role. */
    public Map<String, Long> countByRole() {
        Map<String, Long> counts = new HashMap<>();
        for (Row r : db.all("SELECT role, COUNT(*) AS n FROM users GROUP BY role")) counts.put(r.str("role"), r.num("n"));
        return counts;
    }

    /** Throws a unique violation if the username or email is taken. */
    public long insert(String username, String email, String passwordHash, String firstName, String lastName, String role,
            String phone, String dateJoined) {
        return db.insert("""
            INSERT INTO users (username, email, password, first_name, last_name, role, phone, date_joined)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", username, email, passwordHash, firstName, lastName, role, phone, dateJoined);
    }

    /**
     * Sets the given columns (and the password hash, when not null) in one transaction. With
     * `endSessions`, the user is also signed out everywhere.
     */
    public void update(long id, Map<String, Object> columns, String passwordHash, boolean endSessions) {
        StringBuilder sql = new StringBuilder("UPDATE users SET ");
        List<Object> params = new ArrayList<>();
        for (Map.Entry<String, Object> e : columns.entrySet()) {
            if (!params.isEmpty()) sql.append(", ");
            sql.append(e.getKey()).append(" = ?");
            params.add(e.getValue());
        }
        if (passwordHash != null) {
            sql.append(", password = ?");
            params.add(passwordHash);
        }
        params.add(id);
        db.tx(() -> {
            db.run(sql + " WHERE id = ?", params.toArray());
            if (endSessions) db.run("DELETE FROM sessions WHERE user_id = ?", id);
        });
    }
}
