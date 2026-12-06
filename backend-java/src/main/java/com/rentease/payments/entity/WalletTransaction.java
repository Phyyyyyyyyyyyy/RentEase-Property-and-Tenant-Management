package com.rentease.payments.entity;

import com.rentease.db.Row;

/**
 * A row of the wallet_transactions table: one movement of a sandbox wallet (wallets table holds
 * the balance). Types: sandbox_top_up, rent_payment, rent_received, utility_payment,
 * utility_received. The amount is always positive; the type says which way it went.
 */
public record WalletTransaction(long id, long userId, String type, long amount, long balanceAfter, Long paymentId,
        Long utilityBillId, String reference, String note, String createdAt) {

    public static WalletTransaction from(Row row) {
        if (row == null) return null;
        return new WalletTransaction(row.id(), row.num("user_id"), row.str("type"), row.num("amount"), row.num("balance_after"),
            row.lng("payment_id"), row.lng("utility_bill_id"), row.str("reference"), row.str("note"), row.str("created_at"));
    }
}
