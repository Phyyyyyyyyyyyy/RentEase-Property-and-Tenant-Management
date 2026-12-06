package com.rentease.properties.entity;

import java.util.List;
import java.util.Map;

import com.rentease.accounts.service.Users;
import com.rentease.db.Row;

/**
 * A row of the properties table: a building or house an owner rents out. Its units are in the
 * units table.
 *
 * @param managerId the Property Manager the owner assigned, or null
 * @param amenities comma-separated, e.g. "Wi-Fi, Parking"
 */
public record Property(long id, long ownerId, Long managerId, String name, String propertyType, String address,
        String city, String description, String amenities, String createdAt) {

    public static final List<String[]> TYPES = List.of(
        new String[] {"apartment", "Apartment"},
        new String[] {"house", "House"},
        new String[] {"townhouse", "Townhouse"},
        new String[] {"studio", "Studio"},
        new String[] {"condo", "Condominium"},
        new String[] {"boarding", "Boarding House"});
    public static final Map<String, String> TYPE_LABEL = Users.labels(TYPES);

    public static Property from(Row row) {
        if (row == null) return null;
        return new Property(row.id(), row.num("owner_id"), row.lng("manager_id"), row.text("name"), row.text("property_type"),
            row.text("address"), row.text("city"), row.text("description"), row.text("amenities"), row.str("created_at"));
    }

    /** "Apartment", "Condominium", ... */
    public String typeLabel() {
        return TYPE_LABEL.get(propertyType);
    }

    /** The amenities as a list, e.g. ["Wi-Fi", "Parking"]. */
    public List<String> amenityList() {
        return java.util.Arrays.stream(amenities.split(",")).map(String::strip).filter(a -> !a.isEmpty()).toList();
    }
}
