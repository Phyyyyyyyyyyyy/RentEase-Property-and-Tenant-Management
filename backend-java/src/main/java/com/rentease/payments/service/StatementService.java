package com.rentease.payments.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.leasing.entity.Lease;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.leasing.repository.TenancyRepository.Filter;
import com.rentease.leasing.service.LeaseService;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.entity.Payment;
import com.rentease.payments.repository.PaymentRepository;
import com.rentease.properties.entity.Property;
import com.rentease.properties.repository.PropertyRepository;
import com.rentease.util.Fmt;

/**
 * Statement of account for one tenancy, like a landlord's spreadsheet: the contract terms at the
 * top, then every confirmed payment (date, description, amount, mode), then the totals. For
 * rent-to-own, the remaining balance is the contract price minus everything paid (reservation
 * included). Only the tenant, the property's owner, and its manager can see it.
 */
@Service
public class StatementService {
    private final BillingService billing;
    private final PaymentRepository payments;
    private final PropertyRepository properties;

    public StatementService(BillingService billing, PaymentRepository payments, PropertyRepository properties) {
        this.billing = billing;
        this.payments = payments;
        this.properties = properties;
    }

    /** A number the way JavaScript prints it: 100 rather than 100.0. */
    private static Object jsNumber(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e15 ? (Object) (long) value : value;
    }

    /** The tenant, or the owner or manager of the property; anyone else gets a 404. */
    public Tenancy visibleTenancy(long id, User user) {
        List<Tenancy> found = billing.tenanciesFor(Filter.id(id));
        if (found.isEmpty()) throw ApiException.notFound();
        Tenancy tenancy = found.get(0);
        Property property = properties.findById(tenancy.property().id()).orElseThrow();
        Long me = user.id();
        if (me != tenancy.tenantId() && me != property.ownerId() && !Objects.equals(me, property.managerId())) {
            throw ApiException.notFound();
        }
        return tenancy;
    }

    public Map<String, Object> buildStatement(Tenancy tenancy) {
        Property property = properties.findById(tenancy.property().id()).orElseThrow();
        Ledger ledger = billing.ledgerFor(tenancy);
        List<Row> paid = payments.findConfirmedByTenancy(tenancy.id());
        Lease lease = tenancy.lease();
        boolean rentToOwn = lease != null && lease.rentToOwn();
        long totalPaid = paid.stream().mapToLong(p -> p.num("amount")).sum();
        long reservationPaid = paid.stream().filter(p -> "reservation".equals(p.str("kind"))).mapToLong(p -> p.num("amount")).sum();
        Long contractPrice = rentToOwn ? (lease.contractPrice() == null ? 0L : lease.contractPrice()) : null;

        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < paid.size(); i++) {
            Row p = paid.get(i);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("no", i + 1);
            row.put("id", p.get("id"));
            row.put("date", p.get("paid_on"));
            row.put("description", Payment.KIND_LABEL.get(Payment.kind(p)));
            row.put("amount", Fmt.money(p.lng("amount")));
            row.put("mode", Payment.METHOD_LABEL.get(p.str("method")));
            row.put("reference_number", p.get("reference_number"));
            row.put("note", p.get("note"));
            rows.add(row);
        }

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("payments", paid.size());
        totals.put("total_paid", Fmt.money(totalPaid));
        totals.put("reservation_paid", Fmt.money(reservationPaid));
        totals.put("rent_paid", Fmt.money(totalPaid - reservationPaid));
        // Rent-to-own: what's left of the contract price.
        totals.put("contract_price", rentToOwn ? Fmt.money(contractPrice) : null);
        totals.put("remaining_balance", rentToOwn ? Fmt.money(Math.max(contractPrice - totalPaid, 0)) : null);
        totals.put("percent_paid", rentToOwn && contractPrice != 0
            ? jsNumber(Math.min(100, Math.round(((double) totalPaid / contractPrice) * 1000) / 10.0)) : null);
        // Bills due so far that aren't paid yet (all tenancies).
        totals.put("balance_due", Fmt.money(ledger.balance()));
        totals.put("overdue", Fmt.money(ledger.overdue()));
        totals.put("credit", Fmt.money(ledger.credit()));

        Map<String, Object> to = new LinkedHashMap<>();
        to.put("full_name", Users.displayName(tenancy.tenant()));
        to.put("email", tenancy.tenant().get("email"));
        Map<String, Object> place = new LinkedHashMap<>();
        place.put("name", property.name());
        place.put("address", property.address());
        place.put("city", property.city());

        Map<String, Object> statement = new LinkedHashMap<>();
        statement.put("as_of", Fmt.today());
        statement.put("tenancy_id", tenancy.id());
        statement.put("to", to);
        statement.put("owner", Users.displayName(tenancy.owner()));
        statement.put("property", place);
        statement.put("unit", tenancy.unit().name());
        statement.put("lease", LeaseService.leaseJson(lease));
        statement.put("is_rent_to_own", rentToOwn);
        statement.put("payments", rows);
        statement.put("totals", totals);
        return statement;
    }
}
