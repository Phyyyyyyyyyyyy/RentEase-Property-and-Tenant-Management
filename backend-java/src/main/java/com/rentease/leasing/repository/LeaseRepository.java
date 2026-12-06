package com.rentease.leasing.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;

/** All SQL for the leases table. */
@Repository
public class LeaseRepository {
    private final Db db;

    public LeaseRepository(Db db) {
        this.db = db;
    }

    /** The tenancy (application id) a lease belongs to. */
    public Optional<Long> findApplicationId(long leaseId) {
        Row row = db.get("SELECT application_id FROM leases WHERE id = ?", leaseId);
        return row == null ? Optional.empty() : Optional.of(row.num("application_id"));
    }

    public long insert(long applicationId, String startDate, String endDate, long monthlyRent, String now, String leaseType,
            Long contractPrice, Integer termYears, Long interestRateBp, long reservationFee, int paymentIntervalMonths) {
        return db.insert("""
            INSERT INTO leases (application_id, start_date, end_date, monthly_rent, deposit, status, created_at, updated_at,
              lease_type, contract_price, term_years, interest_rate_bp, reservation_fee, payment_interval_months)
            VALUES (?, ?, ?, ?, 0, 'active', ?, ?, ?, ?, ?, ?, ?, ?)""",
            applicationId, startDate, endDate, monthlyRent, now, now, leaseType, contractPrice, termYears, interestRateBp,
            reservationFee, paymentIntervalMonths);
    }

    /**
     * Approved applications from before leases existed, which have no lease yet: the unit's columns
     * (u.*) plus application_id, approved_at and preferred_move_in.
     */
    public List<Row> findApprovedWithoutLease() {
        return db.all("""
            SELECT u.*, a.id AS application_id, a.approved_at, a.preferred_move_in
            FROM applications a JOIN units u ON u.id = a.unit_id LEFT JOIN leases l ON l.application_id = a.id
            WHERE a.status = 'approved' AND a.approved_at IS NOT NULL AND l.id IS NULL""");
    }

    /** Units with at least one approved lease whose end date has passed. */
    public List<Long> findUnitsWithOverdueLeases(String today) {
        return db.all("""
            SELECT DISTINCT a.unit_id FROM leases l JOIN applications a ON a.id = l.application_id
            WHERE a.status = 'approved' AND a.approved_at IS NOT NULL
              AND l.status = 'active' AND l.end_date < ?
            ORDER BY a.unit_id""", today).stream().map(r -> r.lng("unit_id")).toList();
    }

    /** Mark overdue leases for this unit expired and return their application IDs. */
    public List<Long> expireOverdueForUnit(long unitId, String today, String now) {
        return db.all("""
            UPDATE leases SET status = 'expired', updated_at = ?
            WHERE application_id IN (SELECT id FROM applications WHERE unit_id = ?
                AND status = 'approved' AND approved_at IS NOT NULL)
              AND status = 'active' AND end_date < ?
            RETURNING application_id""", now, unitId, today).stream().map(r -> r.lng("application_id")).toList();
    }

    public void setDeposit(long id, long deposit, String now) {
        db.run("UPDATE leases SET deposit = ?, updated_at = ? WHERE id = ?", deposit, now, id);
    }

    public void renew(long id, String endDate, long monthlyRent, String status, String now) {
        db.run("UPDATE leases SET end_date = ?, monthly_rent = ?, status = ?, updated_at = ? WHERE id = ?",
            endDate, monthlyRent, status, now, id);
    }

    /** Ends an active lease on `endDate`. False if it is no longer active. */
    public boolean terminate(long id, String endDate, String now) {
        return db.run("""
            UPDATE leases SET status = 'terminated', end_date = ?, terminated_at = ?, updated_at = ?
            WHERE id = ? AND status = 'active'""", endDate, now, now, id) != 0;
    }
}
