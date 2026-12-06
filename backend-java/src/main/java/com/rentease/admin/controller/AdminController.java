package com.rentease.admin.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.admin.service.AdminUserService;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.Query;
import com.rentease.http.RequestData;

import jakarta.servlet.http.HttpServletRequest;

/** Admin API: manage user accounts and roles (Users & Access). HTTP only; the rules are in AdminUserService. */
@RestController
@Endpoint(roles = "admin")
public class AdminController {
    private final AdminUserService adminUsers;

    public AdminController(AdminUserService adminUsers) {
        this.adminUsers = adminUsers;
    }

    @GetMapping("/api/admin/users/")
    public Map<String, Object> list(HttpServletRequest req) {
        return adminUsers.list(Query.text(req, "q"), Query.text(req, "role"));
    }

    @PostMapping("/api/admin/users/")
    public ResponseEntity<Map<String, Object>> create(RequestData body) {
        User user = adminUsers.create(body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("user", Users.userJson(user));
        result.put("message", "Account " + user.username() + " created.");
        return ResponseEntity.status(201).body(result);
    }

    @GetMapping("/api/admin/users/{id}/")
    public Map<String, Object> get(@PathVariable String id) {
        return Map.of("user", Users.userJson(adminUsers.get(Ids.parse(id))));
    }

    @PutMapping("/api/admin/users/{id}/")
    public Map<String, Object> update(@PathVariable String id, @CurrentUser User me, RequestData body) {
        User updated = adminUsers.update(Ids.parse(id), me, body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("user", Users.userJson(updated));
        result.put("message", "Account " + updated.username() + " updated.");
        return result;
    }
}
