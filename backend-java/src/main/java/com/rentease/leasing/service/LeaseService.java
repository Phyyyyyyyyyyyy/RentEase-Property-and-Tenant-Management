package com.rentease.leasing.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.leasing.entity.Lease;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.leasing.repository.ApplicationRepository;
import com.rentease.leasing.repository.LeaseRepository;
import com.rentease.leasing.repository.TenancyRepository;
import com.rentease.leasing.repository.TenancyRepository.Filter;
import com.rentease.payments.service.NotificationService;
import com.rentease.properties.entity.Unit;
import com.rentease.properties.repository.UnitRepository;
import com.rentease.util.Fmt;

/**
 * Leases: created when an application is approved, then renewed or terminated by the owner or
 * the property's manager. Rent is billed from the lease's start date to its end date at its
 * monthly rent (see BillingService).
 *
 * A rent-to-own lease also keeps the contract: price, term, interest rate (for reference), and
 * reservation fee. It runs for the whole term, and its remaining balance is the contract price
 * minus everything paid.
 */
@Service
public class LeaseService {
    private static final String ONLY_ACTIVE = "Only an active lease can be terminated.";

    private final Db db;
    private final LeaseRepository leases;
    private final TenancyRepository tenancies;
    private final ApplicationRepository applications;
    private final UnitRepository units;
    private final NotificationService notifications;

    public LeaseService(Db db, LeaseRepository leases, TenancyRepository tenancies, ApplicationRepository applications,
            UnitRepository units, NotificationService notifications) {
        this.db = db;
        this.leases = leases;
        this.tenancies = tenancies;
        this.applications = applications;
        this.units = units;
        this.notifications = notifications;
    }

    /**
     * Creates the lease for a just-approved application from the unit's current terms
     * (rent: 12 months; rent-to-own: the contract term).
     */
    public long createLease(long applicationId, String approvedAt, String preferredMoveIn, Unit unit) {
        String start = Tenancy.tenancyStart(approvedAt, preferredMoveIn);
        boolean rentToOwn = unit.isRentToOwn();
        Integer termYears = unit.termYears();
        int months = rentToOwn && termYears != null && termYears != 0 ? termYears * 12 : Lease.LEASE_MONTHS;
        return leases.insert(applicationId, start, Fmt.addDays(Fmt.addMonths(start, months), -1), unit.monthlyRent(), Fmt.nowIso(),
            rentToOwn ? "rent_to_own" : "rent", rentToOwn ? unit.contractPrice() : null, rentToOwn ? termYears : null,
            rentToOwn ? unit.interestRateBp() : null, rentToOwn ? unit.reservationFee() : 0, unit.paymentIntervalMonths());
    }

    /** Give a lease to approved applications from before leases existed. Safe to run on every start. */
    public int backfillLeases() {
        List<Row> missing = leases.findApprovedWithoutLease();
        for (Row row : missing) {
            createLease(row.num("application_id"), row.str("approved_at"), row.str("preferred_move_in"), Unit.from(row));
        }
        return missing.size();
    }

    /** Record overdue leases and free the units still assigned to them. */
    @Scheduled(cron = "${rentease.lease-expiry-cron:0 * * * * *}", zone = "Asia/Manila")
    public void expireOverdue() {
        String today = Fmt.today();
        for (long unitId : leases.findUnitsWithOverdueLeases(today)) {
            db.tx(() -> {
                units.lock(unitId);
                Long latest = applications.latestApprovedByUnit(List.of(unitId)).get(unitId);
                List<Long> expired = leases.expireOverdueForUnit(unitId, today, Fmt.nowIso());
                if (latest != null && expired.contains(latest)) units.markVacant(unitId);
            });
        }
    }

    // ------------------------------------------------------------- tenant

    /** Whether the tenant already has an active rental, including older lease-less tenancies. */
    public boolean hasActiveTenancy(long tenantId, String day) {
        List<Tenancy> rentals = tenancies.find(Filter.tenant(tenantId));
        Map<Long, Long> latest = applications.latestApprovedByUnit(rentals.stream().map(Tenancy::unitId).toList());
        return rentals.stream().anyMatch(rental -> rental.isActive(latest.get(rental.unitId()), day));
    }

    /** The tenant's tenancies that have a lease, newest approval first. */
    public List<Tenancy> tenantLeases(long tenantId) {
        return tenancies.find(Filter.tenant(tenantId)).stream().filter(t -> t.lease() != null).toList();
    }

    // ------------------------------------------------------- owner/manager

    /** Leases are found through their tenancy, filtered by who's asking (404 for anyone else's). */
    private Tenancy runnerTenancyByLease(long leaseId, User user) {
        Long applicationId = leases.findApplicationId(leaseId).orElse(null);
        List<Tenancy> found = applicationId == null ? List.of()
            : tenancies.find(Filter.runner(user.id()).andId(applicationId));
        if (found.isEmpty()) throw ApiException.notFound();
        return found.get(0);
    }

    /** Sets the security deposit (money held, not rent; it doesn't count toward the balance). Returns the message. */
    public String setDeposit(long leaseId, User user, Form form) {
        Tenancy tenancy = runnerTenancyByLease(leaseId, user);
        Long deposit = form.money("deposit", true, 0);
        form.check();
        leases.setDeposit(tenancy.lease().id(), deposit, Fmt.nowIso());
        return "Deposit for " + tenancy.unit().name() + " set to " + Fmt.peso(deposit) + ".";
    }

    /** Extends a lease to a later end date, optionally at a new rent for months not billed yet. Returns the message. */
    public String renew(long leaseId, User user, Form form) {
        Tenancy existing = runnerTenancyByLease(leaseId, user);
        long unitId = existing.unitId();
        return db.tx(() -> {
            applications.lockTenant(existing.tenantId());
            units.lock(unitId);
            Tenancy tenancy = runnerTenancyByLease(leaseId, user);
            Lease lease = tenancy.lease();
            String today = Fmt.today();
            String state = lease.stateOn(today);
            if (state.equals("terminated")) {
                throw ApiException.fail("A terminated lease can’t be renewed. The tenant needs to apply again.");
            }
            Long latest = applications.latestApprovedByUnit(List.of(unitId)).get(unitId);
            if (!Long.valueOf(tenancy.id()).equals(latest)) {
                throw ApiException.fail("This lease can’t be renewed because a newer tenancy exists for the unit.");
            }
            String endDate = form.date("end_date");
            // A new rent applies to months not billed yet.
            Long rent = form.money("monthly_rent", false, null);
            if (endDate != null && form.ok("end_date") && endDate.compareTo(lease.endDate()) <= 0) {
                form.error("end_date", "The new end date must be after the current one (" + lease.endDate() + ").");
            }
            if (rent != null && form.ok("monthly_rent") && rent <= 0) form.error("monthly_rent", "Monthly rent must be greater than zero.");
            form.check();
            String updatedState = endDate.compareTo(today) >= 0 ? "active" : "expired";
            if (state.equals("expired") && updatedState.equals("active") && hasActiveTenancy(tenancy.tenantId(), today)) {
                throw ApiException.fail("This tenant already has an active rental.");
            }
            leases.renew(lease.id(), endDate, rent != null ? rent : lease.monthlyRent(), updatedState, Fmt.nowIso());
            if (state.equals("expired") && updatedState.equals("active")) {
                units.markOccupiedIfVacant(unitId);
            } else if (state.equals("expired") && lease.status().equals("active")) {
                units.markVacant(unitId);
            }
            notifications.notify(tenancy.tenantId(), "lease", "Your lease for " + tenancy.property().name() + " "
                + tenancy.unit().name() + " was renewed until " + endDate + ".", "/payments");
            return "Lease for " + tenancy.unit().name() + " renewed until " + endDate + ".";
        });
    }

    /** Ends an active lease today; billing stops after this month and the unit is vacant again. Returns the message. */
    public String terminate(long leaseId, User user) {
        long unitId = runnerTenancyByLease(leaseId, user).unitId();
        return db.tx(() -> {
            units.lock(unitId);
            Tenancy tenancy = runnerTenancyByLease(leaseId, user);
            Lease lease = tenancy.lease();
            String day = Fmt.today();
            if (!lease.stateOn(day).equals("active")) throw ApiException.fail(ONLY_ACTIVE);
            // Billing stops after this month. A lease ended before it started bills nothing.
            String end = lease.startDate().compareTo(day) > 0 ? Fmt.addDays(lease.startDate(), -1) : day;
            if (!leases.terminate(lease.id(), end.compareTo(lease.endDate()) < 0 ? end : lease.endDate(), Fmt.nowIso())) {
                throw ApiException.fail(ONLY_ACTIVE);
            }
            Long latest = applications.latestApprovedByUnit(List.of(unitId)).get(unitId);
            if (Long.valueOf(tenancy.id()).equals(latest)) units.markVacant(unitId);
            notifications.notify(tenancy.tenantId(), "lease", "Your lease for " + tenancy.property().name() + " "
                + tenancy.unit().name() + " was terminated.", "/payments");
            return "Lease for " + Users.displayName(tenancy.tenant()) + " (" + tenancy.unit().name()
                + ") terminated. The unit is now vacant.";
        });
    }

    // --------------------------------------------------------------- JSON

    public static Map<String, Object> leaseJson(Lease lease) {
        return leaseJson(lease, Fmt.today());
    }

    /** The lease as the React app reads it, with its state on `day`. Null for no lease. */
    public static Map<String, Object> leaseJson(Lease lease, String day) {
        if (lease == null) return null;
        String state = lease.stateOn(day);
        boolean rentToOwn = lease.rentToOwn();
        String type = rentToOwn ? "rent_to_own" : "rent";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", lease.id());
        data.put("type", type);
        data.put("type_display", Lease.TYPE_LABEL.get(type));
        data.put("start_date", lease.startDate());
        data.put("end_date", lease.endDate());
        data.put("monthly_rent", Fmt.money(lease.monthlyRent()));
        data.put("payment_interval_months", lease.interval());
        data.put("payment_terms", Lease.intervalLabel(lease.paymentIntervalMonths()));
        // What each bill is: the monthly rate times the months it covers.
        data.put("amount_per_payment", Fmt.money(lease.monthlyRent() * lease.interval()));
        data.put("deposit", Fmt.money(lease.deposit()));
        if (rentToOwn) {
            data.put("contract_price", Fmt.money(lease.contractPrice()));
            data.put("term_years", lease.termYears());
            data.put("interest_rate", lease.interestRateBp() == null ? null : Fmt.money(lease.interestRateBp()));
            data.put("reservation_fee", Fmt.money(lease.reservationFee()));
        }
        data.put("status", state);
        data.put("status_display", Lease.STATE_LABEL.get(state));
        data.put("is_active", state.equals("active"));
        data.put("can_renew", !state.equals("terminated"));
        data.put("can_terminate", state.equals("active"));
        return data;
    }
}
