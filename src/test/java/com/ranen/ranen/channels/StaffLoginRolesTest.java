package com.ranen.ranen.channels;

import com.ranen.ranen.identity.StaffAccounts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"server.port=18090", "sms.provider=console"})
class StaffLoginRolesTest {

    private static final String BASE = "http://localhost:18090";
    private static final String PASSWORD = "correct-horse-1";

    @Autowired StaffAccounts accounts;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void setUp() {
        clean();
        accounts.create("boss1", PASSWORD, "ADMIN");
        accounts.create("rev1", PASSWORD, "REVIEWER");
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

    // A client with its own cookie jar, like one browser window.
    private HttpClient newBrowser() {
        return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .cookieHandler(new CookieManager()).build();
    }

    private HttpResponse<String> get(HttpClient browser, String path) throws Exception {
        return browser.send(HttpRequest.newBuilder(URI.create(BASE + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    // Signs in the way a browser does: read the form's hidden CSRF code, then post it back.
    private HttpResponse<String> login(HttpClient browser, String user, String pass) throws Exception {
        String page = get(browser, "/login").body();
        Matcher tag = Pattern.compile("<input[^>]*name=\"_csrf\"[^>]*>").matcher(page);
        assertTrue(tag.find(), "the login page should contain a CSRF field");
        Matcher value = Pattern.compile("value=\"([^\"]+)\"").matcher(tag.group());
        assertTrue(value.find(), "the CSRF field should have a value");

        String body = "username=" + enc(user) + "&password=" + enc(pass) + "&_csrf=" + enc(value.group(1));
        return browser.send(HttpRequest.newBuilder(URI.create(BASE + "/login"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void anAdminCanOpenEverything() throws Exception {
        HttpClient browser = newBrowser();
        assertEquals(302, login(browser, "boss1", PASSWORD).statusCode());
        assertEquals(200, get(browser, "/admin").statusCode());
        assertEquals(200, get(browser, "/admin/messages").statusCode());
        assertEquals(200, get(browser, "/admin/users").statusCode());
    }

    @Test
    void aReviewerCannotManageAccounts() throws Exception {
        HttpClient browser = newBrowser();
        assertEquals(302, login(browser, "rev1", PASSWORD).statusCode());
        assertEquals(200, get(browser, "/admin").statusCode());
        assertEquals(200, get(browser, "/admin/messages").statusCode());
        assertEquals(200, get(browser, "/admin/password").statusCode());
        assertEquals(403, get(browser, "/admin/users").statusCode());
        assertEquals(403, get(browser, "/admin/run-advice").statusCode());
    }

    @Test
    void aWrongPasswordIsRefused() throws Exception {
        HttpClient browser = newBrowser();
        HttpResponse<String> r = login(browser, "rev1", "wrong-password-1");
        assertEquals(302, r.statusCode());
        assertTrue(r.headers().firstValue("Location").orElse("").contains("error"));
        assertEquals(302, get(browser, "/admin").statusCode(), "still not signed in");
    }

    @Test
    void aDisabledAccountCannotSignIn() throws Exception {
        accounts.setEnabled("boss1", "rev1", false);
        HttpClient browser = newBrowser();
        HttpResponse<String> r = login(browser, "rev1", PASSWORD);
        assertTrue(r.headers().firstValue("Location").orElse("").contains("error"));
        assertEquals(302, get(browser, "/admin").statusCode());
    }
}
