package com.rentease.leasing.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.Query;
import com.rentease.http.RequestData;
import com.rentease.leasing.service.ApplicationService;
import com.rentease.leasing.service.ApplicationService.ApplicationList;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Rental applications API: tenants apply, view, edit and withdraw; owners and managers list and
 * approve or reject. HTTP only; the rules are in ApplicationService.
 */
@RestController
public class ApplicationsController {
    private final ApplicationService applications;

    public ApplicationsController(ApplicationService applications) {
        this.applications = applications;
    }

    private static Map<String, Object> listJson(ApplicationList list, boolean forOwner) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", list.status());
        result.put("status_tabs", list.tabs());
        result.put("applications", list.rows().stream().map(a -> ApplicationJson.of(a, forOwner)).toList());
        return result;
    }

    // ---------------------------------------------------------------- tenant

    @Endpoint(roles = "tenant")
    @PostMapping("/api/browse/{id}/apply/")
    public ResponseEntity<Map<String, Object>> apply(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return ResponseEntity.status(201).body(applications.apply(Ids.parse(id), user, body.form()));
    }

    @Endpoint(roles = "tenant")
    @GetMapping("/api/applications/")
    public Map<String, Object> list(@CurrentUser User user, HttpServletRequest req) {
        return listJson(applications.tenantList(user, Query.text(req, "status")), false);
    }

    @Endpoint(roles = "tenant")
    @GetMapping("/api/applications/{id}/")
    public Map<String, Object> get(@PathVariable String id, @CurrentUser User user) {
        return Map.of("application", ApplicationJson.of(applications.ownApplication(Ids.parse(id), user), false));
    }

    @Endpoint(roles = "tenant")
    @PutMapping("/api/applications/{id}/")
    public Map<String, Object> update(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return Map.of("message", applications.update(Ids.parse(id), user, body.form()));
    }

    @Endpoint(roles = "tenant")
    @PostMapping("/api/applications/{id}/withdraw/")
    public Map<String, Object> withdraw(@PathVariable String id, @CurrentUser User user) {
        return Map.of("message", applications.withdraw(Ids.parse(id), user));
    }

    // ------------------------------------------------------- owner and manager

    @Endpoint(roles = {"owner", "manager"})
    @GetMapping("/api/owner/applications/")
    public Map<String, Object> ownerList(@CurrentUser User user, HttpServletRequest req) {
        return listJson(applications.runnerList(user, Query.get(req, "status")), true);
    }

    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/applications/{id}/{decision}/")
    public Map<String, Object> decide(@PathVariable String id, @PathVariable String decision, @CurrentUser User user,
                                      RequestData body) {
        if (!decision.equals("approve") && !decision.equals("reject")) throw com.rentease.http.ApiException.notFound();
        return Map.of("message", applications.decide(Ids.parse(id), decision, user, body.get("reason")));
    }
}
