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
import com.rentease.accounts.service.Users;
import com.rentease.db.Row;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;
import com.rentease.properties.entity.Property;
import com.rentease.properties.service.PropertyPhotoService;
import com.rentease.properties.service.PropertyService;
import com.rentease.properties.service.UnitService;

/**
 * Properties API for owners and property managers (CRUD on properties, plus assigning a manager).
 * HTTP only; the rules are in PropertyService. Owners change their properties; managers can only
 * view the ones assigned to them.
 */
@RestController ////for web services and API.
public class PropertiesController {
    private final PropertyService properties;
    private final UnitService units;
    private final PropertyPhotoService photos;

    public PropertiesController(PropertyService properties, UnitService units, PropertyPhotoService photos) {
        this.properties = properties;
        this.units = units;
        this.photos = photos;
    }

    @Endpoint(roles = {"owner", "manager"})
    @GetMapping("/api/owner/properties/")
    public Map<String, Object> list(@CurrentUser User user) {
        return Map.of("properties", properties.listRun(user).stream().map(PropertyJson::property).toList());
    }

    @Endpoint(roles = {"owner", "manager"})
    @PostMapping("/api/owner/properties/")
    public ResponseEntity<Map<String, Object>> create(@CurrentUser User user, RequestData body) {
        Property prop = properties.create(user, body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("property", PropertyJson.property(prop));
        result.put("message", prop.name() + " added. Now add its units so tenants can apply.");
        return ResponseEntity.status(201).body(result);
    }

    @Endpoint(roles = {"owner", "manager"})
    @GetMapping("/api/owner/properties/{id}/")
    public Map<String, Object> get(@PathVariable String id, @CurrentUser User user) {
        Row prop = properties.runProperty(Ids.parse(id), user);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("property", PropertyJson.property(prop));
        result.put("photos", photos.photosOf(prop.id()).stream().map(PropertyJson::photo).toList());
        result.put("units", units.unitViews(prop.id()).stream().map(PropertyJson::unit).toList());
        result.put("can_edit", "owner".equals(user.role()));
        return result;
    }

    @Endpoint(roles = {"owner", "manager"})
    @PutMapping("/api/owner/properties/{id}/")
    public Map<String, Object> update(@PathVariable String id, @CurrentUser User user, RequestData body) {
        Property updated = properties.update(Ids.parse(id), user, body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("property", PropertyJson.property(updated));
        result.put("message", updated.name() + " updated.");
        return result;
    }

    @Endpoint(roles = {"owner", "manager"})
    @DeleteMapping("/api/owner/properties/{id}/")
    public Map<String, Object> delete(@PathVariable String id, @CurrentUser User user) {
        return Map.of("message", properties.delete(Ids.parse(id), user).name() + " deleted.");
    }

    /** The owner picks a Property Manager for a property (or none). */
    @Endpoint(roles = "owner")
    @PutMapping("/api/owner/properties/{id}/manager/")
    public Map<String, Object> setManager(@PathVariable String id, @CurrentUser User user, RequestData body) {
        return Map.of("message", properties.setManager(Ids.parse(id), user, body.form()));
    }

    /** Active Property Managers an owner can assign. */
    @Endpoint(roles = "owner")
    @GetMapping("/api/owner/managers/")
    public Map<String, Object> managers() {
        return Map.of("managers", properties.managers().stream().map(m -> Users.userBrief(m, true)).toList());
    }
}
