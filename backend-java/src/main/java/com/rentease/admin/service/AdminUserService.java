package com.rentease.admin.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.repository.AccountsRepository;
import com.rentease.accounts.service.AccountsService;
import com.rentease.accounts.service.Users;
import com.rentease.admin.repository.AdminUserRepository;
import com.rentease.auth.Passwords;
import com.rentease.db.Db;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.util.Fmt;

/**
 * Admin user and role management: list and search users, create accounts with any role
 * (including Admin, which can't self-register), change roles, reset passwords, and deactivate
 * accounts. Deactivated users are signed out and can't sign in.
 */
@Service
public class AdminUserService {
    private final AdminUserRepository adminUsers;
    private final AccountsRepository accounts;
    private final AccountsService accountsService;

    public AdminUserService(AdminUserRepository adminUsers, AccountsRepository accounts, AccountsService accountsService) {
        this.adminUsers = adminUsers;
        this.accounts = accounts;
        this.accountsService = accountsService;
    }

    /** The users page: matching users, plus a tab per role with its count. */
    public Map<String, Object> list(String query, String role) {
        String q = query.strip().toLowerCase();
        List<User> users = adminUsers.search(q, Users.ROLE_LABEL.containsKey(role) ? role : null);
        Map<String, Long> counts = adminUsers.countByRole();
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        List<Map<String, Object>> tabs = new ArrayList<>();
        tabs.add(tab("", "All", total));
        for (String[] r : Users.ROLES) tabs.add(tab(r[0], r[1], counts.getOrDefault(r[0], 0L)));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("users", users.stream().map(Users::userJson).toList());
        result.put("role_tabs", tabs);
        return result;
    }

    private static Map<String, Object> tab(String value, String label, long count) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("value", value);
        m.put("label", label);
        m.put("count", count);
        return m;
    }

    /** A user by id; 404 if there is none. */
    public User get(long id) {
        User user = accounts.findById(id);
        if (user == null) throw ApiException.notFound();
        return user;
    }

    public User create(Form form) {
        Map<String, String> values = accountsService.validateNewAccount(form, Users.ROLES);
        form.check();
        long id;
        try {
            id = adminUsers.insert(values.get("username"), values.get("email"), Passwords.hash(values.get("password")),
                values.get("first_name"), values.get("last_name"), values.get("role"), values.get("phone"), Fmt.nowIso());
        } catch (RuntimeException error) {
            if (Db.isUniqueViolation(error)) throw ApiException.formErrors(Map.of("username", List.of("This username is already taken.")));
            throw error;
        }
        return get(id);
    }

    /** Applies the edit form to user `id`. `me` is the signed-in admin, who can't lock themselves out. */
    public User update(long id, User me, Form form) {
        User user = get(id);
        boolean self = user.id() == me.id();
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("first_name", form.text("first_name", 150));
        values.put("last_name", form.text("last_name", 150));
        String email = form.email("email");
        values.put("email", email);
        values.put("phone", form.optionalText("phone", 20));
        String role = form.choice("role", Users.ROLES);
        values.put("role", role);
        int active = List.of("true", "on", "1").contains(form.raw("is_active").toLowerCase()) ? 1 : 0;
        values.put("is_active", active);
        if (!email.isEmpty() && form.ok("email") && accounts.emailTaken(email, user.id())) {
            form.error("email", "That email is already used by another account.");
        }
        if (self && !role.isEmpty() && !role.equals("admin")) form.error("role", "You can’t remove your own Admin role.");
        if (self && active == 0) form.error("is_active", "You can’t deactivate your own account.");
        Map<String, String> person = new HashMap<>();
        person.put("username", user.username());
        for (String key : List.of("first_name", "last_name", "email")) person.put(key, (String) values.get(key));
        String password = AccountsService.validateNewPassword(form, person, false);
        form.check();
        // A new password or a deactivated account ends that user's sessions (in the same transaction).
        adminUsers.update(user.id(), values, password.isEmpty() ? null : Passwords.hash(password),
            (!password.isEmpty() && !self) || active == 0);
        return get(user.id());
    }
}
