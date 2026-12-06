package com.rentease.properties.entity;

import com.rentease.db.Row;

/**
 * A row of the property_photos table. The file itself is in media storage (Supabase Storage on
 * the live site); `path` points to it. The photo with the lowest sortOrder is the cover.
 */
public record PropertyPhoto(long id, long propertyId, String path, long sortOrder, String createdAt) {
    /** Photos per property, and the largest photo accepted. */
    public static final int MAX_PHOTOS = 10;
    public static final long MAX_BYTES = 5L * 1024 * 1024;

    public static PropertyPhoto from(Row row) {
        if (row == null) return null;
        return new PropertyPhoto(row.id(), row.num("property_id"), row.text("path"), row.num("sort_order"), row.str("created_at"));
    }
}
