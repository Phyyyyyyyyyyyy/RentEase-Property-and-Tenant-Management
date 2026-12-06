package com.rentease.properties.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.properties.entity.Unit;

/** All SQL for the units table. */
@Repository
public class UnitRepository {
    private final Db db;

    public UnitRepository(Db db) {
        this.db = db;
    }

    public Optional<Unit> findById(long id) {
        return Optional.ofNullable(Unit.from(db.get("SELECT * FROM units WHERE id = ?", id)));
    }

    /** The unit if its property belongs to `ownerId`. */
    public Optional<Unit> findOwned(long id, long ownerId) {
        return Optional.ofNullable(Unit.from(db.get("""
            SELECT u.* FROM units u JOIN properties p ON p.id = u.property_id
            WHERE u.id = ? AND p.owner_id = ?""", id, ownerId)));
    }

    /** Lock the chosen unit while creating an application, provided it is still vacant. */
    public Optional<Unit> lockVacantInProperty(long id, long propertyId) {
        return Optional.ofNullable(Unit.from(db.get("SELECT * FROM units WHERE id = ? AND property_id = ? AND status = 'vacant' FOR NO KEY UPDATE",
            id, propertyId)));
    }

    /** A property's units by name. */
    public List<Unit> findByProperty(long propertyId) {
        return db.all("SELECT * FROM units WHERE property_id = ? ORDER BY name, id", propertyId).stream().map(Unit::from).toList();
    }

    /** View: a property's units by name, each with its number of pending applications (pending_count). */
    public List<Row> findViewsWithPendingCounts(long propertyId) {
        return db.all("""
            SELECT u.*, (SELECT COUNT(*) FROM applications a WHERE a.unit_id = u.id AND a.status = 'pending') AS pending_count
            FROM units u WHERE u.property_id = ? ORDER BY u.name, u.id""", propertyId);
    }

    /** True if the property already has another unit (not `exceptId`) with this name (any case). */
    public boolean nameTaken(long propertyId, String name, long exceptId) {
        return db.get("SELECT 1 AS x FROM units WHERE property_id = ? AND LOWER(name) = LOWER(?) AND id <> ?",
            propertyId, name, exceptId) != null;
    }

    /** `v` holds the unit form's columns. Throws a unique violation on a duplicate name. */
    public long insert(long propertyId, Map<String, Object> v) {
        return db.insert("""
            INSERT INTO units (property_id, name, bedrooms, bathrooms, floor_area, monthly_rent, status, listing_type,
              contract_price, term_years, interest_rate_bp, reservation_fee, payment_interval_months)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", propertyId, v.get("name"), v.get("bedrooms"), v.get("bathrooms"),
            v.get("floor_area"), v.get("monthly_rent"), v.get("status"), v.get("listing_type"), v.get("contract_price"),
            v.get("term_years"), v.get("interest_rate_bp"), v.get("reservation_fee"), v.get("payment_interval_months"));
    }

    /** `v` holds the unit form's columns. Throws a unique violation on a duplicate name. */
    public void update(long id, Map<String, Object> v) {
        db.run("""
            UPDATE units SET name = ?, bedrooms = ?, bathrooms = ?, floor_area = ?, monthly_rent = ?, status = ?,
              listing_type = ?, contract_price = ?, term_years = ?, interest_rate_bp = ?, reservation_fee = ?,
              payment_interval_months = ?
            WHERE id = ?""", v.get("name"), v.get("bedrooms"), v.get("bathrooms"), v.get("floor_area"), v.get("monthly_rent"),
            v.get("status"), v.get("listing_type"), v.get("contract_price"), v.get("term_years"), v.get("interest_rate_bp"),
            v.get("reservation_fee"), v.get("payment_interval_months"), id);
    }

    public void delete(long id) {
        db.run("DELETE FROM units WHERE id = ?", id);
    }

    /**
     * Marks the unit occupied, but only if it is still vacant. Returns false if it was already
     * occupied, so two approvals at the same moment can't both rent it.
     */
    public boolean markOccupiedIfVacant(long id) {
        return db.run("UPDATE units SET status = 'occupied' WHERE id = ? AND status = 'vacant'", id) != 0;
    }

    /** Lock the unit first when changing a lease and its occupancy in the same transaction. */
    public void lock(long id) {
        db.get("SELECT id FROM units WHERE id = ? FOR NO KEY UPDATE", id);
    }

    public void markVacant(long id) {
        db.run("UPDATE units SET status = 'vacant' WHERE id = ? AND status = 'occupied'", id);
    }

    /** True if the unit has a tenancy (approved application) or any payment on record. */
    public boolean hasTenancyRecords(long id) {
        return tenancyRecordExists(db, "u.id = ?", id);
    }

    /** True if the units matching `where` have a tenancy (approved application) or any payment on record. */
    static boolean tenancyRecordExists(Db db, String where, long value) {
        return db.get("""
            SELECT 1 AS x FROM applications a JOIN units u ON u.id = a.unit_id
            WHERE %s AND (a.approved_at IS NOT NULL OR EXISTS (SELECT 1 FROM payments pay WHERE pay.tenancy_id = a.id))
            LIMIT 1""".formatted(where), value) != null;
    }
}
