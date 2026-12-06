package com.rentease.admin.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.admin.service.ReferralCodeService;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;

/** Admin API: create, list, enable/disable, and delete referral codes. HTTP only; the rules are in ReferralCodeService. */
@RestController
@Endpoint(roles = "admin")
public class ReferralsController {
    private final ReferralCodeService codes;

    public ReferralsController(ReferralCodeService codes) {
        this.codes = codes;
    }

    @GetMapping("/api/admin/referral-codes/")
    public Map<String, Object> list() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("codes", codes.list().stream().map(ReferralCodeService::referralJson).toList());
        result.put("roles", Users.options(Users.REFERRAL_ROLES));
        return result;
    }

    @PostMapping("/api/admin/referral-codes/")
    public ResponseEntity<Map<String, Object>> create(@CurrentUser User user, RequestData body) {
        return ResponseEntity.status(201).body(codes.create(user, body.form()));
    }

    @PutMapping("/api/admin/referral-codes/{id}/")
    public Map<String, Object> update(@PathVariable String id, RequestData body) {
        return codes.update(Ids.parse(id), body.form());
    }

    @DeleteMapping("/api/admin/referral-codes/{id}/")
    public Map<String, Object> delete(@PathVariable String id) {
        return Map.of("message", codes.delete(Ids.parse(id)));
    }
}
