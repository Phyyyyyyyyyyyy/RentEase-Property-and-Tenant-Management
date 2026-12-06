package com.rentease.payments.repository;

import static com.rentease.properties.repository.PropertyRepository.runs;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;

/**
 * All SQL for the payments table. A "view" is a payment joined with its tenancy's unit,
 * property and tenant (PAYMENT_SELECT), which the payment lists show.
 */
@Repository
public class PaymentRepository {
    public static final String PAYMENT_SELECT = """
        SELECT pay.*, a.tenant_id, a.unit_id, u.name AS unit_name, p.name AS property_name, p.owner_id, p.manager_id,
          t.username AS t_username, t.first_name AS t_first_name, t.last_name AS t_last_name,
          t.profile_photo AS t_profile_photo
        FROM payments pay
        JOIN applications a ON a.id = pay.tenancy_id
        JOIN units u ON u.id = a.unit_id
        JOIN properties p ON p.id = u.property_id
        JOIN users t ON t.id = a.tenant_id""";
    public static final String PAYMENT_ORDER = "ORDER BY pay.paid_on DESC, pay.created_at DESC, pay.id DESC";

    private final Db db;

    public PaymentRepository(Db db) {
        this.db = db;
    }

    /** Views of every payment of the tenant, newest first. */
    public List<Row> findTenantViews(long tenantId) {
        return db.all(PAYMENT_SELECT + " WHERE a.tenant_id = ? " + PAYMENT_ORDER, tenantId);
    }

    /** Views of one tenancy's payments, newest first. */
    public List<Row> findTenancyViews(long tenancyId) {
        return db.all(PAYMENT_SELECT + " WHERE pay.tenancy_id = ? " + PAYMENT_ORDER, tenancyId);
    }

    /** Views of payments awaiting confirmation on properties the user owns or manages, oldest first. */
    public List<Row> findPendingRunViews(long userId) {
        return db.all(PAYMENT_SELECT + " WHERE " + runs("p") + " AND pay.status = 'pending' ORDER BY pay.created_at, pay.id",
            userId, userId);
    }

    /** View: a payment on a property the user owns or manages. */
    public Optional<Row> findRunView(long id, long userId) {
        return Optional.ofNullable(db.get(PAYMENT_SELECT + " WHERE pay.id = ? AND " + runs("p"), id, userId, userId));
    }

    /**
     * View for a receipt: a confirmed payment with its property address, tenant and owner
     * (t_* and o_* columns), owner_id and manager_id.
     */
    public Optional<Row> findReceiptView(long id) {
        return Optional.ofNullable(db.get("""
            SELECT pay.*, a.tenant_id, a.unit_id, u.name AS unit_name, p.name AS property_name, p.address, p.city,
              p.owner_id, p.manager_id,
              t.username AS t_username, t.first_name AS t_first_name, t.last_name AS t_last_name, t.email AS t_email,
              t.phone AS t_phone, t.profile_photo AS t_profile_photo,
              o.username AS o_username, o.first_name AS o_first_name, o.last_name AS o_last_name
            FROM payments pay JOIN applications a ON a.id = pay.tenancy_id JOIN units u ON u.id = a.unit_id
            JOIN properties p ON p.id = u.property_id JOIN users t ON t.id = a.tenant_id JOIN users o ON o.id = p.owner_id
            WHERE pay.id = ? AND pay.status = 'confirmed'""", id));
    }

    /** One tenancy's confirmed payments, oldest first (for the statement of account). */
    public List<Row> findConfirmedByTenancy(long tenancyId) {
        return db.all("SELECT * FROM payments WHERE tenancy_id = ? AND status = 'confirmed' ORDER BY paid_on, created_at, id", tenancyId);
    }

    /** Rent payments of a tenancy per status (status, total, n). Reservation and utility payments don't count toward bills. */
    public List<Row> rentTotalsByStatus(long tenancyId) {
        return db.all("""
            SELECT status, SUM(amount) AS total, COUNT(*) AS n FROM payments
            WHERE tenancy_id = ? AND kind NOT IN ('reservation', 'utility') GROUP BY status""", tenancyId);
    }

    /** True if the tenancy has any rent charge or payment on record. */
    public boolean tenancyHasRecords(long tenancyId) {
        return db.get("""
            SELECT 1 AS x FROM rent_charges WHERE tenancy_id = ?
            UNION ALL SELECT 1 AS x FROM payments WHERE tenancy_id = ?""", tenancyId, tenancyId) != null;
    }

    /** A payment that counts right away (recorded by the owner, or paid from the wallet). */
    public long insertConfirmed(long tenancyId, long amount, String method, String reference, String paidOn, String note,
            long recordedById, String now, String kind) {
        return db.insert("""
            INSERT INTO payments (tenancy_id, amount, method, reference_number, paid_on, note, status, recorded_by_id,
              reviewed_at, created_at, kind)
            VALUES (?, ?, ?, ?, ?, ?, 'confirmed', ?, ?, ?, ?)""",
            tenancyId, amount, method, reference, paidOn, note, recordedById, now, now, kind);
    }

    /** Moves a payment from `from` to `to` status. False if someone handled it in the meantime. */
    public boolean review(long id, String from, String to, String ownerNote, String now) {
        return db.run("UPDATE payments SET status = ?, reviewed_at = ?, owner_note = ? WHERE id = ? AND status = ?",
            to, now, ownerNote, id, from) != 0;
    }
}
