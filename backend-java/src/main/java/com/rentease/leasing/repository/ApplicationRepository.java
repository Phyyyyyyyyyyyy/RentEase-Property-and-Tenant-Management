package com.rentease.leasing.repository;

import static com.rentease.properties.repository.PropertyRepository.runs;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Repository;

import com.rentease.accounts.service.Users;
import com.rentease.db.Db;
import com.rentease.db.Row;

/**
 * All SQL for the applications table. A "view" is an application row joined with its unit,
 * property and tenant (APPLICATION_SELECT), which the application lists show.
 *
 * Every update only applies while the application is still pending, so two people acting on
 * it at the same moment can't both succeed (the method returns 0 / false for the loser).
 */
@Repository
public class ApplicationRepository {
    public static final String APPLICATION_SELECT = """
        SELECT a.*, u.name AS unit_name, u.monthly_rent AS unit_rent, u.status AS unit_status, u.property_id,
          p.name AS property_name, p.address AS property_address, p.city AS property_city, p.owner_id,
          t.username AS t_username, t.first_name AS t_first_name, t.last_name AS t_last_name,
          t.email AS t_email, t.phone AS t_phone, t.profile_photo AS t_profile_photo
        FROM applications a
        JOIN units u ON u.id = a.unit_id
        JOIN properties p ON p.id = u.property_id
        JOIN users t ON t.id = a.tenant_id""";
    private static final String NEWEST_FIRST = " ORDER BY a.created_at DESC, a.id DESC";

    private final Db db;

    public ApplicationRepository(Db db) {
        this.db = db;
    }

    /** The tenant's user columns of an application view, as a user Row. */
    public static Row tenantOf(Row view) {
        return Users.person("id", view.get("tenant_id"), "username", view.get("t_username"), "first_name", view.get("t_first_name"),
            "last_name", view.get("t_last_name"), "email", view.get("t_email"), "phone", view.get("t_phone"),
            "profile_photo", view.get("t_profile_photo"));
    }

    /** View: one of the tenant's own applications. */
    public Optional<Row> findTenantView(long id, long tenantId) {
        return Optional.ofNullable(db.get(APPLICATION_SELECT + " WHERE a.id = ? AND a.tenant_id = ?", id, tenantId));
    }

    /** View: an application for a property the user owns or manages. */
    public Optional<Row> findRunView(long id, long userId) {
        return Optional.ofNullable(db.get(APPLICATION_SELECT + " WHERE a.id = ? AND " + runs("p"), id, userId, userId));
    }

    /** Views of the tenant's applications, newest first. */
    public List<Row> findTenantViews(long tenantId) {
        return db.all(APPLICATION_SELECT + " WHERE a.tenant_id = ?" + NEWEST_FIRST, tenantId);
    }

    /** Views of the applications for properties the user owns or manages, newest first. */
    public List<Row> findRunViews(long userId) {
        return db.all(APPLICATION_SELECT + " WHERE " + runs("p") + NEWEST_FIRST, userId, userId);
    }

    /** Units of a property the tenant has a pending application for, newest application first. */
    public List<Long> pendingUnitIds(long tenantId, long propertyId) {
        return db.all("""
            SELECT a.unit_id FROM applications a JOIN units u ON u.id = a.unit_id
            WHERE a.tenant_id = ? AND a.status = 'pending' AND u.property_id = ? ORDER BY a.created_at DESC, a.id DESC""",
            tenantId, propertyId).stream().map(r -> r.lng("unit_id")).toList();
    }

    public boolean hasPending(long tenantId, long unitId) {
        return db.get("SELECT 1 AS x FROM applications WHERE tenant_id = ? AND unit_id = ? AND status = 'pending'",
            tenantId, unitId) != null;
    }

    /** A new pending application. Throws a unique violation if the tenant already has one pending for the unit. */
    public long insert(long tenantId, long unitId, String message, String preferredMoveIn, String now) {
        return db.insert("""
            INSERT INTO applications (tenant_id, unit_id, message, preferred_move_in, status, created_at, updated_at)
            VALUES (?, ?, ?, ?, 'pending', ?, ?)""", tenantId, unitId, message, preferredMoveIn, now, now);
    }

    /** The tenant edits a pending application. False if it is no longer pending. */
    public boolean updatePending(long id, String preferredMoveIn, String message, String now) {
        return db.run("UPDATE applications SET preferred_move_in = ?, message = ?, updated_at = ? WHERE id = ? AND status = 'pending'",
            preferredMoveIn, message, now, id) != 0;
    }

    /** Withdraw one pending application. False if it is no longer pending. */
    public boolean withdraw(long id, String now) {
        return db.run("UPDATE applications SET status = 'withdrawn', updated_at = ? WHERE id = ? AND status = 'pending'", now, id) != 0;
    }

    /** Approves a pending application. False if it is no longer pending. */
    public boolean approve(long id, String now) {
        return db.run("UPDATE applications SET status = 'approved', approved_at = ?, updated_at = ? WHERE id = ? AND status = 'pending'",
            now, now, id) != 0;
    }

    /** Reject one pending application. False if it has already been decided or withdrawn. */
    public boolean reject(long id, String reason, String now) {
        return db.run("""
            UPDATE applications SET status = 'rejected', rejection_reason = ?, updated_at = ?
            WHERE id = ? AND status = 'pending'""", reason, now, id) != 0;
    }

    /** Reject other pending applications for the unit and return the affected tenants. */
    public List<Long> rejectOtherPending(long unitId, long exceptId, String reason, String now) {
        return db.all("""
            UPDATE applications SET status = 'rejected', rejection_reason = ?, updated_at = ?
            WHERE unit_id = ? AND status = 'pending' AND id <> ? RETURNING tenant_id""",
            reason, now, unitId, exceptId).stream().map(o -> o.lng("tenant_id")).toList();
    }

    /** Serialize operations that may grant this tenant an active rental. */
    public void lockTenant(long tenantId) {
        db.get("SELECT id FROM users WHERE id = ? FOR NO KEY UPDATE", tenantId);
    }

    /** For each unit, the id of the most recently approved application (its current tenancy). */
    public Map<Long, Long> latestApprovedByUnit(Collection<Long> unitIds) {
        Map<Long, Long> latest = new HashMap<>();
        Set<Long> ids = new LinkedHashSet<>(unitIds);
        if (ids.isEmpty()) return latest;
        String marks = ids.stream().map(i -> "?").collect(Collectors.joining(", "));
        for (Row row : db.all("""
                SELECT id, unit_id FROM applications
                WHERE status = 'approved' AND approved_at IS NOT NULL AND unit_id IN (%s)
                ORDER BY unit_id, approved_at DESC, id DESC""".formatted(marks), ids.toArray())) {
            latest.putIfAbsent(row.num("unit_id"), row.id());
        }
        return latest;
    }
}
