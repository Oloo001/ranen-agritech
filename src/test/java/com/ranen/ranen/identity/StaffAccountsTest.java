package com.ranen.ranen.identity;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@TestPropertySource(properties = {"sms.provider=console", "admin.username=boss", "admin.password=first-admin-pass"})
class StaffAccountsTest {

    private static final String PASSWORD = "correct-horse-1";

    @Autowired StaffAccounts accounts;
    @Autowired StaffUserDetailsService userDetails;
    @Autowired StaffBootstrap bootstrap;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void setUp() {
        clean();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        assertEquals("ranen_test", db, "Refusing to run: tests must use the ranen_test database");
        jdbc.sql("DELETE FROM staff_users").update();
    }

    @Test
    void accountsAreCreatedAndStoredHashed() {
        assertTrue(accounts.create("Officer1", PASSWORD, "REVIEWER").isEmpty());   // uppercase is normalised
        UserDetails u = userDetails.loadUserByUsername("officer1");
        assertTrue(u.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_REVIEWER")));
        assertTrue(encoder.matches(PASSWORD, u.getPassword()));
        assertFalse(u.getPassword().contains(PASSWORD), "the password must never be stored as plain text");
    }

    @Test
    void badInputIsRejected() {
        assertTrue(accounts.create("ab", PASSWORD, "REVIEWER").isPresent(), "username too short");
        assertTrue(accounts.create("has space", PASSWORD, "REVIEWER").isPresent(), "bad characters");
        assertTrue(accounts.create("okname", "short", "REVIEWER").isPresent(), "password too short");
        assertTrue(accounts.create("okname", PASSWORD, "KING").isPresent(), "unknown role");
        accounts.create("okname", PASSWORD, "REVIEWER");
        assertTrue(accounts.create("okname", PASSWORD, "ADMIN").isPresent(), "duplicate username");
    }

    @Test
    void unknownUsersAreRefused() {
        assertThrows(UsernameNotFoundException.class, () -> userDetails.loadUserByUsername("nobody"));
    }

    @Test
    void aDisabledAccountCannotLogIn() {
        accounts.create("boss1", PASSWORD, "ADMIN");
        accounts.create("rev1", PASSWORD, "REVIEWER");
        assertTrue(accounts.setEnabled("boss1", "rev1", false).isEmpty());
        assertFalse(userDetails.loadUserByUsername("rev1").isEnabled());
        assertTrue(accounts.setEnabled("boss1", "rev1", true).isEmpty());
        assertTrue(userDetails.loadUserByUsername("rev1").isEnabled());
    }

    @Test
    void theLastEnabledAdminCannotBeLockedOut() {
        accounts.create("boss1", PASSWORD, "ADMIN");
        accounts.create("boss2", PASSWORD, "ADMIN");

        assertTrue(accounts.setEnabled("boss2", "boss1", false).isEmpty(), "allowed while boss2 is still enabled");
        assertTrue(accounts.setEnabled("boss1", "boss2", false).isPresent(), "boss2 is now the last admin");
        assertTrue(accounts.setEnabled("boss2", "boss2", false).isPresent(), "nobody disables themselves");
        assertTrue(userDetails.loadUserByUsername("boss2").isEnabled());
    }

    @Test
    void changingYourOwnPasswordNeedsTheCurrentOne() {
        accounts.create("rev1", PASSWORD, "REVIEWER");
        assertTrue(accounts.changeOwnPassword("rev1", "wrong-password-1", "brand-new-pass-1").isPresent());
        assertTrue(accounts.changeOwnPassword("rev1", PASSWORD, "brand-new-pass-1").isEmpty());
        assertTrue(encoder.matches("brand-new-pass-1", userDetails.loadUserByUsername("rev1").getPassword()));
        assertTrue(accounts.changeOwnPassword("rev1", "brand-new-pass-1", "short").isPresent());
    }

    @Test
    void theFirstAdminIsCreatedFromSettingsOnlyWhenTheTableIsEmpty() {
        bootstrap.run(null);
        assertEquals(1, accounts.list().size());
        assertEquals("boss", accounts.list().get(0).username());
        assertEquals("ADMIN", accounts.list().get(0).role());

        bootstrap.run(null);
        assertEquals(1, accounts.list().size(), "a second start must not create anything");
    }
}
