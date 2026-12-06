package com.rentease.leasing.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;
import com.rentease.leasing.service.LeaseService;

/**
 * Leasing API: tenants view their leases; owners and property managers renew, terminate, or set
 * the deposit of leases on the properties they run. HTTP only; the rules are in LeaseService.
 */
@RestController
public class LeasesController {
    private final LeaseService leases;

    public LeasesController(LeaseService leases) {
        this.leases = leases;
    }

    @Endpoint(roles = "tenant")
    @GetMapping("/api/leases/")
    public Map<String, Object> list(@CurrentUser User user) {
        List<Map<String, Object>> found = leases.tenantLeases(user.id()).stream().map(t -> {
            Map<String, Object> data = new LinkedHashMap<>(LeaseService.leaseJson(t.lease()));
            data.put("tenancy_id", t.id());
            Map<String, Object> unit = new LinkedHashMap<>();
            unit.put("id", t.unit().id());
            unit.put("name", t.unit().name());
            Map<String, Object> property = new LinkedHashMap<>();
            property.put("id", t.property().id());
            property.put("name", t.property().name());
            data.put("unit", unit);
            data.put("property", property);
            return data;
        }).toList();
        return Map.of("leases", found);
    }

    /** Set the security deposit (money held, not rent; it doesn't count toward the balance). */
    @Endpoint(roles = {"owner", "manager"})
    @PutMapping("/api/owner/leases/{id}/")
    public Map<String, Object> setDeposit(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return Map.of("message", leases.setDeposit(Ids.parse(id), user, body.form()));
    }

    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/leases/{id}/renew/")
    public Map<String, Object> renew(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return Map.of("message", leases.renew(Ids.parse(id), user, body.form()));
    }

    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/leases/{id}/terminate/")
    public Map<String, Object> terminate(@PathVariable String id, @CurrentUser User user) {
        return Map.of("message", leases.terminate(Ids.parse(id), user));
    }
}
