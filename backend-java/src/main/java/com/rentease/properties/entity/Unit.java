package com.rentease.properties.entity;

import java.util.List;
import java.util.Map;

import com.rentease.accounts.service.Users;
import com.rentease.db.Row;

/**
 * A row of the units table: one rentable room, apartment or house in a property. Tenants can only
 * apply for a vacant unit; approving an application marks it occupied, and ending the lease
 * marks it vacant again.
 *
 * Money is in centavos (₱1,500.00 = 150000). For a rent-to-own unit, monthlyRent is the monthly
 * payment and the contract terms are filled in; for a plain rental they are null.
 *
 * @param status                "vacant" or "occupied"
 * @param listingType           "rent" or "rent_to_own"
 * @param interestRateBp        yearly interest in basis points (5% = 500), for reference only
 * @param paymentIntervalMonths a bill every N months (1 to 12)
 */
public record Unit(long id, long propertyId, String name, int bedrooms, int bathrooms, int floorArea, long monthlyRent,
        String status, String listingType, Long contractPrice, Integer termYears, Long interestRateBp, long reservationFee,
        int paymentIntervalMonths) {

    public static final List<String[]> STATUSES = List.of(new String[] {"vacant", "Vacant"}, new String[] {"occupied", "Occupied"});
    public static final List<String[]> LISTING_TYPES = List.of(new String[] {"rent", "For rent"}, new String[] {"rent_to_own", "Rent-to-own"});
    public static final Map<String, String> LISTING_LABEL = Users.labels(LISTING_TYPES);

    public static Unit from(Row row) {
        if (row == null) return null;
        String listing = row.str("listing_type") == null || row.str("listing_type").isEmpty() ? "rent" : row.str("listing_type");
        Integer interval = row.integer("payment_interval_months");
        return new Unit(row.id(), row.num("property_id"), row.text("name"), (int) row.num("bedrooms"), (int) row.num("bathrooms"),
            (int) row.num("floor_area"), row.num("monthly_rent"), row.text("status"), listing, row.lng("contract_price"),
            row.integer("term_years"), row.lng("interest_rate_bp"), row.num("reservation_fee"),
            interval == null || interval == 0 ? 1 : interval);
    }

    public boolean isVacant() {
        return "vacant".equals(status);
    }

    public boolean isRentToOwn() {
        return "rent_to_own".equals(listingType);
    }
}
