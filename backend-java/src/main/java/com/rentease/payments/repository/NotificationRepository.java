package com.rentease.payments.repository;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.payments.entity.Notification;

/** All SQL for the notifications table. */
@Repository
public class NotificationRepository {
    private final Db db;

    public NotificationRepository(Db db) {
        this.db = db;
    }

    /** Adds a notification; with a dedupe key, a second one with the same key for the same user is skipped. */
    public void insert(long userId, String type, String message, String link, String dedupeKey, String now) {
        db.run("""
            INSERT INTO notifications (user_id, type, message, link, dedupe_key, created_at) VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT DO NOTHING""", userId, type, message, link, dedupeKey, now);
    }

    /** The user's latest 50, newest first. */
    public List<Notification> latest(long userId) {
        return db.all("SELECT * FROM notifications WHERE user_id = ? ORDER BY created_at DESC, id DESC LIMIT 50", userId)
            .stream().map(Notification::from).toList();
    }

    public long unreadCount(long userId) {
        return db.get("SELECT COUNT(*) AS n FROM notifications WHERE user_id = ? AND is_read = 0", userId).num("n");
    }

    public void markAllRead(long userId) {
        db.run("UPDATE notifications SET is_read = 1 WHERE user_id = ? AND is_read = 0", userId);
    }

    /** Marks one of the user's notifications read. False if it isn't theirs. */
    public boolean markRead(long id, long userId) {
        return db.run("UPDATE notifications SET is_read = 1 WHERE id = ? AND user_id = ?", id, userId) != 0;
    }

    /** The owner and the manager (either may be null) of the property a unit belongs to, or null. */
    public Row runnersOfUnit(long unitId) {
        return db.get("SELECT p.owner_id, p.manager_id FROM units u JOIN properties p ON p.id = u.property_id WHERE u.id = ?", unitId);
    }
}
