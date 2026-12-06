package com.rentease.accounts.entity;

/**
 * The person behind an account: name, phone and photo. Kept apart from {@link User}, which holds
 * the account itself (sign-in name, email, role). Both are read from the same row of the users table.
 *
 * @param profilePhoto the stored file name of the profile photo, or "" for none
 */
public record UserData(String firstName, String lastName, String phone, String profilePhoto) {

    public UserData {
        firstName = firstName == null ? "" : firstName;
        lastName = lastName == null ? "" : lastName;
        phone = phone == null ? "" : phone;
        profilePhoto = profilePhoto == null ? "" : profilePhoto;
    }

    /** "First Last", or "" when neither is set. */
    public String fullName() {
        return (firstName + " " + lastName).strip();
    }
}
