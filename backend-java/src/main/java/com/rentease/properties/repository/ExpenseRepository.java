package com.rentease.properties.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.properties.entity.Expense;

/** All SQL for the expenses table, plus the payment totals the financial report needs. */
@Repository
public class ExpenseRepository {
    private final Db db;

    public ExpenseRepository(Db db) {
        this.db = db;
    }

    /**
     * View: the owner's expenses between two dates (inclusive), newest first, each with its
     * property_name. `propertyId` null means all their properties.
     */
    public List<Row> findViews(long ownerId, String start, String end, Long propertyId) {
        List<Object> params = new ArrayList<>(List.of(ownerId, start, end));
        String where = "p.owner_id = ? AND e.spent_on >= ? AND e.spent_on <= ?";
        if (propertyId != null) {
            where += " AND e.property_id = ?";
            params.add(propertyId);
        }
        return db.all("""
            SELECT e.*, p.name AS property_name FROM expenses e JOIN properties p ON p.id = e.property_id
            WHERE %s ORDER BY e.spent_on DESC, e.id DESC""".formatted(where), params.toArray());
    }

    /** View: the owner's expenses between two dates, oldest first (for the CSV export). */
    public List<Row> findViewsOldestFirst(long ownerId, String start, String end) {
        return db.all("""
            SELECT e.*, p.name AS property_name FROM expenses e JOIN properties p ON p.id = e.property_id
            WHERE p.owner_id = ? AND e.spent_on >= ? AND e.spent_on <= ? ORDER BY e.spent_on, e.id""", ownerId, start, end);
    }

    /** The expense if its property belongs to `ownerId`. */
    public Optional<Expense> findOwned(long id, long ownerId) {
        return Optional.ofNullable(Expense.from(db.get(
            "SELECT e.* FROM expenses e JOIN properties p ON p.id = e.property_id WHERE e.id = ? AND p.owner_id = ?", id, ownerId)));
    }

    public long insert(long propertyId, String category, long amount, String spentOn, String note, String createdAt) {
        return db.insert("INSERT INTO expenses (property_id, category, amount, spent_on, note, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            propertyId, category, amount, spentOn, note, createdAt);
    }

    public void delete(long id) {
        db.run("DELETE FROM expenses WHERE id = ?", id);
    }

    /** Expenses per property and category between two dates (property_id, category, total). */
    public List<Row> totalsByPropertyAndCategory(long ownerId, String start, String end) {
        return db.all("""
            SELECT e.property_id, e.category, SUM(e.amount) AS total FROM expenses e JOIN properties p ON p.id = e.property_id
            WHERE p.owner_id = ? AND e.spent_on >= ? AND e.spent_on <= ? GROUP BY e.property_id, e.category""",
            ownerId, start, end);
    }

    /** Expenses per month ("YYYY-MM") between two dates (month, total). */
    public List<Row> totalsByMonth(long ownerId, String start, String end) {
        return db.all("""
            SELECT SUBSTR(e.spent_on, 1, 7) AS month, SUM(e.amount) AS total FROM expenses e JOIN properties p ON p.id = e.property_id
            WHERE p.owner_id = ? AND e.spent_on >= ? AND e.spent_on <= ? GROUP BY SUBSTR(e.spent_on, 1, 7)""",
            ownerId, start, end);
    }

    /** Confirmed payments per property between two dates (property_id, total, n), the report's income. */
    public List<Row> incomeByProperty(long ownerId, String start, String end) {
        return db.all("""
            SELECT u.property_id, SUM(pay.amount) AS total, COUNT(*) AS n FROM payments pay
            JOIN applications a ON a.id = pay.tenancy_id JOIN units u ON u.id = a.unit_id JOIN properties p ON p.id = u.property_id
            WHERE p.owner_id = ? AND pay.status = 'confirmed' AND pay.paid_on >= ? AND pay.paid_on <= ?
            GROUP BY u.property_id""", ownerId, start, end);
    }

    /** Confirmed payments per month ("YYYY-MM") between two dates (month, total). */
    public List<Row> incomeByMonth(long ownerId, String start, String end) {
        return db.all("""
            SELECT SUBSTR(pay.paid_on, 1, 7) AS month, SUM(pay.amount) AS total FROM payments pay
            JOIN applications a ON a.id = pay.tenancy_id JOIN units u ON u.id = a.unit_id JOIN properties p ON p.id = u.property_id
            WHERE p.owner_id = ? AND pay.status = 'confirmed' AND pay.paid_on >= ? AND pay.paid_on <= ?
            GROUP BY SUBSTR(pay.paid_on, 1, 7)""", ownerId, start, end);
    }
}
