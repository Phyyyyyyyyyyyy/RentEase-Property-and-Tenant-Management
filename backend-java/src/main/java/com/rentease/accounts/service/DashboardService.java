package com.rentease.accounts.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.db.Row;
import com.rentease.payments.service.BillingService;
import com.rentease.leasing.repository.TenancyRepository.Filter;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.service.NotificationService;
import com.rentease.payments.controller.PaymentJson;
import com.rentease.accounts.service.Users;
import com.rentease.media.ImageType;
import com.rentease.accounts.entity.User;
import com.rentease.accounts.repository.DashboardRepository;
import com.rentease.util.Fmt;

/** Each role's dashboard, and the sidebar's "needs attention" badge counts. Queries live in {@link DashboardRepository}. */
@Service
public class DashboardService {
    private final DashboardRepository dashboards;
    private final BillingService billing;
    private final NotificationService notifications;

    public DashboardService(DashboardRepository dashboards, BillingService billing, NotificationService notifications) {
        this.dashboards = dashboards;
        this.billing = billing;
        this.notifications = notifications;
    }

    /** Sidebar counts. For a tenant this also sends any rent reminder that is due. */
    public Map<String, Object> badges(User user) {
        String role = user.role();
        long pendingApplications = 0;
        long pendingPayments = 0;
        if (role.equals("tenant")) {
            pendingApplications = dashboards.tenantPendingApplications(user.id());
        } else if (role.equals("owner") || role.equals("manager")) {
            pendingApplications = dashboards.runnerPendingApplications(user.id());
            pendingPayments = dashboards.runnerPendingPayments(user.id());
        }
        if (role.equals("tenant")) notifications.remindTenant(user.id());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("pending_applications", pendingApplications);
        result.put("pending_payments", pendingPayments);
        result.put("unread_notifications", dashboards.unreadNotifications(user.id()));
        return result;
    }

    /** The numbers for the user's own dashboard (one per role). */
    public Map<String, Object> dashboard(User user) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("role", user.role());
        result.putAll(switch (user.role()) {
            case "admin" -> adminDashboard();
            case "tenant" -> tenantDashboard(user);
            default -> runnerDashboard(user);
        });
        return result;
    }

    private Map<String, Object> adminDashboard() {
        Map<String, Long> counts = dashboards.usersPerRole();
        List<Row> recent = dashboards.newestUsers(8);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("total_users", dashboards.totalUsers());
        data.put("active_users", dashboards.activeUsers());
        data.put("active_codes", dashboards.activeReferralCodes());
        data.put("role_counts", Users.ROLES.stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("role", r[0]);
            m.put("label", r[1]);
            m.put("count", counts.getOrDefault(r[0], 0L));
            return m;
        }).toList());
        data.put("recent_users", recent.stream().map(u -> {
            Map<String, Object> m = Users.userBrief(u, true);
            m.put("role_display", Users.ROLE_LABEL.get(u.str("role")));
            m.put("is_active", u.bool("is_active"));
            m.put("date_joined", Fmt.iso(u.str("date_joined")));
            return m;
        }).toList());
        return data;
    }

    /** Owner and Property Manager dashboards: the properties they own or manage. */
    private Map<String, Object> runnerDashboard(User user) {
        long id = user.id();
        List<Row> pending = dashboards.runnerPendingApplicationRows(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("payments_to_confirm", dashboards.runnerPendingPayments(id));
        data.put("property_count", dashboards.runnerProperties(id));
        data.put("unit_count", dashboards.runnerUnits(id));
        data.put("vacant_units", dashboards.runnerUnits(id, "vacant"));
        data.put("app_pending", pending.size());
        data.put("recent_pending", pending.stream().limit(5).map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.get("id"));
            m.put("tenant", Users.userBrief(Users.person("id", a.get("tenant_id"), "username", a.get("t_username"),
                "first_name", a.get("t_first_name"), "last_name", a.get("t_last_name"),
                "profile_photo", a.get("t_profile_photo"))));
            m.put("property_name", a.get("property_name"));
            m.put("unit_name", a.get("unit_name"));
            m.put("created_at", Fmt.iso(a.str("created_at")));
            return m;
        }).toList());
        data.put("occupied_units", dashboards.runnerUnits(id, "occupied"));

        // Pending historical submissions, oldest first.
        data.put("pending_payments", dashboards.runnerPendingPaymentRows(id, 5).stream()
            .map(p -> PaymentJson.payment(p, id)).toList());

        // Rent: what tenants owe now, what is past due, and what came in this month.
        List<Ledger> ledgers = billing.ledgersFor(billing.tenanciesFor(Filter.runner(id)));
        data.put("outstanding", Fmt.money(ledgers.stream().mapToLong(Ledger::balance).sum()));
        data.put("overdue_total", Fmt.money(ledgers.stream().mapToLong(Ledger::overdue).sum()));
        data.put("overdue_count", ledgers.stream().filter(l -> l.overdue() > 0).count());
        data.put("overdue_rent", ledgers.stream().filter(l -> l.overdue() > 0)
            .sorted((a, b) -> Long.compare(b.overdue(), a.overdue())).limit(5).map(l -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("tenancy_id", l.tenancy().id());
                m.put("tenant", Users.userBrief(l.tenancy().tenant()));
                m.put("property_name", l.tenancy().property().name());
                m.put("unit_name", l.tenancy().unit().name());
                m.put("overdue", Fmt.money(l.overdue()));
                return m;
            }).toList());
        data.put("received_this_month", Fmt.money(dashboards.runnerReceivedSince(id, BillingService.monthStart(Fmt.today()))));

        data.put("properties", dashboards.runnerPropertySummaries(id).stream().map(r -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.id());
            m.put("name", r.get("name"));
            m.put("units", r.num("units"));
            m.put("occupied", r.num("occupied"));
            m.put("vacant", r.num("vacant"));
            m.put("pending", r.num("pending"));
            return m;
        }).toList());
        return data;
    }

    private Map<String, Object> tenantDashboard(User user) {
        long id = user.id();
        List<Ledger> ledgers = billing.ledgersFor(billing.tenanciesFor(Filter.tenant(id))).stream()
            .filter(l -> l.active() || l.balance() != 0).toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("rent", ledgers.stream().map(l -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("tenancy_id", l.tenancy().id());
            m.put("property_name", l.tenancy().property().name());
            m.put("unit_name", l.tenancy().unit().name());
            m.put("balance", Fmt.money(l.balance()));
            m.put("overdue", Fmt.money(l.overdue()));
            m.put("credit", Fmt.money(l.credit()));
            m.put("pending_total", Fmt.money(l.pendingTotal()));
            m.put("pending_count", l.pendingCount());
            m.put("tenancy_start", Fmt.iso(l.tenancy().start()));
            m.put("lease_end", l.tenancy().lease() != null ? l.tenancy().lease().endDate() : null);
            Map<String, Object> current = null;
            if (l.current() != null) {
                current = new LinkedHashMap<>();
                current.put("period", l.current().charge().get("period"));
                current.put("due_date", l.current().charge().get("due_date"));
            }
            m.put("current", current);
            return m;
        }).toList());
        data.put("vacant_units", dashboards.vacantUnits());
        data.put("app_total", dashboards.tenantApplications(id));
        data.put("app_pending", dashboards.tenantApplications(id, "pending"));
        data.put("app_approved", dashboards.tenantApplications(id, "approved"));
        // Open applications first, then the newest.
        data.put("applications", dashboards.tenantRecentApplications(id, 5).stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.id());
            m.put("status", a.get("status"));
            m.put("property_id", a.get("property_id"));
            m.put("property_name", a.get("property_name"));
            m.put("cover", ImageType.fileUrl(a.str("cover_photo")));
            m.put("unit_name", a.get("unit_name"));
            m.put("monthly_rent", Fmt.money(a.num("monthly_rent")));
            m.put("created_at", Fmt.iso(a.str("created_at")));
            return m;
        }).toList());
        data.put("recent_payments", dashboards.tenantRecentPayments(id, 3).stream()
            .map(p -> PaymentJson.payment(p, id)).toList());
        return data;
    }
}
