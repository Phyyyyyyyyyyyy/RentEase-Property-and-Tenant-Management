package com.rentease.properties.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.properties.entity.PropertyPhoto;

/** All SQL for the property_photos table. */
@Repository
public class PropertyPhotoRepository {
    private final Db db;

    public PropertyPhotoRepository(Db db) {
        this.db = db;
    }

    /** A property's photos, cover first. */
    public List<PropertyPhoto> findByProperty(long propertyId) {
        return db.all("SELECT * FROM property_photos WHERE property_id = ? ORDER BY sort_order, id", propertyId)
            .stream().map(PropertyPhoto::from).toList();
    }

    /** The photo if its property belongs to `ownerId`. */
    public Optional<PropertyPhoto> findOwned(long id, long ownerId) {
        return Optional.ofNullable(PropertyPhoto.from(db.get("""
            SELECT ph.* FROM property_photos ph JOIN properties p ON p.id = ph.property_id
            WHERE ph.id = ? AND p.owner_id = ?""", id, ownerId)));
    }

    public long countByProperty(long propertyId) {
        return db.get("SELECT COUNT(*) AS n FROM property_photos WHERE property_id = ?", propertyId).num("n");
    }

    /**
     * Adds a photo at the end of the property's list, unless it already has `max` photos (then
     * returns false). Locking the property makes two uploads at once count one after the other.
     * Call inside a transaction.
     */
    public boolean addLast(long propertyId, String path, int max, String createdAt) {
        db.get("SELECT id FROM properties WHERE id = ? FOR UPDATE", propertyId);
        Row taken = db.get("SELECT COUNT(*) AS n, COALESCE(MAX(sort_order), -1) AS last FROM property_photos WHERE property_id = ?",
            propertyId);
        if (taken.num("n") >= max) return false;
        db.insert("INSERT INTO property_photos (property_id, path, sort_order, created_at) VALUES (?, ?, ?, ?)",
            propertyId, path, taken.num("last") + 1, createdAt);
        return true;
    }

    /** Moves the photo before all the others of its property, making it the cover. */
    public void makeCover(long id, long propertyId) {
        db.run("""
            UPDATE property_photos SET sort_order = (SELECT MIN(sort_order) - 1 FROM property_photos WHERE property_id = ?)
            WHERE id = ?""", propertyId, id);
    }

    public void delete(long id) {
        db.run("DELETE FROM property_photos WHERE id = ?", id);
    }
}
