package com.rentease.properties.controller;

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
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.Unit;
import com.rentease.properties.service.UnitService;

/** Units API for owners (CRUD on a property's units). HTTP only; the rules are in UnitService. */
@RestController
@Endpoint(roles = "owner")
public class UnitsController {
    private final UnitService units;

    public UnitsController(UnitService units) {
        this.units = units;
    }

    @PostMapping("/api/owner/properties/{id}/units/")
    public ResponseEntity<Map<String, Object>> create(@PathVariable String id, @CurrentUser User user, RequestData body) {
        Unit unit = units.create(Ids.parse(id), user, body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("unit", PropertyJson.unit(unit));
        result.put("message", unit.name() + " added to " + units.propertyOf(unit).name() + ".");
        return ResponseEntity.status(201).body(result);
    }

    @GetMapping("/api/owner/units/{id}/")
    public Map<String, Object> get(@PathVariable String id, @CurrentUser User user) {
        Unit unit = units.ownUnit(Ids.parse(id), user);
        Property prop = units.propertyOf(unit);
        Map<String, Object> property = new LinkedHashMap<>();
        property.put("id", prop.id());
        property.put("name", prop.name());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("unit", PropertyJson.unit(unit));
        result.put("property", property);
        return result;
    }

    @PutMapping("/api/owner/units/{id}/")
    public Map<String, Object> update(@PathVariable String id, @CurrentUser User user, RequestData body) {
        Unit updated = units.update(Ids.parse(id), user, body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("unit", PropertyJson.unit(updated));
        result.put("message", updated.name() + " updated.");
        return result;
    }

    @DeleteMapping("/api/owner/units/{id}/")
    public Map<String, Object> delete(@PathVariable String id, @CurrentUser User user) {
        Unit unit = units.delete(Ids.parse(id), user);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("message", unit.name() + " deleted.");
        result.put("property_id", unit.propertyId());
        return result;
    }
}
