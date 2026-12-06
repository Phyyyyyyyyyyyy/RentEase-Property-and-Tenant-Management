package com.rentease.payments.entity;

import java.util.List;

import com.rentease.db.Row;

/**
 * A row of the notifications table: an in-app message for one user (application results,
 * payments, lease changes, rent reminders). A dedupe key makes a notification one-time.
 */
public record Notification(long id, long userId, String type, String message, String link, boolean read, String createdAt) {
    public static final List<String> TYPES = List.of("application", "payment", "lease", "reminder");

    public static Notification from(Row row) {
        if (row == null) return null;
        return new Notification(row.id(), row.num("user_id"), row.str("type"), row.str("message"), row.str("link"),
            row.bool("is_read"), row.str("created_at"));
    }
}
