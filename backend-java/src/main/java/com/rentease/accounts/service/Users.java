package com.rentease.accounts.service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.rentease.auth.Passwords;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.media.ImageType;
import com.rentease.accounts.entity.User;
import com.rentease.util.Fmt;

/** Users: roles, creating accounts, and the JSON shapes the React app reads. */
@Component
public class Users {
    public static final List<String[]> ROLES = List.of(
        new String[] {"admin", "Admin"},
        new String[] {"owner", "Property Owner"},
        new String[] {"tenant", "Tenant"},
        new String[] {"manager", "Property Manager"});
    public static final Map<String, String> ROLE_LABEL = labels(ROLES);

    /** Roles a referral code can give. Admin accounts can only be created by an admin in Users & Access. */
    public static final List<String[]> REFERRAL_ROLES = ROLES.stream().filter(r -> !r[0].equals("admin")).toList();

    private static final Pattern SPACES = Pattern.compile("(?U)\\s+");

    private final Db db;

    public Users(Db db) {
        this.db = db;
    }

    public static Map<String, String> labels(List<String[]> choices) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String[] c : choices) map.put(c[0], c[1]);
        return map;
    }

    /** [[value, label], ...] as [{value, label}, ...]. */
    public static List<Map<String, Object>> options(List<String[]> choices) {
        return choices.stream().map(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("value", c[0]);
            m.put("label", c[1]);
            return m;
        }).toList();
    }

    public static String fullName(Row u) {
        return (u.text("first_name") + " " + u.text("last_name")).strip();
    }

    public static String displayName(Row u) {
        String full = fullName(u);
        return full.isEmpty() ? u.text("username") : full;
    }

    public static String initials(Row u) {
        return initialsOf(displayName(u));
    }

    /** The first letters of up to two words of `name`, upper case. */
    public static String initialsOf(String name) {
        return Arrays.stream(SPACES.split(name)).filter(s -> !s.isEmpty()).limit(2)
            .map(part -> String.valueOf(part.charAt(0))).collect(Collectors.joining()).toUpperCase(Locale.ROOT);
    }

    /** A Row from column, value pairs (for people joined into another query). */
    public static Row person(Object... pairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return new Row(map);
    }

    /** Name and avatar of another person (an owner or a tenant). */
    public static Map<String, Object> userBrief(Row u) {
        return userBrief(u, false);
    }

    /** Name and avatar (and with `contact`, email and phone) of an account. */
    public static Map<String, Object> userBrief(User u, boolean contact) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", u.id());
        data.put("username", u.username());
        data.put("full_name", u.displayName());
        data.put("initials", u.initials());
        data.put("photo", ImageType.fileUrl(u.data().profilePhoto().isEmpty() ? null : u.data().profilePhoto()));
        if (contact) {
            data.put("email", u.email());
            data.put("phone", u.data().phone());
        }
        return data;
    }

    public static Map<String, Object> userBrief(Row u, boolean contact) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", u.get("id"));
        data.put("username", u.get("username"));
        data.put("full_name", displayName(u));
        data.put("initials", initials(u));
        data.put("photo", ImageType.fileUrl(u.str("profile_photo")));
        if (contact) {
            data.put("email", u.get("email"));
            data.put("phone", u.get("phone"));
        }
        return data;
    }

    /** The signed-in user's own account. */
    public static Map<String, Object> userJson(Row u) {
        return userJson(User.from(u));
    }

    /** The signed-in user's own account, as the React app reads it. */
    public static Map<String, Object> userJson(User u) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", u.id());
        data.put("username", u.username());
        data.put("full_name", u.displayName());
        data.put("initials", u.initials());
        data.put("photo", ImageType.fileUrl(u.data().profilePhoto()));
        data.put("email", u.email());
        data.put("phone", u.data().phone());
        data.put("first_name", u.data().firstName());
        data.put("last_name", u.data().lastName());
        data.put("role", u.role());
        data.put("role_display", u.roleLabel());
        data.put("is_active", u.active());
        data.put("is_superuser", u.isAdmin());
        data.put("date_joined", Fmt.iso(u.dateJoined()));
        data.put("last_login", Fmt.iso(u.lastLogin()));
        return data;
    }

    /** What createUser needs; the password is hashed, never stored as plain text. */
    public record NewUser(String username, String email, String password, String firstName, String lastName,
            String role, String phone, boolean isActive, Long referralCodeId) {
        public NewUser(String username, String email, String password, String firstName, String lastName, String role) {
            this(username, email, password, firstName, lastName, role, "", true, null);
        }

        /** Compatibility for existing test fixtures and older seed callers; legacy GCash details are ignored. */
        @Deprecated
        public NewUser(String username, String email, String password, String firstName, String lastName,
                String role, String phone, String ignoredGcashName, String ignoredGcashNumber, Boolean isActive,
                Long referralCodeId) {
            this(username, email, password, firstName, lastName, role, phone, isActive == null || isActive, referralCodeId);
        }
    }

    public Row createUser(NewUser u) {
        long id = db.insert("""
            INSERT INTO users (username, email, password, first_name, last_name, role, phone, is_active, date_joined, referral_code_id)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
            u.username(), u.email().toLowerCase(Locale.ROOT), Passwords.hash(u.password()), nz(u.firstName()),
            nz(u.lastName()), u.role() == null ? "tenant" : u.role(), nz(u.phone()), u.isActive() ? 1 : 0,
            Fmt.nowIso(), u.referralCodeId());
        return findUser(id);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    public Row findUser(long id) {
        return db.get("SELECT * FROM users WHERE id = ?", id);
    }

    public boolean usernameTaken(String username, long exceptId) {
        return db.get("SELECT 1 AS x FROM users WHERE LOWER(username) = LOWER(?) AND id <> ?", username, exceptId) != null;
    }

    public boolean emailTaken(String email, long exceptId) {
        return db.get("SELECT 1 AS x FROM users WHERE LOWER(email) = LOWER(?) AND id <> ?", email, exceptId) != null;
    }

    /** SELECT COUNT(*) AS n ... as a number. */
    public static long count(Db db, String sql, Object... params) {
        return db.get(sql, params).num("n");
    }
}
