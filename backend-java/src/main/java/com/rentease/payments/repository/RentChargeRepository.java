package com.rentease.payments.repository;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;

/**
 * All SQL for the rent_charges table: one bill per billing period of a tenancy (period = the
 * first day of its month, due on the last day of that month).
 */
@Repository
public class RentChargeRepository {
    private final Db db;

    public RentChargeRepository(Db db) {
        this.db = db;
    }

    /** The periods a tenancy already has a charge for. */
    public Set<String> periodsOf(long tenancyId) {
        Set<String> existing = new HashSet<>();
        for (Row r : db.all("SELECT period FROM rent_charges WHERE tenancy_id = ?", tenancyId)) existing.add(r.str("period"));
        return existing;
    }

    /** Adds a charge unless that period already has one. */
    public void insertIfMissing(long tenancyId, String period, long amount, String dueDate, String createdAt, int months) {
        db.run("""
            INSERT INTO rent_charges (tenancy_id, period, amount, due_date, created_at, months) VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT DO NOTHING""", tenancyId, period, amount, dueDate, createdAt, months);
    }

    /** A tenancy's charges, oldest first. */
    public List<Row> findByTenancy(long tenancyId) {
        return db.all("SELECT * FROM rent_charges WHERE tenancy_id = ? ORDER BY period", tenancyId);
    }
}
