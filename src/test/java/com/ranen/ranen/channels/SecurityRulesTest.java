package com.ranen.ranen.channels;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT,
        properties = {"server.port=18089", "sms.provider=console"})
class SecurityRulesTest {

    private static final String BASE = "http://localhost:18089";

    // Does not follow redirects, so we can see them.
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    private HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(BASE + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postForm(String path, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(BASE + path))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void ussdWorksWithoutLoginOrCsrfCode() throws Exception {
        HttpResponse<String> r = postForm("/ussd", "phoneNumber=%2B254722000009&text=");
        assertEquals(200, r.statusCode());
        assertTrue(r.body().startsWith("CON "), "unexpected body: " + r.body());
    }

    @Test
    void smsWebhookWorksWithTheTokenAndNoLogin() throws Exception {
        HttpResponse<String> r = postForm("/sms/incoming?token=testtoken", "from=%2B254722000009&text=hello");
        assertEquals(200, r.statusCode());
        assertEquals("OK", r.body());
    }

    @Test
    void smsWebhookStillRefusesAMissingToken() throws Exception {
        assertEquals(403, postForm("/sms/incoming", "from=%2B254722000009&text=STOP").statusCode());
    }

    @Test
    void deliveryReportWorksWithTheTokenAndNoLogin() throws Exception {
        HttpResponse<String> r = postForm("/sms/delivery?token=testtoken",
                "id=ATXid_unknown&status=Success&phoneNumber=%2B254722000009");
        assertEquals(200, r.statusCode());
    }

    @Test
    void adminPagesRedirectToLogin() throws Exception {
        HttpResponse<String> r = get("/admin");
        assertEquals(302, r.statusCode());
        assertTrue(r.headers().firstValue("Location").orElse("").contains("/login"));
    }

    @Test
    void unknownUrlsAlsoRequireLogin() throws Exception {
        HttpResponse<String> r = get("/something-nobody-built");
        assertEquals(302, r.statusCode());
    }

    @Test
    void loginPageIsReachable() throws Exception {
        assertEquals(200, get("/login").statusCode());
    }
}
