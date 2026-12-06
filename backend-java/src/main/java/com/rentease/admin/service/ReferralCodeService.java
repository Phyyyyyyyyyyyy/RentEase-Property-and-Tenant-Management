package com.rentease.admin.service;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.rentease.accounts.entity.User;
import com.rentease.accounts.service.Users;
import com.rentease.admin.entity.ReferralCode;
import com.rentease.admin.repository.ReferralCodeRepository;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.util.Fmt;

/**
 * Referral codes: signing up needs one. An admin creates each code for one role (Property
 * Owner, Tenant, or Property Manager); the new account gets that role. A code works any number
 * of times until an admin disables it.
 */
@Service
public class ReferralCodeService {
    /** No 0/O or 1/I/L, so codes are easy to read out and type. */
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    public static final Pattern CUSTOM_CODE_RE = Pattern.compile("^[A-Z0-9-]{4,32}$");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ReferralCodeRepository codes;

    public ReferralCodeService(ReferralCodeRepository codes) {
        this.codes = codes;
    }

    /** A random code like "K7QX-M2PA" (31^8, about 850 billion possibilities, so it can't be guessed). */
    public static String generateCode() {
        return part() + "-" + part();
    }

    private static String part() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 4; i++) s.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return s.toString();
    }

    public static String normalizeCode(String text) {
        return text == null ? "" : text.strip().toUpperCase(Locale.ROOT);
    }

    /** The active referral code matching `text` (any letter case), or null. Used by sign-up. */
    public ReferralCode findActiveCode(String text) {
        String code = normalizeCode(text);
        if (code.isEmpty()) return null;
        return codes.findActiveByCode(code).orElse(null);
    }

    public List<Row> list() {
        return codes.findAllViews();
    }

    /** A code with its creator and use count; 404 if there is none. */
    public Row get(long id) {
        return codes.findViewById(id).orElseThrow(ApiException::notFound);
    }

    /** Creates a code from the form: a typed code, or a random one when left empty. Returns it with its message. */
    public Map<String, Object> create(User admin, Form form) {
        String role = form.choice("role", Users.REFERRAL_ROLES);
        String label = form.optionalText("label", 100);
        String custom = normalizeCode(form.optionalText("code", 32));
        if (!custom.isEmpty() && form.ok("code") && !CUSTOM_CODE_RE.matcher(custom).matches()) {
            form.error("code", "Use 4–32 letters, numbers, or dashes.");
        }
        form.check();
        for (int attempt = 0; attempt < 5; attempt++) {
            String code = custom.isEmpty() ? generateCode() : custom;
            try {
                long id = codes.insert(code, role, label, admin.id(), Fmt.nowIso());
                Map<String, Object> result = new LinkedHashMap<>();
                result.put("code", referralJson(get(id)));
                result.put("message", "Referral code " + code + " created for " + Users.ROLE_LABEL.get(role) + " accounts.");
                return result;
            } catch (RuntimeException error) {
                if (!Db.isUniqueViolation(error)) throw error;
                if (!custom.isEmpty()) throw ApiException.formErrors(Map.of("code", List.of("That code already exists. Choose another.")));
                // A random code clashed (extremely unlikely): try another.
            }
        }
        throw ApiException.fail("Could not create a unique code. Please try again.");
    }

    /** Turn a code on or off, or change its label. Disabling stops new sign-ups; existing accounts are unaffected. */
    public Map<String, Object> update(long id, Form form) {
        Row row = get(id);
        String label = form.has("label") ? form.optionalText("label", 100) : row.str("label");
        boolean active = form.has("is_active")
            ? List.of("true", "on", "1").contains(form.raw("is_active").toLowerCase())
            : row.bool("is_active");
        form.check();
        codes.update(row.id(), label, active);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", referralJson(get(id)));
        result.put("message", "Referral code " + row.str("code") + (active ? " is active." : " is disabled."));
        return result;
    }

    /** Only unused codes can be deleted; used ones are disabled instead so the record stays. */
    public String delete(long id) {
        Row row = get(id);
        if (row.num("uses") > 0) throw ApiException.fail("This code has been used to create accounts, so it can only be disabled.");
        codes.delete(row.id());
        return "Referral code " + row.str("code") + " deleted.";
    }

    public static Map<String, Object> referralJson(Row r) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", r.get("id"));
        data.put("code", r.get("code"));
        data.put("role", r.get("role"));
        data.put("role_display", Users.ROLE_LABEL.get(r.str("role")));
        data.put("label", r.get("label"));
        data.put("is_active", r.bool("is_active"));
        data.put("uses", r.num("uses"));
        String creator = r.str("creator_username");
        data.put("created_by", creator != null && !creator.isEmpty()
            ? Users.displayName(Users.person("username", creator, "first_name", r.get("creator_first_name"),
                "last_name", r.get("creator_last_name")))
            : null);
        data.put("created_at", Fmt.iso(r.str("created_at")));
        return data;
    }
}
