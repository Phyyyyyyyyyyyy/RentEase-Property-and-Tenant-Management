package com.rentease.leasing.controller;

import java.util.LinkedHashMap;
import java.util.Map;

import com.rentease.accounts.service.Users;
import com.rentease.db.Row;
import com.rentease.leasing.entity.RentalApplication;
import com.rentease.leasing.repository.ApplicationRepository;
import com.rentease.util.Fmt;

/** The JSON shape the React app reads for an application (from an ApplicationRepository view). */
public final class ApplicationJson {
    private ApplicationJson() {}

    /** `forOwner` adds the tenant's contact details. */
    public static Map<String, Object> of(Row a, boolean forOwner) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", a.get("id"));
        data.put("status", a.get("status"));
        data.put("status_display", RentalApplication.STATUS_LABEL.get(a.str("status")));
        data.put("message", a.get("message"));
        data.put("rejection_reason", a.get("rejection_reason"));
        data.put("preferred_move_in", Fmt.iso(a.str("preferred_move_in")));
        data.put("created_at", Fmt.iso(a.str("created_at")));
        data.put("can_withdraw", "pending".equals(a.str("status")));
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("id", a.get("property_id"));
        property.put("name", a.get("property_name"));
        property.put("address", a.get("property_address"));
        property.put("city", a.get("property_city"));
        Map<String, Object> unit = new LinkedHashMap<>();
        unit.put("id", a.get("unit_id"));
        unit.put("name", a.get("unit_name"));
        unit.put("monthly_rent", Fmt.money(a.lng("unit_rent")));
        unit.put("is_vacant", "vacant".equals(a.str("unit_status")));
        unit.put("property", property);
        data.put("unit", unit);
        if (forOwner) data.put("tenant", Users.userBrief(ApplicationRepository.tenantOf(a), true));
        return data;
    }
}
