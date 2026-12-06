package com.rentease.properties.service;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.db.Db;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.http.UploadedFile;
import com.rentease.media.ImageType;
import com.rentease.media.MediaStorage;
import com.rentease.properties.entity.Property;
import com.rentease.properties.entity.PropertyPhoto;
import com.rentease.properties.repository.PropertyPhotoRepository;
import com.rentease.properties.repository.PropertyRepository;
import com.rentease.util.Fmt;

/**
 * Property photos: up to 10 per property, 5 MB each, real images only. The first photo is the
 * cover; the owner can pick another. The files go to media storage (Supabase Storage on the
 * live site) and the table keeps their paths.
 */
@Service
public class PropertyPhotoService {
    private final Db db;
    private final PropertyPhotoRepository photos;
    private final PropertyRepository properties;
    private final PropertyService propertyService;
    private final MediaStorage media;

    public PropertyPhotoService(Db db, PropertyPhotoRepository photos, PropertyRepository properties,
            PropertyService propertyService, MediaStorage media) {
        this.db = db;
        this.photos = photos;
        this.properties = properties;
        this.propertyService = propertyService;
        this.media = media;
    }

    /** A property's photos, cover first. */
    public List<PropertyPhoto> photosOf(long propertyId) {
        return photos.findByProperty(propertyId);
    }

    /** A photo of a property the user owns; 404 otherwise. */
    private PropertyPhoto ownPhoto(long id, User user) {
        return photos.findOwned(id, user.id()).orElseThrow(ApiException::notFound);
    }

    public Property propertyOf(PropertyPhoto photo) {
        return properties.findById(photo.propertyId()).orElseThrow();
    }

    /** Adds one photo (the page sends several one after another). Returns the property. */
    public Property add(long propertyId, User user, Form form) throws IOException {
        Property prop = propertyService.ownProperty(propertyId, user);
        UploadedFile file = form.file("photo");
        if (file == null) form.error("photo", "Choose a photo to upload.");
        else if (ImageType.of(file) == null) form.error("photo", ImageType.INVALID_IMAGE);
        else if (file.size() > PropertyPhoto.MAX_BYTES) form.error("photo", "Each photo must be 5 MB or smaller.");
        form.check();
        String full = "A property can have up to " + PropertyPhoto.MAX_PHOTOS + " photos. Remove one to add another.";
        if (photos.countByProperty(prop.id()) >= PropertyPhoto.MAX_PHOTOS) throw tooMany(full);
        String path = media.save("property_photos", file);
        try {
            db.tx(() -> {
                if (!photos.addLast(prop.id(), path, PropertyPhoto.MAX_PHOTOS, Fmt.nowIso())) throw tooMany(full);
            });
        } catch (RuntimeException error) {
            media.remove(path);
            throw error;
        }
        return prop;
    }

    private static ApiException tooMany(String message) {
        return ApiException.formErrors(Map.of("photo", List.of(message)));
    }

    /** Makes a photo the cover: it moves before all the others. Returns the photo. */
    public PropertyPhoto makeCover(long id, User user) {
        PropertyPhoto photo = ownPhoto(id, user);
        photos.makeCover(photo.id(), photo.propertyId());
        return photo;
    }

    /** Removes a photo and its file. Returns the removed photo. */
    public PropertyPhoto delete(long id, User user) {
        PropertyPhoto photo = ownPhoto(id, user);
        photos.delete(photo.id());
        media.remove(photo.path());
        return photo;
    }
}
