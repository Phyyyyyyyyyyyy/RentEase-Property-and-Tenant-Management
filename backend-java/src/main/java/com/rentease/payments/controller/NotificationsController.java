package com.rentease.payments.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.payments.service.NotificationService;

/** Notifications API: the signed-in user's own notifications only. HTTP only; see NotificationService. */
@RestController
@Endpoint
public class NotificationsController {
    private final NotificationService notifications;

    public NotificationsController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/api/notifications/")
    public Map<String, Object> list(@CurrentUser User user) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("notifications", notifications.list(user).stream().map(PaymentJson::notification).toList());
        result.put("unread", notifications.unreadCount(user.id()));
        return result;
    }

    @PostMapping("/api/notifications/read-all/")
    public Map<String, Object> readAll(@CurrentUser User user) {
        notifications.markAllRead(user.id());
        return Map.of("message", "All notifications marked as read.");
    }

    @PostMapping("/api/notifications/{id}/read/")
    public Map<String, Object> read(@PathVariable String id, @CurrentUser User user) {
        notifications.markRead(Ids.parse(id), user.id());
        return Map.of("message", "Marked as read.");
    }
}
