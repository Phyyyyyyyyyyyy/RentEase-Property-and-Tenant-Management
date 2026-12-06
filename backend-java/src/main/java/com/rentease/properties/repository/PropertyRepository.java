package com.rentease.properties.repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.properties.entity.Property;

/**
 * All SQL for the properties table. Methods returning {@link Property} read the table itself;
 * methods returning Row are "views" with extra columns joined in (counts, cover photo, manager).
 */
@Repository
public class PropertyRepository {
    /** SQL: the user owns or manages property `alias` (params: user id twice). */
    public static String runs(String alias) {
        return "(" + alias + ".owner_id = ? OR " + alias + ".manager_id = ?)";
    }

    /** SQL column: the cover photo (first by sort order) of property `p`, as cover_photo. */
    public static final String COVER_PHOTO = "(SELECT ph.path FROM property_photos ph WHERE ph.property_id = p.id"
        + " ORDER BY ph.sort_order, ph.id LIMIT 1) AS cover_photo";

    public static final String MANAGER_JOIN = "LEFT JOIN users m ON m.id = p.manager_id";
    public static final String MANAGER_COLUMNS = """
        m.username AS m_username, m.first_name AS m_first_name, m.last_name AS m_last_name,
          m.email AS m_email, m.phone AS m_phone, m.profile_photo AS m_profile_photo""";

    private final Db db;

    public PropertyRepository(Db db) {
        this.db = db;
    }

    public Optional<Property> findById(long id) {
        return Optional.ofNullable(Property.from(db.get("SELECT * FROM properties WHERE id = ?", id)));
    }

    /** The property if `ownerId` owns it. */
    public Optional<Property> findOwned(long id, long ownerId) {
        return Optional.ofNullable(Property.from(db.get("SELECT * FROM properties WHERE id = ? AND owner_id = ?", id, ownerId)));
    }

    /** View: the property with its manager's details, if `userId` owns or manages it. */
    public Optional<Row> findRunView(long id, long userId) {
        return Optional.ofNullable(db.get("SELECT p.*, " + MANAGER_COLUMNS + " FROM properties p " + MANAGER_JOIN
            + " WHERE p.id = ? AND " + runs("p"), id, userId, userId));
    }

    /** View: every property `userId` owns or manages, with unit, vacancy and pending-application counts. */
    public List<Row> findRunViews(long userId) {
        return db.all("""
            SELECT p.*, %s, %s,
              (SELECT COUNT(*) FROM units u WHERE u.property_id = p.id) AS unit_count,
              (SELECT COUNT(*) FROM units u WHERE u.property_id = p.id AND u.status = 'vacant') AS vacant_count,
              (SELECT COUNT(*) FROM applications a JOIN units u ON u.id = a.unit_id
                WHERE u.property_id = p.id AND a.status = 'pending') AS pending_count
            FROM properties p %s WHERE %s ORDER BY p.name, p.id""".formatted(MANAGER_COLUMNS, COVER_PHOTO, MANAGER_JOIN, runs("p")),
            userId, userId);
    }

    /** The owner's properties by name (for the expense form and the report). */
    public List<Property> findByOwner(long ownerId) {
        return db.all("SELECT * FROM properties WHERE owner_id = ? ORDER BY name, id", ownerId).stream().map(Property::from).toList();
    }

    /** True if `ownerId` has another property (not `exceptId`) with this name, address and city (any case). */
    public boolean duplicateExists(long ownerId, String name, String address, String city, long exceptId) {
        return db.get("""
            SELECT 1 AS x FROM properties WHERE owner_id = ? AND LOWER(name) = LOWER(?) AND LOWER(address) = LOWER(?)
            AND LOWER(city) = LOWER(?) AND id <> ?""", ownerId, name, address, city, exceptId) != null;
    }

    /** Throws a unique violation on a duplicate. */
    public long insert(long ownerId, String name, String type, String address, String city, String description,
            String amenities, String createdAt) {
        return db.insert("""
            INSERT INTO properties (owner_id, name, property_type, address, city, description, amenities, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", ownerId, name, type, address, city, description, amenities, createdAt);
    }

    /** Throws a unique violation on a duplicate. */
    public void update(long id, String name, String type, String address, String city, String description, String amenities) {
        db.run("""
            UPDATE properties SET name = ?, property_type = ?, address = ?, city = ?, description = ?, amenities = ?
            WHERE id = ?""", name, type, address, city, description, amenities, id);
    }

    /** Deletes the property; its units, photos and expenses go with it (ON DELETE CASCADE). */
    public void delete(long id) {
        db.run("DELETE FROM properties WHERE id = ?", id);
    }

    public void setManager(long id, Long managerId) {
        db.run("UPDATE properties SET manager_id = ? WHERE id = ?", managerId, id);
    }

    /** True if any unit of the property has a tenancy (approved application) or any payment on record. */
    public boolean hasTenancyRecords(long id) {
        return UnitRepository.tenancyRecordExists(db, "u.property_id = ?", id);
    }

    /**
     * View for the tenant's Browse page: every property with at least one unit, with its vacancy
     * count, unit count, "starts at" rent and cover photo. Properties with a vacancy come first.
     *
     * @param search  matched against name, address and city (lower case), or "" for all
     * @param type    a property type, or "" for all
     * @param maxRent the most the cheapest unit may cost, in centavos, or null
     */
    public List<Row> browse(String search, String type, Long maxRent, boolean availableOnly) {
        String vacant = "SUM(CASE WHEN u.status = 'vacant' THEN 1 ELSE 0 END)";
        // "Starts at": the cheapest vacant unit, or the cheapest unit when none is vacant.
        String minRent = "COALESCE(MIN(CASE WHEN u.status = 'vacant' THEN u.monthly_rent END), MIN(u.monthly_rent))";
        List<String> where = new ArrayList<>();
        List<String> having = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (availableOnly) having.add(vacant + " > 0");
        if (!search.isEmpty()) {
            String like = "%" + search.toLowerCase().replaceAll("([\\\\%_])", "\\\\$1") + "%";
            where.add("(LOWER(p.name) LIKE ? ESCAPE '\\' OR LOWER(p.address) LIKE ? ESCAPE '\\' OR LOWER(p.city) LIKE ? ESCAPE '\\')");
            params.add(like);
            params.add(like);
            params.add(like);
        }
        if (!type.isEmpty()) {
            where.add("p.property_type = ?");
            params.add(type);
        }
        if (maxRent != null) {
            having.add(minRent + " <= ?");
            params.add(maxRent);
        }
        return db.all("""
            SELECT p.*, %s AS vacant_count, COUNT(u.id) AS unit_count, %s AS min_rent, %s
            FROM properties p JOIN units u ON u.property_id = p.id
            %s
            GROUP BY p.id%s
            ORDER BY CASE WHEN %s > 0 THEN 0 ELSE 1 END, p.name, p.id""".formatted(vacant, minRent, COVER_PHOTO,
                where.isEmpty() ? "" : "WHERE " + String.join(" AND ", where),
                having.isEmpty() ? "" : " HAVING " + String.join(" AND ", having), vacant), params.toArray());
    }
}
