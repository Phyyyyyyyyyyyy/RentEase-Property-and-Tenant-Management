package com.rentease.accounts.repository;

import static com.rentease.accounts.service.Users.count;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.payments.repository.PaymentRepository;
import com.rentease.properties.repository.PropertyRepository;

/**
 * The counting and summary queries behind the dashboards and the sidebar badges. "Runner" means
 * an owner or property manager: someone who runs properties.
 */
@Repository
public class DashboardRepository {
    private static final String RUNS = PropertyRepository.runs("p");
    private static final String RUNNER_UNITS =
        "SELECT COUNT(*) AS n FROM units u JOIN properties p ON p.id = u.property_id WHERE " + RUNS;

    private final Db db;

    public DashboardRepository(Db db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ badges

    public long tenantPendingApplications(long tenantId) {
        return count(db, "SELECT COUNT(*) AS n FROM applications WHERE tenant_id = ? AND status = 'pending'", tenantId);
    }

    public long runnerPendingApplications(long userId) {
        return count(db, """
            SELECT COUNT(*) AS n FROM applications a JOIN units u ON u.id = a.unit_id
            JOIN properties p ON p.id = u.property_id WHERE %s AND a.status = 'pending'""".formatted(RUNS),
            userId, userId);
    }

    /** Older manually submitted payments awaiting review on properties the user owns or manages. */
    public long runnerPendingPayments(long userId) {
        return count(db, """
            SELECT COUNT(*) AS n FROM payments pay JOIN applications a ON a.id = pay.tenancy_id
            JOIN units u ON u.id = a.unit_id JOIN properties p ON p.id = u.property_id
            WHERE %s AND pay.status = 'pending'""".formatted(RUNS), userId, userId);
    }

    public long unreadNotifications(long userId) {
        return count(db, "SELECT COUNT(*) AS n FROM notifications WHERE user_id = ? AND is_read = 0", userId);
    }

    // ------------------------------------------------------------------- admin

    /** Accounts per role, e.g. {"tenant": 12, "owner": 3}. */
    public Map<String, Long> usersPerRole() {
        Map<String, Long> counts = new HashMap<>();
        for (Row r : db.all("SELECT role, COUNT(*) AS n FROM users GROUP BY role")) counts.put(r.str("role"), r.num("n"));
        return counts;
    }

    public List<Row> newestUsers(int limit) {
        return db.all("SELECT * FROM users ORDER BY date_joined DESC, id DESC LIMIT ?", limit);
    }

    public long totalUsers() {
        return count(db, "SELECT COUNT(*) AS n FROM users");
    }

    public long activeUsers() {
        return count(db, "SELECT COUNT(*) AS n FROM users WHERE is_active = 1");
    }

    public long activeReferralCodes() {
        return count(db, "SELECT COUNT(*) AS n FROM referral_codes WHERE is_active = 1");
    }

    // ------------------------------------------------------ owner and manager

    /** Pending applications on the user's properties, newest first, with the tenant's name and photo. */
    public List<Row> runnerPendingApplicationRows(long userId) {
        return db.all("""
            SELECT a.id, a.created_at, u.name AS unit_name, p.name AS property_name, a.tenant_id,
              t.username AS t_username, t.first_name AS t_first_name, t.last_name AS t_last_name,
              t.profile_photo AS t_profile_photo
            FROM applications a JOIN units u ON u.id = a.unit_id JOIN properties p ON p.id = u.property_id
            JOIN users t ON t.id = a.tenant_id
            WHERE %s AND a.status = 'pending'
            ORDER BY a.created_at DESC, a.id DESC""".formatted(RUNS), userId, userId);
    }

    public long runnerProperties(long userId) {
        return count(db, "SELECT COUNT(*) AS n FROM properties p WHERE " + RUNS, userId, userId);
    }

    public long runnerUnits(long userId) {
        return count(db, RUNNER_UNITS, userId, userId);
    }

    /** Units on the user's properties with this status ("vacant", "occupied", ...). */
    public long runnerUnits(long userId, String status) {
        return count(db, RUNNER_UNITS + " AND u.status = ?", userId, userId, status);
    }

    /** The oldest pending payment submissions on the user's properties. */
    public List<Row> runnerPendingPaymentRows(long userId, int limit) {
        return db.all(PaymentRepository.PAYMENT_SELECT + " WHERE " + RUNS
            + " AND pay.status = 'pending' ORDER BY pay.created_at, pay.id LIMIT ?", userId, userId, limit);
    }

    /** Confirmed payments on the user's properties paid on or after `since` (centavos). */
    public long runnerReceivedSince(long userId, String since) {
        return count(db, """
            SELECT COALESCE(SUM(pay.amount), 0) AS n FROM payments pay
            JOIN applications a ON a.id = pay.tenancy_id JOIN units u ON u.id = a.unit_id JOIN properties p ON p.id = u.property_id
            WHERE %s AND pay.status = 'confirmed' AND pay.paid_on >= ?""".formatted(RUNS), userId, userId, since);
    }

    /** Each of the user's properties with its unit counts by status and its pending applications. */
    public List<Row> runnerPropertySummaries(long userId) {
        return db.all("""
            SELECT p.id, p.name, COUNT(u.id) AS units,
              COUNT(u.id) FILTER (WHERE u.status = 'occupied') AS occupied,
              COUNT(u.id) FILTER (WHERE u.status = 'vacant') AS vacant,
              (SELECT COUNT(*) FROM applications a JOIN units pu ON pu.id = a.unit_id
                WHERE pu.property_id = p.id AND a.status = 'pending') AS pending
            FROM properties p LEFT JOIN units u ON u.property_id = p.id
            WHERE %s GROUP BY p.id, p.name ORDER BY p.name, p.id""".formatted(RUNS), userId, userId);
    }

    // ------------------------------------------------------------------ tenant

    public long vacantUnits() {
        return count(db, "SELECT COUNT(*) AS n FROM units WHERE status = 'vacant'");
    }

    public long tenantApplications(long tenantId) {
        return count(db, "SELECT COUNT(*) AS n FROM applications WHERE tenant_id = ?", tenantId);
    }

    public long tenantApplications(long tenantId, String status) {
        return count(db, "SELECT COUNT(*) AS n FROM applications WHERE tenant_id = ? AND status = ?", tenantId, status);
    }

    /** The tenant's latest applications: open ones first, then the newest. */
    public List<Row> tenantRecentApplications(long tenantId, int limit) {
        return db.all("""
            SELECT a.id, a.status, a.created_at, u.name AS unit_name, u.monthly_rent, p.id AS property_id, p.name AS property_name,
              %s
            FROM applications a JOIN units u ON u.id = a.unit_id JOIN properties p ON p.id = u.property_id
            WHERE a.tenant_id = ?
            ORDER BY CASE a.status WHEN 'pending' THEN 0 WHEN 'approved' THEN 1 ELSE 2 END, a.created_at DESC, a.id DESC
            LIMIT ?""".formatted(PropertyRepository.COVER_PHOTO), tenantId, limit);
    }

    public List<Row> tenantRecentPayments(long tenantId, int limit) {
        return db.all(PaymentRepository.PAYMENT_SELECT + " WHERE a.tenant_id = ? " + PaymentRepository.PAYMENT_ORDER + " LIMIT ?",
            tenantId, limit);
    }
}
