package com.rentease.properties.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.rentease.accounts.service.Users;
import com.rentease.db.Row;
import com.rentease.leasing.entity.Lease;
import com.rentease.media.ImageType;
import com.rentease.properties.entity.Expense;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.PropertyPhoto;
import com.rentease.properties.entity.Unit;
import com.rentease.util.Fmt;

/**
 * The JSON shapes the React app reads for properties, units, photos and expenses. A Row overload
 * takes a repository "view" and adds its extra columns (counts, cover photo, manager).
 */
public final class PropertyJson {
    private PropertyJson() {}

    public static Map<String, Object> property(Property p) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", p.id());
        data.put("name", p.name());
        data.put("property_type", p.propertyType());
        data.put("type_display", p.typeLabel());
        data.put("address", p.address());
        data.put("city", p.city());
        data.put("description", p.description());
        data.put("amenities", p.amenities());
        data.put("amenity_list", p.amenityList());
        return data;
    }

    /** A property view: the property plus whichever extra columns the query joined in. */
    public static Map<String, Object> property(Row p) {
        Map<String, Object> data = property(Property.from(p));
        for (String extra : List.of("vacant_count", "unit_count", "pending_count")) {
            if (p.has(extra)) data.put(extra, p.num(extra));
        }
        if (p.has("min_rent")) data.put("min_rent", Fmt.money(p.lng("min_rent")));
        if (p.has("cover_photo")) data.put("cover", ImageType.fileUrl(p.str("cover_photo")));
        // The assigned Property Manager, when the query joined it in.
        if (p.has("m_username")) {
            data.put("manager", p.get("manager_id") != null
                ? Users.userBrief(Users.person("id", p.get("manager_id"), "username", p.get("m_username"),
                    "first_name", p.get("m_first_name"), "last_name", p.get("m_last_name"), "email", p.get("m_email"),
                    "phone", p.get("m_phone"), "profile_photo", p.get("m_profile_photo")), true)
                : null);
        }
        return data;
    }

    public static Map<String, Object> unit(Unit u) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", u.id());
        data.put("name", u.name());
        data.put("bedrooms", u.bedrooms());
        data.put("bathrooms", u.bathrooms());
        data.put("floor_area", u.floorArea());
        data.put("monthly_rent", Fmt.money(u.monthlyRent()));
        data.put("status", u.status());
        data.put("is_vacant", u.isVacant());
        data.put("listing_type", u.listingType());
        data.put("listing_display", Unit.LISTING_LABEL.get(u.listingType()));
        data.put("payment_interval_months", u.paymentIntervalMonths());
        data.put("payment_terms", Lease.intervalLabel(u.paymentIntervalMonths()));
        if (u.isRentToOwn()) {
            data.put("contract_price", Fmt.money(u.contractPrice()));
            data.put("term_years", u.termYears());
            data.put("interest_rate", u.interestRateBp() == null ? null : Fmt.money(u.interestRateBp()));
            data.put("reservation_fee", Fmt.money(u.reservationFee()));
        }
        return data;
    }

    /** A unit view: the unit plus its pending_count when the query joined it in. */
    public static Map<String, Object> unit(Row u) {
        Map<String, Object> data = unit(Unit.from(u));
        if (u.has("pending_count")) data.put("pending_count", u.num("pending_count"));
        return data;
    }

    public static Map<String, Object> photo(PropertyPhoto photo) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", photo.id());
        data.put("url", ImageType.fileUrl(photo.path()));
        return data;
    }

    /** An expense view (with property_name). */
    public static Map<String, Object> expense(Row row) {
        Expense e = Expense.from(row);
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("id", e.propertyId());
        property.put("name", row.get("property_name"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", e.id());
        data.put("property", property);
        data.put("category", e.category());
        data.put("category_display", e.categoryLabel());
        data.put("amount", Fmt.money(e.amount()));
        data.put("spent_on", e.spentOn());
        data.put("note", e.note());
        data.put("created_at", Fmt.iso(e.createdAt()));
        return data;
    }

    /** The choices of a select box: [{value, label}, ...]. */
    public static List<Map<String, Object>> choices(List<String[]> options) {
        return options.stream().map(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("value", c[0]);
            m.put("label", c[1]);
            return m;
        }).toList();
    }
}
