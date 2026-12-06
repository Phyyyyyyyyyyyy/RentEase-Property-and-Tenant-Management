package com.rentease.admin.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.admin.entity.ReferralCode;
import com.rentease.db.Db;
import com.rentease.db.Row;

/** All SQL for the referral_codes table. */
@Repository
public class ReferralCodeRepository {
    /** A code with who created it and how many accounts used it (for the admin list). */
    private static final String VIEW_SQL = """
        SELECT rc.*, c.username AS creator_username, c.first_name AS creator_first_name, c.last_name AS creator_last_name,
          (SELECT COUNT(*) FROM users u WHERE u.referral_code_id = rc.id) AS uses
        FROM referral_codes rc LEFT JOIN users c ON c.id = rc.created_by_id""";

    private final Db db;

    public ReferralCodeRepository(Db db) {
        this.db = db;
    }

    /** Every code, newest first, with its creator and use count. */
    public List<Row> findAllViews() {
        return db.all(VIEW_SQL + " ORDER BY rc.created_at DESC, rc.id DESC");
    }

    /** One code with its creator and use count. */
    public Optional<Row> findViewById(long id) {
        return Optional.ofNullable(db.get(VIEW_SQL + " WHERE rc.id = ?", id));
    }

    /** The active code matching `code` (already upper-case). */
    public Optional<ReferralCode> findActiveByCode(String code) {
        return Optional.ofNullable(ReferralCode.from(db.get("SELECT * FROM referral_codes WHERE UPPER(code) = ? AND is_active = 1", code)));
    }

    /** Throws a unique violation if the code already exists. */
    public long insert(String code, String role, String label, long createdById, String createdAt) {
        return db.insert("INSERT INTO referral_codes (code, role, label, is_active, created_by_id, created_at) VALUES (?, ?, ?, 1, ?, ?)",
            code, role, label, createdById, createdAt);
    }

    public void update(long id, String label, boolean active) {
        db.run("UPDATE referral_codes SET label = ?, is_active = ? WHERE id = ?", label, active ? 1 : 0, id);
    }

    public void delete(long id) {
        db.run("DELETE FROM referral_codes WHERE id = ?", id);
    }
}
