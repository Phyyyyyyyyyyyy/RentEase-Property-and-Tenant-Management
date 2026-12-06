package com.rentease.leasing.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.leasing.entity.RentalApplication;
import com.rentease.leasing.repository.ApplicationRepository;
import com.rentease.payments.service.NotificationService;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.Unit;
import com.rentease.properties.repository.PropertyRepository;
import com.rentease.properties.repository.UnitRepository;
import com.rentease.util.Fmt;

/**
 * Rental applications: a tenant applies for a vacant unit; the owner or the property's manager
 * approves or rejects it; the tenant can edit or withdraw it while it is pending.
 *
 * Approving is the important non-CRUD step: in one transaction it marks the unit occupied,
 * approves the application, creates the lease, and rejects every other pending application for
 * that unit, notifying everyone involved.
 */
@Service
public class ApplicationService {
    private static final String INVALID_CHOICE = "Select a valid choice. That choice is not one of the available choices.";
    private static final String ALREADY_PENDING = "You already have a pending application for this unit.";
    private static final String ACTIVE_RENTAL_MESSAGE = "You already have an active rental. You can apply after it ends.";
    private static final String NOT_PENDING = "Only pending applications can be approved or rejected.";

    private final Db db;
    private final ApplicationRepository applications;
    private final PropertyRepository properties;
    private final UnitRepository units;
    private final LeaseService leases;
    private final NotificationService notifications;

    public ApplicationService(Db db, ApplicationRepository applications, PropertyRepository properties, UnitRepository units,
            LeaseService leases, NotificationService notifications) {
        this.db = db;
        this.applications = applications;
        this.properties = properties;
        this.units = units;
        this.leases = leases;
        this.notifications = notifications;
    }

    private static String moveInDate(Form form) {
        String date = form.date("preferred_move_in", false);
        if (date != null && date.compareTo(Fmt.today()) < 0) form.error("preferred_move_in", "Move-in date cannot be in the past.");
        return date;
    }

    // ---------------------------------------------------------------- tenant

    /** Units of the property the tenant already has a pending application for. */
    public List<Long> pendingUnitIds(long tenantId, long propertyId) {
        return applications.pendingUnitIds(tenantId, propertyId);
    }

    /** The reason this tenant cannot apply, or null if their tenancy allows it. */
    public String applicationBlockReason(long tenantId) {
        return leases.hasActiveTenancy(tenantId, Fmt.today()) ? ACTIVE_RENTAL_MESSAGE : null;
    }

    /** A tenant applies for a vacant unit of a property. Returns the new application's id and the message. */
    public Map<String, Object> apply(long propertyId, User user, Form form) {
        Property prop = properties.findById(propertyId).orElseThrow(ApiException::notFound);
        return db.tx(() -> {
            applications.lockTenant(user.id());
            String blockReason = applicationBlockReason(user.id());
            if (blockReason != null) throw ApiException.fail(blockReason);
            String unitId = form.text("unit");
            if (!form.ok("unit")) form.errors().put("unit", new ArrayList<>(List.of("Please choose a vacant unit.")));
            Unit unit = null;
            if (!unitId.isEmpty()) {
                // Only this property's vacant units can be chosen.
                if (unitId.matches("\\d{1,15}")) unit = units.lockVacantInProperty(Long.parseLong(unitId), prop.id()).orElse(null);
                if (unit == null) form.error("unit", INVALID_CHOICE);
            }
            String moveIn = moveInDate(form);
            String message = form.optionalText("message", null);
            if (unit != null && applications.hasPending(user.id(), unit.id())) form.formError(ALREADY_PENDING);
            form.check();
            long applicationId;
            try {
                String now = Fmt.nowIso();
                applicationId = applications.insert(user.id(), unit.id(), message, moveIn, now);
            } catch (RuntimeException error) {
                if (Db.isUniqueViolation(error)) throw ApiException.formErrors(Map.of("non_field_errors", List.of(ALREADY_PENDING)));
                throw error;
            }
            notifications.notify(notifications.runnersOfUnit(unit.id()), "application",
                user.displayName() + " applied for " + unit.name() + " at " + prop.name() + ".", "/owner/applications");
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", applicationId);
            result.put("message", "Application for " + unit.name() + " submitted. The owner will review it soon.");
            return result;
        });
    }

    /** Filtering by tenant means a tenant can only see and edit their own applications (404 otherwise). */
    public Row ownApplication(long id, User user) {
        return applications.findTenantView(id, user.id()).orElseThrow(ApiException::notFound);
    }

    /** The tenant changes the move-in date or message of a pending application. Returns the message. */
    public String update(long id, User user, Form form) {
        Row a = ownApplication(id, user);
        if (!"pending".equals(a.str("status"))) throw ApiException.fail("Only pending applications can be edited.");
        String moveIn = moveInDate(form);
        String message = form.optionalText("message", null);
        form.check();
        if (!applications.updatePending(a.id(), moveIn, message, Fmt.nowIso())) {
            throw ApiException.fail("Only pending applications can be edited.");
        }
        return "Application for " + a.str("unit_name") + " updated.";
    }

    /** The tenant withdraws a pending application. Returns the message. */
    public String withdraw(long id, User user) {
        return db.tx(() -> {
            Row a = ownApplication(id, user);
            if (!applications.withdraw(a.id(), Fmt.nowIso())) {
                throw ApiException.fail("Only pending applications can be withdrawn.");
            }
            notifications.notify(notifications.runnersOfUnit(a.num("unit_id")), "application",
                user.displayName() + " withdrew their application for " + a.str("unit_name") + " at " + a.str("property_name") + ".",
                "/owner/applications?status=withdrawn");
            return "Application for " + a.str("unit_name") + " withdrawn.";
        });
    }

    // ------------------------------------------------------- lists with tabs

    /** Status tabs with counts, and the list filtered to the chosen status. */
    public record ApplicationList(String status, List<Map<String, Object>> tabs, List<Row> rows) {}

    public ApplicationList tenantList(User user, String requested) {
        return applicationList(applications.findTenantViews(user.id()), requested, true);
    }

    /** The owner's or manager's list; it opens on "pending" when no status is asked for. */
    public ApplicationList runnerList(User user, String requested) {
        return applicationList(applications.findRunViews(user.id()), requested == null ? "pending" : requested, false);
    }

    private static ApplicationList applicationList(List<Row> rows, String requested, boolean allFirst) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String[] s : RentalApplication.STATUSES) counts.put(s[0], 0L);
        for (Row row : rows) counts.merge(row.str("status"), 1L, Long::sum);
        List<Map<String, Object>> tabs = new ArrayList<>();
        for (String[] s : RentalApplication.STATUSES) tabs.add(tab(s[0], s[1], counts.get(s[0])));
        Map<String, Object> everything = tab(allFirst ? "" : "all", "All", rows.size());
        if (allFirst) tabs.add(0, everything);
        else tabs.add(everything);
        boolean valid = counts.containsKey(requested);
        return new ApplicationList(valid ? requested : (String) everything.get("value"), tabs,
            valid ? rows.stream().filter(r -> requested.equals(r.str("status"))).toList() : rows);
    }

    private static Map<String, Object> tab(String value, String label, long count) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", value);
        m.put("label", label);
        m.put("count", count);
        return m;
    }

    // ---------------------------------------------------------- the decision

    /** The owner or manager approves or rejects a pending application. Returns the message. */
    public String decide(long id, String decision, User user, Object rejectionReason) {
        if (!decision.equals("approve") && !decision.equals("reject")) throw ApiException.notFound();
        return db.tx(() -> {
            Row a = applications.findRunView(id, user.id()).orElseThrow(ApiException::notFound);
            String tenantName = Users.displayName(ApplicationRepository.tenantOf(a));
            if (!"pending".equals(a.str("status"))) throw ApiException.fail(NOT_PENDING);
            String now = Fmt.nowIso();
            String where = a.str("property_name") + " " + a.str("unit_name");
            long unitId = a.num("unit_id");

            if (decision.equals("reject")) {
                Form form = new Form(rejectionReason == null ? Map.of() : Map.of("reason", rejectionReason));
                String reason = form.text("reason", 255);
                if (rejectionReason != null && !(rejectionReason instanceof String)) {
                    form.error("reason", "Enter a text reason.");
                }
                form.check("Enter a rejection reason of up to 255 characters.");
                if (!applications.reject(a.id(), reason, now)) throw ApiException.fail(NOT_PENDING);
                notifications.notify(a.lng("tenant_id"), "application",
                    "Your application for " + where + " was not approved: " + reason, "/applications");
                return tenantName + "'s application for " + a.str("unit_name") + " rejected.";
            }

            long tenantId = a.num("tenant_id");
            applications.lockTenant(tenantId);
            if (leases.hasActiveTenancy(tenantId, Fmt.today())) {
                throw ApiException.fail("This tenant already has an active rental.");
            }

            // Each update only applies if the row is still in the expected state, so two approvals
            // at the same moment can't both succeed.
            if (!units.markOccupiedIfVacant(unitId)) {
                throw ApiException.fail(a.str("unit_name") + " is already occupied. Mark it vacant first, or reject this application.");
            }
            if (!applications.approve(a.id(), now)) throw ApiException.fail(NOT_PENDING);
            // The approval creates the lease from the unit's current terms (rent: 12 months; rent-to-own: the contract term).
            leases.createLease(a.id(), now, a.str("preferred_move_in"), units.findById(unitId).orElseThrow());
            notifications.notify(a.lng("tenant_id"), "application", "Your application for " + where
                + " was approved! Your lease and rent are on the Rent & Payments page.", "/payments");
            // The unit is taken now, so every other pending application for it is rejected.
            String reason = "the unit has been rented.";
            List<Long> others = applications.rejectOtherPending(unitId, a.id(), reason, now);
            notifications.notify(others, "application", "Your application for " + where
                + " was not approved: " + reason, "/applications");
            int rejected = others.size();
            String note = rejected != 0
                ? " " + rejected + " other pending application" + (rejected != 1 ? "s were" : " was") + " rejected."
                : "";
            return tenantName + " approved for " + a.str("unit_name") + ". The unit is now marked occupied." + note;
        });
    }
}
