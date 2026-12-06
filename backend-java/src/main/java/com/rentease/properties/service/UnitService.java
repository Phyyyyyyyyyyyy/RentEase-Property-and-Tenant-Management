package com.rentease.properties.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.db.Db;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.Unit;
import com.rentease.properties.repository.PropertyRepository;
import com.rentease.properties.repository.UnitRepository;

/**
 * Units: the rules for adding, editing and deleting the rentable units of a property. Only the
 * property's owner can change them.
 */
@Service
public class UnitService {
    private static final String DUPLICATE_NAME = "This property already has a unit with that name.";

    private final Db db;
    private final UnitRepository units;
    private final PropertyRepository properties;
    private final PropertyService propertyService;

    public UnitService(Db db, UnitRepository units, PropertyRepository properties, PropertyService propertyService) {
        this.db = db;
        this.units = units;
        this.properties = properties;
        this.propertyService = propertyService;
    }

    /** A unit of a property the signed-in user owns; 404 otherwise. */
    public Unit ownUnit(long id, User user) {
        return units.findOwned(id, user.id()).orElseThrow(ApiException::notFound);
    }

    /** A property's units, by name. */
    public List<Unit> unitsOf(long propertyId) {
        return units.findByProperty(propertyId);
    }

    /** Views of a property's units, each with its pending_count of applications. */
    public List<com.rentease.db.Row> unitViews(long propertyId) {
        return units.findViewsWithPendingCounts(propertyId);
    }

    /** The property a unit belongs to. */
    public Property propertyOf(Unit unit) {
        return properties.findById(unit.propertyId()).orElseThrow();
    }

    private static ApiException duplicateUnit() {
        return ApiException.formErrors(Map.of("name", List.of(DUPLICATE_NAME)));
    }

    /**
     * Checks the unit form and returns the units table's columns. `current` is the unit being
     * edited, or null when adding one.
     */
    private Map<String, Object> cleanUnit(Form form, long propertyId, Unit current) {
        long exceptId = current != null ? current.id() : 0;
        Map<String, Object> values = new LinkedHashMap<>();
        String name = form.text("name", 100);
        values.put("name", name);
        values.put("bedrooms", form.integer("bedrooms", true, 0, 32767));
        values.put("bathrooms", form.integer("bathrooms", true, 0, 32767));
        values.put("floor_area", form.integer("floor_area", true, 0, 2147483647));
        Long rent = form.money("monthly_rent");
        values.put("monthly_rent", rent);
        values.put("status", form.choice("status", Unit.STATUSES));
        // Editing without sending a type keeps the unit's current one.
        String currentListing = current != null ? current.listingType() : "rent";
        String listing = form.has("listing_type") ? form.choice("listing_type", Unit.LISTING_TYPES) : currentListing;
        values.put("listing_type", listing);
        values.put("contract_price", null);
        values.put("term_years", null);
        values.put("interest_rate_bp", null);
        values.put("reservation_fee", 0L);
        // Payment terms: pay every N months (1 to 12). Editing without it keeps the current terms.
        values.put("payment_interval_months", form.has("payment_interval_months")
            ? form.integer("payment_interval_months", true, 1, 12)
            : (current != null ? current.paymentIntervalMonths() : 1));
        // Rent-to-own units also need the contract terms. monthly_rent is then the monthly payment.
        if ("rent_to_own".equals(listing)) {
            Long price = form.money("contract_price", true, 1);
            values.put("contract_price", price);
            values.put("term_years", form.integer("term_years", true, 1, 50));
            // Stored in basis points (5% = 500); recorded for reference, not used to compute payments.
            Long rate = form.money("interest_rate", false, 0);
            values.put("interest_rate_bp", rate);
            if (rate != null && form.ok("interest_rate") && rate > 10000) {
                form.error("interest_rate", "Ensure this value is less than or equal to 100.");
            }
            Long fee = form.money("reservation_fee", false, 0);
            values.put("reservation_fee", fee == null ? 0L : fee);
            if (price != null && price != 0 && rent != null && rent != 0 && form.ok("contract_price") && form.ok("monthly_rent")
                    && rent > price) {
                form.error("monthly_rent", "The monthly payment can’t be more than the contract price.");
            }
        }
        if (!name.isEmpty() && form.ok("name") && units.nameTaken(propertyId, name, exceptId)) form.error("name", DUPLICATE_NAME);
        if (rent != null && form.ok("monthly_rent") && rent <= 0) {
            form.error("monthly_rent", "rent_to_own".equals(listing)
                ? "The monthly payment must be greater than zero." : "Monthly rent must be greater than zero.");
        }
        form.check();
        return values;
    }

    /** Adds a unit to a property the user owns. Returns the new unit and its property. */
    public Unit create(long propertyId, User user, Form form) {
        Property prop = propertyService.ownProperty(propertyId, user);
        Map<String, Object> v = cleanUnit(form, prop.id(), null);
        try {
            return units.findById(units.insert(prop.id(), v)).orElseThrow();
        } catch (RuntimeException error) {
            if (Db.isUniqueViolation(error)) throw duplicateUnit();
            throw error;
        }
    }

    public Unit update(long id, User user, Form form) {
        Unit unit = ownUnit(id, user);
        Map<String, Object> v = cleanUnit(form, unit.propertyId(), unit);
        try {
            units.update(unit.id(), v);
        } catch (RuntimeException error) {
            if (Db.isUniqueViolation(error)) throw duplicateUnit();
            throw error;
        }
        return units.findById(unit.id()).orElseThrow();
    }

    /** Deletes a unit, unless it has a tenancy or payment on record. Returns the deleted unit. */
    public Unit delete(long id, User user) {
        Unit unit = ownUnit(id, user);
        db.tx(() -> {
            if (units.hasTenancyRecords(unit.id())) throw ApiException.fail(PropertyService.protectedMessage(unit.name()));
            units.delete(unit.id());
        });
        return unit;
    }
}
