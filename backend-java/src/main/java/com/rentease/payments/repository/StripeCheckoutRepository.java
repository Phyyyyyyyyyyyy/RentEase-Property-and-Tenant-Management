package com.rentease.payments.repository;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;

/** All SQL for the stripe_checkouts table: card payments started on Stripe (test mode), pending until Stripe says they are paid. */
@Repository
public class StripeCheckoutRepository {
    private final Db db;

    public StripeCheckoutRepository(Db db) {
        this.db = db;
    }

    public void insert(String sessionId, long tenancyId, long tenantId, long amount, String now) {
        db.insert("""
            INSERT INTO stripe_checkouts (session_id, tenancy_id, tenant_id, amount, status, created_at)
            VALUES (?, ?, ?, ?, 'pending', ?)""", sessionId, tenancyId, tenantId, amount, now);
    }

    /** The tenant's checkouts that may still be paid, newest first. */
    public List<Row> findPending(long tenantId, int limit) {
        return db.all("SELECT * FROM stripe_checkouts WHERE tenant_id = ? AND status = 'pending' ORDER BY id DESC LIMIT ?",
            tenantId, limit);
    }

    public long countPending(long tenantId) {
        return db.get("SELECT COUNT(*) AS n FROM stripe_checkouts WHERE tenant_id = ? AND status = 'pending'", tenantId).num("n");
    }

    /** Moves a pending checkout to `status`. False if that already happened. */
    public boolean close(long id, String status) {
        return db.run("UPDATE stripe_checkouts SET status = ? WHERE id = ? AND status = 'pending'", status, id) != 0;
    }

    public void linkPayment(long id, long paymentId) {
        db.run("UPDATE stripe_checkouts SET payment_id = ? WHERE id = ?", paymentId, id);
    }
}
