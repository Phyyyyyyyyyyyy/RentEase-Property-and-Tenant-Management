package com.rentease.payments.repository;

import static com.rentease.properties.repository.PropertyRepository.runs;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.payments.entity.UtilityBill;

/** All SQL for the utility_bills table. A "view" adds unit_name and property_name. */
@Repository
public class UtilityBillRepository {
    private static final String VIEW_SELECT = """
        SELECT b.*, u.name AS unit_name, p.name AS property_name FROM utility_bills b
        JOIN applications a ON a.id = b.tenancy_id JOIN units u ON u.id = a.unit_id
        JOIN properties p ON p.id = u.property_id""";

    private final Db db;

    public UtilityBillRepository(Db db) {
        this.db = db;
    }

    /** Views of the tenant's bills: unpaid first, then newest due date. */
    public List<Row> findTenantViews(long tenantId) {
        return db.all(VIEW_SELECT + """
             WHERE a.tenant_id = ?
            ORDER BY CASE WHEN b.status = 'unpaid' THEN 0 ELSE 1 END, b.due_date DESC, b.id DESC""", tenantId);
    }

    /** Views of one tenancy's bills, newest due date first. */
    public List<Row> findTenancyViews(long tenancyId) {
        return db.all(VIEW_SELECT + " WHERE b.tenancy_id = ? ORDER BY b.due_date DESC, b.id DESC", tenancyId);
    }

    /** View: one of the tenant's bills, with tenant_id and owner_id. */
    public Optional<Row> findTenantBill(long id, long tenantId) {
        return Optional.ofNullable(db.get("""
            SELECT b.*, a.tenant_id, u.name AS unit_name, p.name AS property_name, p.owner_id
            FROM utility_bills b JOIN applications a ON a.id = b.tenancy_id JOIN units u ON u.id = a.unit_id
            JOIN properties p ON p.id = u.property_id WHERE b.id = ? AND a.tenant_id = ?""", id, tenantId));
    }

    /** View: a bill on a property the user owns or manages, with tenant_id. */
    public Optional<Row> findRunBill(long id, long userId) {
        return Optional.ofNullable(db.get("""
            SELECT b.*, a.tenant_id, u.name AS unit_name, p.name AS property_name
            FROM utility_bills b JOIN applications a ON a.id = b.tenancy_id JOIN units u ON u.id = a.unit_id
            JOIN properties p ON p.id = u.property_id WHERE b.id = ?""" + " AND " + runs("p"),
            id, userId, userId));
    }

    /** The bill, locked until the transaction ends (call inside db.tx). */
    public Optional<UtilityBill> lock(long id) {
        return Optional.ofNullable(UtilityBill.from(db.get("SELECT * FROM utility_bills WHERE id = ? FOR UPDATE", id)));
    }

    public long insert(long tenancyId, String category, String description, long amount, String dueDate, long createdById,
            String now) {
        return db.insert("""
            INSERT INTO utility_bills (tenancy_id, category, description, amount, due_date, created_by_id, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)""", tenancyId, category, description, amount, dueDate, createdById, now);
    }

    public void markPaid(long id, long paymentId, String at) {
        db.run("UPDATE utility_bills SET status = 'paid', payment_id = ?, paid_at = ? WHERE id = ? AND status = 'unpaid'",
            paymentId, at, id);
    }

    /** Makes the bill this payment settled unpaid again (the payment was voided). */
    public void reopen(long paymentId) {
        db.run("UPDATE utility_bills SET status = 'unpaid', payment_id = NULL, paid_at = NULL WHERE payment_id = ?", paymentId);
    }
}
