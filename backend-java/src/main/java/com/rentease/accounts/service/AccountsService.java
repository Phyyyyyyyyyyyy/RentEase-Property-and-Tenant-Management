package com.rentease.accounts.service;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.rentease.auth.Passwords;
import com.rentease.db.Db;
import com.rentease.db.Row;
import com.rentease.admin.entity.ReferralCode;
import com.rentease.admin.service.ReferralCodeService;
import com.rentease.accounts.service.Users;
import com.rentease.http.ApiException;
import com.rentease.http.Form;
import com.rentease.http.RateLimiter;
import com.rentease.http.RateLimits;
import com.rentease.http.UploadedFile;
import com.rentease.media.ImageType;
import com.rentease.media.MediaStorage;
import com.rentease.accounts.entity.User;
import com.rentease.accounts.repository.AccountsRepository;
import com.rentease.accounts.repository.AccountsRepository.NewAccount;

/**
 * Accounts: the rules for signing in, signing up and editing your profile. Reads and writes go
 * through {@link AccountsRepository}; the controller only handles HTTP (sessions, cookies, JSON).
 */
@Service
public class AccountsService {
    /** Letters, digits and @/./+/-/_ only. */
    static final Pattern USERNAME_RE = Pattern.compile("^[\\p{L}\\p{N}_.@+-]+$");

    /** Checking a password takes time; do it even for unknown accounts so the response time doesn't reveal which exist. */
    private static volatile String dummyHash;

    private final AccountsRepository accounts;
    private final ReferralCodeService referrals;
    private final MediaStorage media;

    // Stop password guessing: after too many wrong passwords for one account, or from one network
    // address, sign-in is refused for a while (HTTP 429). Also stops mass sign-ups and guessing referral codes.
    private final RateLimits limits;

    public AccountsService(AccountsRepository accounts, ReferralCodeService referrals, MediaStorage media, RateLimits limits) {
        this.accounts = accounts;
        this.referrals = referrals;
        this.media = media;
        this.limits = limits;
    }

    public User findById(long id) {
        return accounts.findById(id);
    }

    // ------------------------------------------------------------------ sign in

    /**
     * Checks the username (or email) and password in `form`, from network address `ip`. Returns
     * the account, or throws: form errors for a wrong password, 429 after too many attempts.
     */
    public User authenticate(Form form, String ip) {
        String login = form.text("username", 254);
        String password = form.text("password", true, null, false);
        form.check();
        User user = accounts.findByUsernameOrEmail(login);
        // Count by account id, so switching between username and email doesn't reset the count.
        String accountKey = user != null ? "user:" + user.id() : "name:" + login.toLowerCase();
        long wait = Math.max(limits.get("loginPerAccount").retryAfter(accountKey), limits.get("loginPerAddress").retryAfter(ip));
        if (wait > 0) {
            throw tooMany("Too many failed sign-in attempts. Please wait " + RateLimiter.minutes(wait) + " and try again.", wait);
        }
        boolean ok = false;
        if (user != null) {
            ok = Passwords.check(password, user.passwordHash());
        } else {
            if (dummyHash == null) dummyHash = Passwords.hash("timing-only");
            Passwords.check(password, dummyHash);
        }
        if (!ok || !user.active()) {
            limits.get("loginPerAccount").hit(accountKey);
            limits.get("loginPerAddress").hit(ip);
            String message = "Invalid username/email or password. Please try again.";
            throw ApiException.formErrors(Map.of("non_field_errors", List.of(message)), message);
        }
        limits.get("loginPerAccount").reset(accountKey);
        return user;
    }

    // ------------------------------------------------------------------ sign up

    /**
     * Creates an account from the sign-up form. A referral code from an admin is required and
     * decides the role. Returns the new account's role label, e.g. "Tenant".
     */
    public String register(Form form, String ip) {
        long wait = Math.max(limits.get("signupPerAddress").retryAfter(ip), limits.get("badCodesPerAddress").retryAfter(ip));
        if (wait > 0) {
            throw tooMany("Too many sign-up attempts from this network. Please wait " + RateLimiter.minutes(wait)
                + " and try again.", wait);
        }
        String codeText = form.text("referral_code", 64);
        ReferralCode referral = !codeText.isEmpty() && form.ok("referral_code") ? referrals.findActiveCode(codeText) : null;
        if (!codeText.isEmpty() && form.ok("referral_code") && referral == null) {
            limits.get("badCodesPerAddress").hit(ip);
            form.error("referral_code", "This referral code isn’t valid. Check it with the person who gave it to you.");
        }
        Map<String, String> values = validateNewAccount(form, null);
        form.check();
        String role = referral.role();
        try {
            accounts.insert(new NewAccount(values.get("username"), values.get("email"), Passwords.hash(values.get("password")),
                values.get("first_name"), values.get("last_name"), role, values.get("phone"), referral.id()));
        } catch (RuntimeException error) {
            // The same username or email registered at the same moment by another request.
            if (Db.isUniqueViolation(error)) {
                throw ApiException.formErrors(Map.of("username", List.of("This username or email is already taken.")));
            }
            throw error;
        }
        limits.get("signupPerAddress").hit(ip);
        return Users.ROLE_LABEL.get(role);
    }

    // ------------------------------------------------------------------ profile

    /** Applies the profile form (names, email, phone, photo) to `user` and returns the updated account. */
    public User updateProfile(User user, Form form) throws IOException {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("first_name", form.text("first_name", 150));
        values.put("last_name", form.text("last_name", 150));
        String email = form.email("email");
        values.put("email", email);
        values.put("phone", form.optionalText("phone", 20));
        if (!email.isEmpty() && form.ok("email") && accounts.emailTaken(email, user.id())) {
            form.error("email", "That email is already used by another account.");
        }

        // The photo works like a file input with a "Clear" checkbox.
        String field = "profile_photo";
        UploadedFile file = form.file(field);
        boolean clear = List.of("on", "true", "1").contains(form.raw(field + "-clear"));
        boolean change = false;
        if (file != null && clear) {
            form.error(field, "Please either submit a file or check the clear checkbox, not both.");
        } else if (file != null) {
            if (ImageType.of(file) != null) change = true;
            else form.error(field, ImageType.INVALID_IMAGE);
        } else if (clear) {
            change = true;
        }

        form.check();

        if (change) {
            values.put(field, file != null ? media.save("profile_photos", file) : "");
            media.remove(user.data().profilePhoto());
        }
        accounts.updateProfile(user.id(), values);
        return accounts.findById(user.id());
    }

    // ------------------------------------------------------ shared validation

    /**
     * Validate the fields of a new account (sign-up, and admins creating users). `roles` are the
     * roles to choose from; without it (sign-up) the role comes from the referral code instead.
     * Returns the cleaned values; errors are recorded on `form`.
     */
    public Map<String, String> validateNewAccount(Form form, List<String[]> roles) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("first_name", form.text("first_name", 150));
        values.put("last_name", form.text("last_name", 150));
        values.put("username", form.text("username", 150));
        values.put("email", form.email("email"));
        values.put("phone", form.text("phone", 20));
        if (roles != null) values.put("role", form.choice("role", roles));
        String username = values.get("username");
        if (!username.isEmpty() && form.ok("username")) {
            if (!USERNAME_RE.matcher(username).matches()) {
                form.error("username", "Enter a valid username. This value may contain only letters, numbers, and @/./+/-/_ characters.");
            } else if (accounts.usernameTaken(username, 0)) {
                form.error("username", "This username is already taken.");
            }
        }
        String email = values.get("email");
        if (!email.isEmpty() && form.ok("email") && accounts.emailTaken(email, 0)) {
            form.error("email", "An account with this email already exists.");
        }
        values.put("password", validateNewPassword(form, values, true));
        return values;
    }

    /** password1 + password2: must match and pass the password rules. Errors go on password2. */
    public static String validateNewPassword(Form form, Map<String, String> user, boolean required) {
        String password1 = form.text("password1", required, null, false);
        String password2 = form.text("password2", required || !password1.isEmpty(), null, false);
        if (password1.isEmpty() || password2.isEmpty()) return "";
        if (!password1.equals(password2)) {
            form.error("password2", "The two password fields didn’t match.");
            return "";
        }
        for (String problem : Passwords.problems(password2, user)) form.error("password2", problem);
        return password2;
    }

    private static ApiException tooMany(String message, long wait) {
        return ApiException.fail(message, 429).header("Retry-After", String.valueOf(wait));
    }
}
