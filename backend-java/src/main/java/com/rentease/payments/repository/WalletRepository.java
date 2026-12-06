package com.rentease.payments.repository;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.payments.entity.WalletTransaction;

/** All SQL for the wallets and wallet_transactions tables (sandbox credits only). */
@Repository
public class WalletRepository {
    private final Db db;

    public WalletRepository(Db db) {
        this.db = db;
    }

    /** Creates the user's wallet (balance 0) if they don't have one yet. */
    public void ensure(long userId, String now) {
        db.run("INSERT INTO wallets (user_id, balance, updated_at) VALUES (?, 0, ?) ON CONFLICT (user_id) DO NOTHING", userId, now);
    }

    public long balance(long userId) {
        return db.get("SELECT balance FROM wallets WHERE user_id = ?", userId).num("balance");
    }

    /** The balance, locked until the transaction ends (call inside db.tx). */
    public long lockBalance(long userId) {
        return db.get("SELECT balance FROM wallets WHERE user_id = ? FOR UPDATE", userId).num("balance");
    }

    public void setBalance(long userId, long balance, String at) {
        db.run("UPDATE wallets SET balance = ?, updated_at = ? WHERE user_id = ?", balance, at, userId);
    }

    public void insertTransaction(long userId, String type, long amount, long balanceAfter, Long paymentId, Long utilityBillId,
            String reference, String note, String at) {
        db.run("""
            INSERT INTO wallet_transactions (user_id, type, amount, balance_after, payment_id, utility_bill_id,
              reference, note, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            userId, type, amount, balanceAfter, paymentId, utilityBillId, reference, note, at);
    }

    /** Links the user's transaction with this reference to the payment it made (for the receipt). */
    public void linkPayment(long userId, String reference, long paymentId) {
        db.run("UPDATE wallet_transactions SET payment_id = ? WHERE user_id = ? AND reference = ?", paymentId, userId, reference);
    }

    /** The user's latest 100 movements, newest first. */
    public List<WalletTransaction> history(long userId) {
        return db.all("SELECT * FROM wallet_transactions WHERE user_id = ? ORDER BY created_at DESC, id DESC LIMIT 100", userId)
            .stream().map(WalletTransaction::from).toList();
    }
}
