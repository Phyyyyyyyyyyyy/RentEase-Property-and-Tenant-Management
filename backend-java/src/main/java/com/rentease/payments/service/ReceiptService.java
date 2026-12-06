package com.rentease.payments.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.leasing.repository.TenancyRepository;
import com.rentease.leasing.repository.TenancyRepository.Filter;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.entity.Payment;
import com.rentease.payments.repository.PaymentRepository;
import com.rentease.util.Fmt;

/**
 * Official receipts: every confirmed payment has one (number RE-000123), with the balance and
 * credit as of now. Only the tenant who paid, and the owner or manager of the property, can see it.
 */
@Service
public class ReceiptService {
    private final PaymentRepository payments;
    private final BillingService billing;

    public ReceiptService(PaymentRepository payments, BillingService billing) {
        this.payments = payments;
        this.billing = billing;
    }

    public Map<String, Object> receipt(long paymentId, User user) {
        Row p = payments.findReceiptView(paymentId).orElse(null);
        // Only the tenant who paid, and the owner or manager of the property, can see a receipt.
        Long me = user.id();
        if (p == null || (!me.equals(p.lng("tenant_id")) && !me.equals(p.lng("owner_id")) && !Objects.equals(me, p.lng("manager_id")))) {
            throw ApiException.notFound();
        }
        List<Tenancy> tenancies = billing.tenanciesFor(Filter.id(p.num("tenancy_id")));
        Ledger ledger = tenancies.isEmpty() ? null : billing.ledgerFor(tenancies.get(0));
        String reviewed = p.str("reviewed_at");
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("name", p.get("property_name"));
        property.put("address", p.get("address"));
        property.put("city", p.get("city"));
        Map<String, Object> receipt = new LinkedHashMap<>();
        receipt.put("number", "RE-" + String.format("%06d", p.id()));
        receipt.put("amount", Fmt.money(p.lng("amount")));
        receipt.put("method", p.get("method"));
        receipt.put("method_display", Payment.METHOD_LABEL.get(p.str("method")));
        receipt.put("kind_display", Payment.KIND_LABEL.get(Payment.kind(p)));
        receipt.put("reference_number", p.get("reference_number"));
        receipt.put("paid_on", p.get("paid_on"));
        receipt.put("confirmed_at", Fmt.iso(reviewed != null && !reviewed.isEmpty() ? reviewed : p.str("created_at")));
        receipt.put("note", p.get("note"));
        receipt.put("tenant", Users.userBrief(TenancyRepository.person(p, "t", p.get("tenant_id")), true));
        receipt.put("received_by", Users.displayName(TenancyRepository.person(p, "o", p.get("owner_id"))));
        receipt.put("property", property);
        receipt.put("unit", p.get("unit_name"));
        receipt.put("balance_now", ledger != null ? Fmt.money(ledger.balance()) : null);
        receipt.put("credit_now", ledger != null ? Fmt.money(ledger.credit()) : null);
        return receipt;
    }
}
