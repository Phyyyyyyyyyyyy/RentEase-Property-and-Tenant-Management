package com.rentease.payments.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.rentease.db.Row;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.leasing.repository.ApplicationRepository;
import com.rentease.leasing.repository.TenancyRepository;
import com.rentease.leasing.repository.TenancyRepository.Filter;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.entity.Ledger.Line;
import com.rentease.payments.repository.PaymentRepository;
import com.rentease.payments.repository.RentChargeRepository;
import com.rentease.util.Fmt;

/**
 * Rent billing: monthly charges and what a tenant owes (not CRUD: it works the bills out).
 *
 * While a tenancy's unit is occupied, the tenant owes one rent charge per billing period,
 * starting the month they move in (never before approval), due on the last day of that month.
 * Charges are created when a payments page or dashboard is opened, so no scheduled job is
 * needed. Confirmed money pays off the oldest bill first, and anything extra is credit.
 */
@Service
public class BillingService {
    private final TenancyRepository tenancies;
    private final ApplicationRepository applications;
    private final RentChargeRepository charges;
    private final PaymentRepository payments;

    public BillingService(TenancyRepository tenancies, ApplicationRepository applications, RentChargeRepository charges,
            PaymentRepository payments) {
        this.tenancies = tenancies;
        this.applications = applications;
        this.charges = charges;
        this.payments = payments;
    }

    // ------------------------------------------------------------------ dates

    public static String monthStart(String date) {
        return date.substring(0, 8) + "01";
    }

    public static String monthEnd(String date) {
        LocalDate d = LocalDate.parse(monthStart(date));
        return d.withDayOfMonth(d.lengthOfMonth()).toString();
    }

    /** Whole months from one month-start date to another ('2026-01-01' -> '2026-03-01' = 2). */
    public static int monthsBetween(String from, String to) {
        int y1 = Integer.parseInt(from.substring(0, 4)), m1 = Integer.parseInt(from.substring(5, 7));
        int y2 = Integer.parseInt(to.substring(0, 4)), m2 = Integer.parseInt(to.substring(5, 7));
        return (y2 - y1) * 12 + (m2 - m1);
    }

    public static String nextMonth(String date) {
        return Fmt.addMonths(monthStart(date), 1);
    }

    // ------------------------------------------------------------- tenancies

    /** Approved applications (tenancies), newest approval first. */
    public List<Tenancy> tenanciesFor(Filter f) {
        return tenancies.find(f);
    }

    /** For each unit, the id of the most recently approved application. */
    public Map<Long, Long> latestApprovedByUnit(java.util.Collection<Long> unitIds) {
        return applications.latestApprovedByUnit(unitIds);
    }

    /**
     * A tenancy is active while its unit is occupied, no later tenant was approved for that
     * unit, and its lease (if it has one) is neither terminated nor expired.
     */
    public static boolean isActive(Tenancy t, Map<Long, Long> latest, String day) {
        return "occupied".equals(t.unit().status()) && Long.valueOf(t.id()).equals(latest.get(t.unitId()))
            && (t.lease() == null || t.lease().stateOn(day).equals("active"));
    }

    /**
     * The last calendar month a lease is billed for. Billing is by calendar month, so a lease
     * that runs a whole number of months from a mid-month start (Nov 26 - Nov 25) ends with the
     * month before its end month: 12 bills, not 13. A lease ended on any other day (e.g.
     * terminated) is billed for the month it ended in.
     */
    public static String lastBillingMonth(String startDate, String endDate) {
        String next = Fmt.addDays(endDate, 1);
        int months = monthsBetween(monthStart(startDate), monthStart(next));
        return months > 0 && Fmt.addMonths(startDate, months).equals(next)
            ? Fmt.addMonths(monthStart(next), -1) : monthStart(endDate);
    }

    /** Create any missing charges from the tenancy's first month up to this month, or the lease's last billing month. */
    public void syncCharges(Tenancy t, String day) {
        String start = t.start();
        if (start == null || start.compareTo(day) > 0) return;
        if (t.lease() != null && t.lease().endDate().compareTo(start) < 0) return; // ended before it began
        String finalMonth = t.lease() != null ? lastBillingMonth(start, t.lease().endDate()) : null;
        String last = finalMonth != null && finalMonth.compareTo(monthStart(day)) < 0 ? finalMonth : monthStart(day);
        Set<String> existing = charges.periodsOf(t.id());
        String created = Fmt.nowIso();
        int interval = t.interval() > 0 ? t.interval() : 1;
        for (String period = monthStart(start); period.compareTo(last) <= 0; period = Fmt.addMonths(period, interval)) {
            if (existing.contains(period)) continue;
            // The last bill of a lease only covers the months left in it.
            int months = finalMonth != null ? Math.min(interval, monthsBetween(period, finalMonth) + 1) : interval;
            charges.insertIfMissing(t.id(), period, t.rent() * months, monthEnd(period), created, months);
        }
    }

    // --------------------------------------------------------------- ledgers

    public Ledger buildLedger(Tenancy t, boolean active, String day) {
        // An ended lease (expired or terminated) still gets its remaining months up to its end date.
        if (active || (t.lease() != null && !t.lease().stateOn(day).equals("active"))) syncCharges(t, day);
        List<Row> bills = charges.findByTenancy(t.id());
        Map<String, Long> totals = new HashMap<>();
        Map<String, Long> counts = new HashMap<>();
        // Reservation payments go toward a rent-to-own contract price, not the monthly bills.
        for (Row row : payments.rentTotalsByStatus(t.id())) {
            totals.put(row.str("status"), row.num("total"));
            counts.put(row.str("status"), row.num("n"));
        }

        long totalCharged = bills.stream().mapToLong(c -> c.num("amount")).sum();
        long totalPaid = totals.getOrDefault("confirmed", 0L);

        // Apply confirmed payments to the oldest month first.
        List<Line> lines = new ArrayList<>();
        long available = totalPaid;
        long running = 0;
        for (Row charge : bills) {
            long amount = charge.num("amount");
            long paid = Math.min(available, amount);
            available -= paid;
            long remaining = amount - paid;
            running += remaining;
            String state;
            if (remaining == 0) state = "paid";
            else if (charge.str("due_date").compareTo(day) < 0) state = "overdue";
            else if (paid > 0) state = "partial";
            else state = "due";
            lines.add(new Line(charge, paid, remaining, running, state, Ledger.LINE_LABELS.get(state)));
        }

        long rent = t.rent();
        long balance = Math.max(totalCharged - totalPaid, 0);
        long credit = Math.max(totalPaid - totalCharged, 0);
        Line last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
        String thisMonth = monthStart(day);
        // This month's line, if the tenancy has started.
        Line current = last != null && last.charge().str("period").compareTo(thisMonth) <= 0
            && Fmt.addMonths(last.charge().str("period"), last.months()).compareTo(thisMonth) > 0 ? last : null;
        long overdue = lines.stream().filter(l -> l.state().equals("overdue")).mapToLong(Line::remaining).sum();
        return new Ledger(t, active, day, lines, totalCharged, totalPaid, totals.getOrDefault("pending", 0L),
            counts.getOrDefault("pending", 0L), balance, credit, overdue, current,
            // How many future months the credit pays for at the current rent.
            rent != 0 ? Math.floorDiv(credit, rent) : 0,
            // Prefill for a payment form: the balance, or one month's rent if nothing is owed (paying ahead).
            balance != 0 ? balance : rent * (t.interval() > 0 ? t.interval() : 1));
    }

    /** The ledger of one tenancy, working out whether it is still active. */
    public Ledger ledgerFor(Tenancy t) {
        String day = Fmt.today();
        Map<Long, Long> latest = latestApprovedByUnit(List.of(t.unitId()));
        return buildLedger(t, isActive(t, latest, day), day);
    }

    public List<Ledger> ledgersFor(List<Tenancy> tenancies) {
        return ledgersFor(tenancies, Fmt.today());
    }

    /** Ledgers for active tenancies, plus ended ones that still have charges or payments on record. */
    public List<Ledger> ledgersFor(List<Tenancy> tenancies, String day) {
        Map<Long, Long> latest = latestApprovedByUnit(tenancies.stream().map(Tenancy::unitId).toList());
        List<Ledger> ledgers = new ArrayList<>();
        for (Tenancy t : tenancies) {
            boolean active = isActive(t, latest, day);
            if (!active && t.lease() == null && !payments.tenancyHasRecords(t.id())) continue;
            ledgers.add(buildLedger(t, active, day));
        }
        return ledgers;
    }
}
