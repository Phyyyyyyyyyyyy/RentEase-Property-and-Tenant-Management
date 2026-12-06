package com.rentease.properties.service;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.repository.AccountsRepository;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.media.MediaStorage;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.PropertyPhoto;
import com.rentease.properties.repository.PropertyPhotoRepository;
import com.rentease.properties.repository.PropertyRepository;
import com.rentease.util.Fmt;

/**
 * Properties: the rules for adding, editing, deleting and assigning a manager.
 *
 * Owners run their own properties. A Property Manager runs the properties an owner assigned to
 * them: they can view them, but only the owner can change properties, units, photos or managers.
 * Anyone else asking for a property gets a 404, as if it didn't exist.
 */
@Service
public class PropertyService {
    static final String DUPLICATE_PROPERTY_MESSAGE = "You already have a property with this name at this address.";
    static final String INVALID_CHOICE = "Select a valid choice. That choice is not one of the available choices.";

    private final Db db;
    private final PropertyRepository properties;
    private final PropertyPhotoRepository photos;
    private final MediaStorage media;
    private final AccountsRepository accounts;

    public PropertyService(Db db, PropertyRepository properties, PropertyPhotoRepository photos, MediaStorage media,
            AccountsRepository accounts) {
        this.accounts = accounts;
        this.db = db;
        this.properties = properties;
        this.photos = photos;
        this.media = media;
    }

    /** Only the owner may change a property, its units, its photos, or its manager. */
    static void requireOwner(User user) {
        if (!"owner".equals(user.role())) throw ApiException.message(403, "Only the property owner can change this.");
    }

    /** A property the signed-in owner owns (for changes); 403 for a manager, 404 for anyone else's. */
    public Property ownProperty(long id, User user) {
        requireOwner(user);
        return properties.findOwned(id, user.id()).orElseThrow(ApiException::notFound);
    }

    /** View: a property the user owns or manages (for viewing), with its manager. */
    public Row runProperty(long id, User user) {
        return properties.findRunView(id, user.id()).orElseThrow(ApiException::notFound);
    }

    /** Views of every property the user owns or manages, with their counts. */
    public List<Row> listRun(User user) {
        return properties.findRunViews(user.id());
    }

    /** Checks the property form; returns name, property_type, address, city, description, amenities. */
    private Map<String, String> cleanProperty(Form form, long ownerId, long exceptId) {
        String name = form.text("name", 150);
        String type = form.choice("property_type", Property.TYPES);
        String address = form.text("address", 255);
        String city = form.text("city", 100);
        String description = form.optionalText("description", null);
        String amenities = form.optionalText("amenities", 255);
        if (!name.isEmpty() && !address.isEmpty() && !city.isEmpty() && form.ok("name") && form.ok("address") && form.ok("city")
                && properties.duplicateExists(ownerId, name, address, city, exceptId)) {
            form.formError(DUPLICATE_PROPERTY_MESSAGE);
        }
        form.check();
        Map<String, String> values = new java.util.HashMap<>();
        values.put("name", name);
        values.put("property_type", type);
        values.put("address", address);
        values.put("city", city);
        values.put("description", description);
        values.put("amenities", amenities);
        return values;
    }

    private static ApiException duplicateProperty() {
        return ApiException.formErrors(Map.of("non_field_errors", List.of(DUPLICATE_PROPERTY_MESSAGE)));
    }

    public Property create(User user, Form form) {
        requireOwner(user);
        Map<String, String> v = cleanProperty(form, user.id(), 0);
        try {
            long id = properties.insert(user.id(), v.get("name"), v.get("property_type"), v.get("address"), v.get("city"),
                v.get("description"), v.get("amenities"), Fmt.nowIso());
            return properties.findById(id).orElseThrow();
        } catch (RuntimeException error) {
            if (Db.isUniqueViolation(error)) throw duplicateProperty();
            throw error;
        }
    }

    public Property update(long id, User user, Form form) {
        Property prop = ownProperty(id, user);
        Map<String, String> v = cleanProperty(form, user.id(), prop.id());
        try {
            properties.update(prop.id(), v.get("name"), v.get("property_type"), v.get("address"), v.get("city"),
                v.get("description"), v.get("amenities"));
        } catch (RuntimeException error) {
            if (Db.isUniqueViolation(error)) throw duplicateProperty();
            throw error;
        }
        return properties.findById(prop.id()).orElseThrow();
    }

    /**
     * Deletes a property, its units, photos and expenses. Like Django's on_delete=PROTECT: a
     * property with tenancy records (leases, payments) can't be deleted, since that would erase
     * them. Pending or rejected applications are removed with it. Returns the deleted property.
     */
    public Property delete(long id, User user) {
        Property prop = ownProperty(id, user);
        List<String> photoPaths = db.tx(() -> {
            if (properties.hasTenancyRecords(prop.id())) throw ApiException.fail(protectedMessage(prop.name()));
            List<String> paths = photos.findByProperty(prop.id()).stream().map(PropertyPhoto::path).toList();
            properties.delete(prop.id());
            return paths;
        });
        photoPaths.forEach(media::remove);
        return prop;
    }

    static String protectedMessage(String name) {
        return name + " has tenancy, lease, or payment records, so it can't be deleted. "
            + "End the lease instead; the records stay for the statement of account.";
    }

    /** The owner picks a Property Manager for a property (empty for none). Returns the message to show. */
    public String setManager(long id, User user, Form form) {
        Property prop = ownProperty(id, user);
        String choice = form.optionalText("manager", null);
        User manager = null;
        if (!choice.isEmpty()) {
            if (choice.matches("\\d{1,15}")) manager = accounts.findActiveManager(Long.parseLong(choice));
            if (manager == null) form.error("manager", INVALID_CHOICE);
        }
        form.check();
        properties.setManager(prop.id(), manager != null ? manager.id() : null);
        return manager != null
            ? manager.displayName() + " now manages " + prop.name() + "."
            : prop.name() + " no longer has a manager.";
    }

    // ----------------------------------------------------------- tenant browse

    /** The Browse page's properties, and whether the filter in the query was invalid. */
    public record BrowseResult(List<Row> properties, boolean invalidFilter) {}

    /**
     * Every property with at least one unit; fully occupied ones come after the ones with a
     * vacancy. The q/type/max_rent filters only apply when the query has them and they are
     * valid; "available" (1/true/on) hides properties with no vacant unit.
     */
    public BrowseResult browse(Map<String, Object> query, String available) {
        boolean bound = !query.isEmpty();
        Form form = new Form(bound ? query : Map.of());
        String q = form.optionalText("q", null);
        String type = form.choice("type", Property.TYPES, false);
        Integer maxRent = form.integer("max_rent", false, 0, null);
        boolean availableOnly = List.of("1", "true", "on").contains(available);
        boolean invalid = bound && !form.valid();
        boolean filter = bound && !invalid;
        List<Row> found = properties.browse(filter ? q : "", filter ? type : "",
            filter && maxRent != null ? maxRent * 100L : null, availableOnly);
        return new BrowseResult(found, invalid);
    }

    /** Any property, for a tenant viewing it; 404 if it doesn't exist. */
    public Property get(long id) {
        return properties.findById(id).orElseThrow(ApiException::notFound);
    }

    public User ownerOf(Property property) {
        return accounts.findById(property.ownerId());
    }

    /** Active Property Managers an owner can assign. */
    public List<User> managers() {
        return accounts.findActiveManagers();
    }
}
