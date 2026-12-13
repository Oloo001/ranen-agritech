package com.ranen.ranen.identity;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** Every method returns Optional.empty() on success, or a message explaining what went wrong. */
@Service
public class StaffAccounts {

    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9._-]{3,30}$");
    private static final Set<String> ROLES = Set.of("ADMIN", "REVIEWER");

    private final StaffUserRepository repository;
    private final PasswordEncoder encoder;

    public StaffAccounts(StaffUserRepository repository, PasswordEncoder encoder) {
        this.repository = repository;
        this.encoder = encoder;
    }

    public static String normalize(String username) {
        return username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
    }

    public List<StaffUser> list() {
        return repository.list();
    }

    public Optional<String> create(String usernameRaw, String password, String role) {
        String username = normalize(usernameRaw);
        if (!USERNAME.matcher(username).matches()) {
            return Optional.of("Username must be 3-30 characters: lowercase letters, digits, dot, dash or underscore.");
        }
        if (!ROLES.contains(role)) {
            return Optional.of("Unknown role.");
        }
        Optional<String> weak = checkPassword(password);
        if (weak.isPresent()) {
            return weak;
        }
        return repository.create(username, encoder.encode(password), role)
                ? Optional.empty()
                : Optional.of("That username is already taken.");
    }

    public Optional<String> checkPassword(String password) {
        if (password == null || password.length() < 10) {
            return Optional.of("Password must be at least 10 characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return Optional.of("Password is too long (72 bytes at most).");
        }
        return Optional.empty();
    }

    public Optional<String> resetPassword(String usernameRaw, String newPassword) {
        Optional<String> weak = checkPassword(newPassword);
        if (weak.isPresent()) {
            return weak;
        }
        return repository.setPassword(normalize(usernameRaw), encoder.encode(newPassword))
                ? Optional.empty()
                : Optional.of("No such account.");
    }

    public Optional<String> changeOwnPassword(String username, String current, String newPassword) {
        Optional<StaffUserRepository.Login> login = repository.findLogin(normalize(username));
        if (login.isEmpty() || !encoder.matches(current, login.get().passwordHash())) {
            return Optional.of("Your current password is wrong.");
        }
        return resetPassword(username, newPassword);
    }

    public Optional<String> setEnabled(String actingUser, String usernameRaw, boolean enabled) {
        String username = normalize(usernameRaw);
        if (!enabled && username.equals(normalize(actingUser))) {
            return Optional.of("You cannot disable your own account.");
        }
        return repository.setEnabled(username, enabled)
                ? Optional.empty()
                : Optional.of("Not changed: no such account, or it is the last enabled admin.");
    }
}
