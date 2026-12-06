package com.rentease.payments.controller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.rentease.accounts.service.Users;
import com.rentease.db.Row;
import com.rentease.leasing.entity.Tenancy;
import com.rentease.leasing.repository.TenancyRepository;
import com.rentease.leasing.service.LeaseService;
import com.rentease.media.ImageType;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.entity.Ledger.Line;
import com.rentease.payments.entity.Notification;
import com.rentease.payments.entity.Payment;
import com.rentease.payments.entity.UtilityBill;
import com.rentease.payments.entity.WalletTransaction;
import com.rentease.util.Fmt;

/** The JSON shapes the React app reads for ledgers, payments, utility bills, wallet history and notifications. */
public final class PaymentJson {
    private PaymentJson() {}

    public static Map<String, Object> line(Line line) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("period", line.charge().get("period"));
        data.put("due_date", line.charge().get("due_date"));
        data.put("amount", Fmt.money(line.amount()));
        data.put("paid", Fmt.money(line.paid()));
        data.put("remaining", Fmt.money(line.remaining()));
        data.put("through_total", Fmt.money(line.throughTotal()));
        data.put("state", line.state());
        data.put("label", line.label());
        return data;
    }

    public static Map<String, Object> tenancy(Tenancy t) {
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("id", t.property().id());
        property.put("name", t.property().name());
        Map<String, Object> unit = new LinkedHashMap<>();
        unit.put("id", t.unit().id());
        unit.put("name", t.unit().name());
        unit.put("monthly_rent", Fmt.money(t.unit().monthlyRent()));
        unit.put("property", property);
        Map<String, Object> owner = Users.userBrief(t.owner());
        owner.put("phone", t.owner().get("phone"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", t.id());
        data.put("tenancy_start", Fmt.iso(t.start()));
        data.put("tenant", Users.userBrief(t.tenant(), true));
        data.put("unit", unit);
        data.put("owner", owner);
        data.put("lease", LeaseService.leaseJson(t.lease()));
        return data;
    }

    public static Map<String, Object> ledger(Ledger l) {
        List<Line> newestFirst = new ArrayList<>(l.lines());
        Collections.reverse(newestFirst);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tenancy", tenancy(l.tenancy()));
        data.put("active", l.active());
        data.put("balance", Fmt.money(l.balance()));
        data.put("credit", Fmt.money(l.credit()));
        data.put("overdue", Fmt.money(l.overdue()));
        data.put("total_charged", Fmt.money(l.totalCharged()));
        data.put("total_paid", Fmt.money(l.totalPaid()));
        data.put("pending_total", Fmt.money(l.pendingTotal()));
        data.put("pending_count", l.pendingCount());
        data.put("months_covered", l.monthsCovered());
        data.put("suggested_amount", Fmt.money(l.suggestedAmount()));
        data.put("current", l.current() != null ? line(l.current()) : null);
        data.put("lines", newestFirst.stream().map(PaymentJson::line).toList()); // newest month first
        return data;
    }

    /** A payment view (PaymentRepository.PAYMENT_SELECT). `viewerId` is the signed-in user, for "recorded_by_me". */
    public static Map<String, Object> payment(Row p, long viewerId) {
        String kind = Payment.kind(p);
        Long recordedBy = p.lng("recorded_by_id");
        Map<String, Object> unit = new LinkedHashMap<>();
        unit.put("id", p.get("unit_id"));
        unit.put("name", p.get("unit_name"));
        unit.put("property", Map.of("name", p.get("property_name")));
        Map<String, Object> tenancy = new LinkedHashMap<>();
        tenancy.put("id", p.get("tenancy_id"));
        tenancy.put("tenant", Users.userBrief(TenancyRepository.person(p, "t", p.get("tenant_id"))));
        tenancy.put("unit", unit);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", p.get("id"));
        data.put("amount", Fmt.money(p.lng("amount")));
        data.put("method", p.get("method"));
        data.put("method_display", Payment.METHOD_LABEL.get(p.str("method")));
        data.put("kind", kind);
        data.put("kind_display", Payment.KIND_LABEL.get(kind));
        data.put("reference_number", p.get("reference_number"));
        data.put("proof", ImageType.fileUrl(p.str("proof")));
        data.put("paid_on", p.get("paid_on"));
        data.put("note", p.get("note"));
        data.put("status", p.get("status"));
        data.put("status_display", Payment.STATUS_LABEL.get(p.str("status")));
        data.put("owner_note", p.get("owner_note"));
        data.put("voided", "rejected".equals(p.str("status")) && p.text("owner_note").startsWith(Payment.VOIDED_PREFIX));
        data.put("created_at", Fmt.iso(p.str("created_at")));
        data.put("recorded_by_owner", recordedBy != null && recordedBy != p.num("tenant_id"));
        data.put("recorded_by_me", recordedBy != null && recordedBy == viewerId);
        data.put("tenancy", tenancy);
        return data;
    }

    /** A utility bill view (with unit_name and property_name). */
    public static Map<String, Object> utility(Row bill) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", bill.get("id"));
        data.put("tenancy_id", bill.get("tenancy_id"));
        data.put("category", UtilityBill.label(bill.str("category")));
        data.put("description", bill.get("description"));
        data.put("amount", Fmt.money(bill.num("amount")));
        data.put("due_date", bill.get("due_date"));
        data.put("status", bill.get("status"));
        data.put("payment_id", bill.get("payment_id"));
        data.put("where", bill.str("property_name") + " · " + bill.str("unit_name"));
        return data;
    }

    public static Map<String, Object> transaction(WalletTransaction t) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", t.id());
        data.put("type", t.type());
        data.put("amount", Fmt.money(t.amount()));
        data.put("balance_after", Fmt.money(t.balanceAfter()));
        data.put("reference", t.reference());
        data.put("note", t.note());
        data.put("created_at", Fmt.iso(t.createdAt()));
        data.put("payment_id", t.paymentId());
        return data;
    }

    public static Map<String, Object> notification(Notification n) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", n.id());
        data.put("type", n.type());
        data.put("message", n.message());
        data.put("link", n.link());
        data.put("is_read", n.read());
        data.put("created_at", Fmt.iso(n.createdAt()));
        return data;
    }
}
