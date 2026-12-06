package com.rentease.properties.controller;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.Query;
import com.rentease.leasing.service.ApplicationService;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.Unit;
import com.rentease.properties.service.PropertyPhotoService;
import com.rentease.properties.service.PropertyService;
import com.rentease.properties.service.UnitService;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Browse API for tenants: search listed properties and view one with its photos and units.
 * (Applying for a unit is in leasing: ApplicationsController.)
 */
@RestController
@Endpoint(roles = "tenant")
public class BrowseController {
    private final PropertyService properties;
    private final UnitService units;
    private final PropertyPhotoService photos;
    private final ApplicationService applications;

    public BrowseController(PropertyService properties, UnitService units, PropertyPhotoService photos,
            ApplicationService applications) {
        this.properties = properties;
        this.units = units;
        this.photos = photos;
        this.applications = applications;
    }

    @GetMapping("/api/browse/")
    public Map<String, Object> browse(HttpServletRequest req) {
        PropertyService.BrowseResult found = properties.browse(Query.of(req), Query.text(req, "available"));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("properties", found.properties().stream().map(PropertyJson::property).toList());
        result.put("invalid_filter", found.invalidFilter());
        return result;
    }

    @GetMapping("/api/browse/{id}/")
    public Map<String, Object> property(@PathVariable String id, @CurrentUser User user) {
        Property prop = properties.get(Ids.parse(id));
        User owner = properties.ownerOf(prop);
        List<Unit> unitList = units.unitsOf(prop.id());
        Map<String, Object> ownerJson = new LinkedHashMap<>();
        ownerJson.put("full_name", owner.displayName());
        ownerJson.put("phone", owner.data().phone());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("property", PropertyJson.property(prop));
        result.put("photos", photos.photosOf(prop.id()).stream().map(PropertyJson::photo).toList());
        result.put("owner", ownerJson);
        result.put("units", unitList.stream().map(PropertyJson::unit).toList());
        result.put("pending_unit_ids", applications.pendingUnitIds(user.id(), prop.id()));
        String blockReason = applications.applicationBlockReason(user.id());
        result.put("can_apply", blockReason == null && unitList.stream().anyMatch(Unit::isVacant));
        result.put("application_block_reason", blockReason);
        return result;
    }
}
