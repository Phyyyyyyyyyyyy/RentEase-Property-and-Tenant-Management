package com.rentease.properties.controller;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.rentease.accounts.entity.User;
import com.rentease.http.CurrentUser;
import com.rentease.http.Endpoint;
import com.rentease.http.Ids;
import com.rentease.http.RequestData;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.PropertyPhoto;
import com.rentease.properties.service.PropertyPhotoService;

/** Property photos API for owners: upload, pick the cover, remove. HTTP only; the rules are in PropertyPhotoService. */
@RestController
public class PropertyPhotosController {
    private final PropertyPhotoService photos;

    public PropertyPhotosController(PropertyPhotoService photos) {
        this.photos = photos;
    }

    private List<Map<String, Object>> photosOf(long propertyId) {
        return photos.photosOf(propertyId).stream().map(PropertyJson::photo).toList();
    }

    /** One photo per request (the page sends several one after another). */
    @Endpoint(roles = "owner", uploads = true)
    @PostMapping("/api/owner/properties/{id}/photos/")
    public ResponseEntity<Map<String, Object>> add(@PathVariable String id, @CurrentUser User user, RequestData body)
            throws IOException {
        Property prop = photos.add(Ids.parse(id), user, body.form());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("photos", photosOf(prop.id()));
        result.put("message", "Photo added to " + prop.name() + ".");
        return ResponseEntity.status(201).body(result);
    }

    @Endpoint(roles = "owner")
    @PostMapping("/api/owner/photos/{id}/cover/")
    public Map<String, Object> makeCover(@PathVariable String id, @CurrentUser User user) {
        PropertyPhoto photo = photos.makeCover(Ids.parse(id), user);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("photos", photosOf(photo.propertyId()));
        result.put("message", "Cover photo of " + photos.propertyOf(photo).name() + " changed.");
        return result;
    }

    @Endpoint(roles = "owner")
    @DeleteMapping("/api/owner/photos/{id}/")
    public Map<String, Object> delete(@PathVariable String id, @CurrentUser User user) {
        PropertyPhoto photo = photos.delete(Ids.parse(id), user);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("photos", photosOf(photo.propertyId()));
        result.put("message", "Photo removed from " + photos.propertyOf(photo).name() + ".");
        return result;
    }
}
