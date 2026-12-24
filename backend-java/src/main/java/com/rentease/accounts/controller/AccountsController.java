package com.rentease.accounts.controller;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.auth.Sessions;
import com.rentease.config.AppConfig;
import com.rentease.accounts.service.Users;
import com.rentease.http.ApiException;
import com.rentease.http.ClientInfo;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.RequestData;
import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.AccountsService;
import com.rentease.accounts.service.DashboardService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Accounts API: session, sign in/out, registration, profile, sidebar badges, dashboards.
 *
 * Only HTTP happens here: reading the request, the session cookie, and the JSON reply. The rules
 * are in {@link AccountsService} and {@link DashboardService}, and the SQL in their repositories.
 */
@RestController
public class AccountsController {
    private final AccountsService accounts;
    private final DashboardService dashboards;
    private final Sessions sessions;
    private final AppConfig config;

    public AccountsController(AccountsService accounts, DashboardService dashboards, Sessions sessions, AppConfig config) {
        this.accounts = accounts;
        this.dashboards = dashboards;
        this.sessions = sessions;
        this.config = config;
    }

    /** Who is signed in (or null). Also sets the CSRF cookie the React app needs. */
    @Endpoint(isPublic = true)
    @GetMapping("/api/auth/session/")
    public Map<String, Object> session(@CurrentUser User user, HttpServletRequest req, HttpServletResponse res) {
        sessions.ensureCsrfCookie(req, res);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("user", user != null ? Users.userJson(user) : null);
        body.put("mock_wallet", config.mockWallet);
        return body;
    }

    @Endpoint(isPublic = true)
    @PostMapping("/api/auth/login/")
    public Map<String, Object> login(RequestData body, HttpServletRequest req, HttpServletResponse res) {
        User user = accounts.authenticate(body.form(), ClientInfo.ip(req, config));
        sessions.signIn(req, res, user.id());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("user", Users.userJson(accounts.findById(user.id()))); // re-read: signing in sets last_login
        result.put("message", "Welcome back, " + user.greetingName() + "!");
        return result;
    }

    @Endpoint(isPublic = true)
    @PostMapping("/api/auth/logout/")
    public Map<String, Object> logout(HttpServletRequest req, HttpServletResponse res) {
        sessions.signOut(req, res);
        return Map.of("message", "You have been signed out.");
    }

    /** Signing up needs a referral code from an admin. The code decides the role. */
    @Endpoint(isPublic = true)
    @PostMapping("/api/auth/register/")
    public ResponseEntity<Map<String, Object>> register(@CurrentUser User current, RequestData body, HttpServletRequest req) {
        if (current != null) throw ApiException.fail("You are already signed in.");
        String roleLabel = accounts.register(body.form(), ClientInfo.ip(req, config));
        return ResponseEntity.status(201).body(Map.of("message", "Account created as " + roleLabel + ". You can now sign in."));
    }

    /** Always the signed-in user: there is no user id in the URL, so nobody can view or edit someone else's profile. */
    @Endpoint(uploads = true)
    @GetMapping("/api/profile/")
    public Map<String, Object> profile(@CurrentUser User user) {
        return Map.of("user", Users.userJson(user));
    }

    @Endpoint(uploads = true)
    @PostMapping("/api/profile/")
    public Map<String, Object> updateProfile(@CurrentUser User user, RequestData body) throws IOException {
        User updated = accounts.updateProfile(user, body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("user", Users.userJson(updated));
        result.put("message", "Profile updated successfully.");
        return result;
    }

    /** Sidebar "needs attention" counts. */
    @Endpoint
    @GetMapping("/api/badges/")
    public Map<String, Object> badges(@CurrentUser User user) {
        return dashboards.badges(user);
    }

    /** The numbers for the signed-in user's own dashboard (one per role). */
    @Endpoint
    @GetMapping("/api/dashboard/")
    public Map<String, Object> dashboard(@CurrentUser User user) {
        return dashboards.dashboard(user);
    }
}
