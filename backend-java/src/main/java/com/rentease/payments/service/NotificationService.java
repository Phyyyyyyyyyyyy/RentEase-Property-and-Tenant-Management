package com.rentease.payments.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.leasing.repository.TenancyRepository.Filter;
import com.rentease.payments.entity.Ledger;
import com.rentease.payments.entity.Notification;
import com.rentease.payments.repository.NotificationRepository;
import com.rentease.util.Fmt;

/**
 * In-app notifications: application results, payments, lease changes, and rent reminders.
 *
 *   notifications.notify(userId, "payment", "Your ₱8,000.00 payment was confirmed.", "/payments");
 *
 * A `key` makes a notification one-time: notifying the same user with the same key again does
 * nothing (used for reminders).
 */
@Service
public class NotificationService {
    private static final int REMIND_DAYS_BEFORE_DUE = 5;

    private final NotificationRepository notifications;
    private final BillingService billing;

    public NotificationService(NotificationRepository notifications, BillingService billing) {
        this.notifications = notifications;
        this.billing = billing;
    }

    public void notify(Long userId, String type, String message, String link) {
        notify(Arrays.asList(userId), type, message, link, null);
    }

    public void notify(Long userId, String type, String message, String link, String key) {
        notify(Arrays.asList(userId), type, message, link, key);
    }

    public void notify(Collection<Long> userIds, String type, String message, String link) {
        notify(userIds, type, message, link, null);
    }

    /** Notify several users (null and 0 ids are skipped, duplicates sent once). */
    public void notify(Collection<Long> userIds, String type, String message, String link, String key) {
        Set<Long> ids = new LinkedHashSet<>();
        for (Long id : userIds) if (id != null && id != 0) ids.add(id);
        for (Long userId : ids) notifications.insert(userId, type, message, link == null ? "" : link, key, Fmt.nowIso());
    }

    /** The owner and the manager (if any) of the property a unit belongs to. */
    public List<Long> runnersOfUnit(long unitId) {
        Row row = notifications.runnersOfUnit(unitId);
        List<Long> ids = new ArrayList<>();
        if (row != null) {
            ids.add(row.lng("owner_id"));
            ids.add(row.lng("manager_id"));
        }
        return ids;
    }

    public void remindTenant(long tenantId) {
        remindTenant(tenantId, Fmt.today());
    }

    /**
     * Rent reminders for a tenant: one when this month's rent is due within 5 days and unpaid,
     * and one each month while anything is overdue. Created when the tenant opens the app, so no
     * scheduled job is needed; the key stops repeats.
     */
    public void remindTenant(long tenantId, String day) {
        List<Ledger> ledgers = billing.ledgersFor(billing.tenanciesFor(Filter.tenant(tenantId)), day);
        for (Ledger l : ledgers) {
            if (!l.active() || l.balance() == 0) continue;
            String where = l.tenancy().property().name() + " " + l.tenancy().unit().name();
            if (l.overdue() != 0) {
                notify(tenantId, "reminder", "You have " + Fmt.peso(l.overdue()) + " of overdue rent for " + where
                    + ". Please pay as soon as you can.", "/payments",
                    "overdue-" + l.tenancy().id() + "-" + BillingService.monthStart(day));
            }
            Ledger.Line current = l.current();
            if (current != null && current.remaining() != 0
                    && Fmt.addDays(day, REMIND_DAYS_BEFORE_DUE).compareTo(current.charge().str("due_date")) >= 0) {
                notify(tenantId, "reminder", "Rent of " + Fmt.peso(current.remaining()) + " for " + where + " is due on "
                    + current.charge().str("due_date") + ".", "/payments",
                    "due-" + l.tenancy().id() + "-" + current.charge().str("period"));
            }
        }
    }

    // ------------------------------------------------------ the user's own list

    /** The user's latest notifications. Opening them as a tenant first adds any due rent reminders. */
    public List<Notification> list(User user) {
        if ("tenant".equals(user.role())) remindTenant(user.id());
        return notifications.latest(user.id());
    }

    public long unreadCount(long userId) {
        return notifications.unreadCount(userId);
    }

    public void markAllRead(long userId) {
        notifications.markAllRead(userId);
    }

    /** Marks one of the user's notifications read; 404 if it isn't theirs. */
    public void markRead(long id, long userId) {
        if (!notifications.markRead(id, userId)) throw ApiException.notFound();
    }
}
