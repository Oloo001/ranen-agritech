package com.ranen.ranen.channels;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@TestPropertySource(properties = "sms.provider=console")
class UssdControllerTest {

    private static final String PHONE = "+254722000001";

    @Autowired UssdController controller;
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
        // Safety net: these tests delete every row, so they must never run against the real database.
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        assertEquals("ranen_test", db, "Refusing to run: tests must use the ranen_test database");

        jdbc.sql("DELETE FROM harvests").update();
        jdbc.sql("DELETE FROM crop_plots").update();
        jdbc.sql("DELETE FROM farmers").update();
    }

    private int count(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }

    // Every reply must be a valid USSD message and short enough for one phone screen.
    private String call(String phone, String text) {
        String reply = controller.handle(phone, text);
        assertTrue(reply.startsWith("CON ") || reply.startsWith("END "), "bad prefix: " + reply);
        assertTrue(reply.length() <= 182, "reply too long (" + reply.length() + "): " + reply);
        return reply;
    }

    @Test
    void mainMenuListsAllOptions() {
        String reply = call(PHONE, "");
        assertTrue(reply.startsWith("CON "));
        assertTrue(reply.contains("Register new plot"));
        assertTrue(reply.contains("Log harvest"));
        assertTrue(reply.contains("SMS alerts"));
    }

    @Test
    void invalidOrForeignNumbersAreRefusedAndStoreNothing() {
        String refusal = "END Sorry, this service works with Kenyan mobile numbers only.";
        assertEquals(refusal, call("abc", ""));
        assertEquals(refusal, call("+255711000111", ""));
        assertEquals(0, count("SELECT COUNT(*) FROM farmers"));
    }

    @Test
    void registeringAPlotCreatesPlotAndConsent() {
        assertTrue(call(PHONE, "1*1*1").contains("registered"));
        assertEquals(1, count("SELECT COUNT(*) FROM crop_plots WHERE phone_number = '+254722000001'"));
        assertEquals(1, count(
                "SELECT COUNT(*) FROM farmers WHERE phone_number = '+254722000001' AND consent_at IS NOT NULL"));
    }

    @Test
    void differentPhoneFormatsAreTheSameFarmer() {
        call("0722000001", "1*1*1");
        String a = call("+254722000001", "2");
        String b = call("254722000001", "2");
        String c = call("0722 000 001", "2");
        assertEquals(a, b);
        assertEquals(a, c);
        assertTrue(a.contains("Cassava"));
        assertEquals(1, count("SELECT COUNT(DISTINCT phone_number) FROM crop_plots"));
    }

    @Test
    void languageChoiceIsSaved() {
        call(PHONE, "4*2");
        assertEquals(1, count(
                "SELECT COUNT(*) FROM farmers WHERE phone_number = '+254722000001' AND language = 'sw'"));
        assertTrue(call(PHONE, "4*9").contains("Invalid"));
    }

    @Test
    void harvestNeedsConfirmationAndCanBeCancelled() {
        call(PHONE, "1*1*1");

        assertTrue(call(PHONE, "5*1*250").startsWith("CON Record 250 kg of Cassava"));
        assertEquals(0, count("SELECT COUNT(*) FROM harvests"));

        assertTrue(call(PHONE, "5*1*250*2").contains("Cancelled"));
        assertEquals(0, count("SELECT COUNT(*) FROM harvests"));
        assertEquals(1, count("SELECT COUNT(*) FROM crop_plots WHERE status = 'active'"));

        assertTrue(call(PHONE, "5*1*250*1").contains("recorded"));
        assertEquals(1, count("SELECT COUNT(*) FROM harvests WHERE quantity_kg = 250"));
        assertEquals(1, count("SELECT COUNT(*) FROM crop_plots WHERE status = 'harvested'"));

        assertTrue(call(PHONE, "2").contains("no plots"));
        assertTrue(call(PHONE, "5").contains("no active plots"));
    }

    @Test
    void badHarvestInputIsRejectedAndSavesNothing() {
        call(PHONE, "1*1*1");
        assertTrue(call(PHONE, "5*1*abc").contains("Invalid amount"));
        assertTrue(call(PHONE, "5*1*0").contains("Invalid amount"));
        assertTrue(call(PHONE, "5*9*10").contains("Invalid choice"));
        assertTrue(call(PHONE, "5*1*250*7").contains("Invalid choice"));
        assertTrue(call(PHONE, "9").contains("Invalid choice"));
        assertEquals(0, count("SELECT COUNT(*) FROM harvests"));
    }

    @Test
    void farmerCanTurnAlertsOffAndBackOn() {
        call(PHONE, "1*1*1");
        assertTrue(call(PHONE, "6").contains("alerts are ON"));

        call(PHONE, "6*2");
        assertEquals(1, count(
                "SELECT COUNT(*) FROM farmers WHERE phone_number = '+254722000001' AND sms_opt_out = TRUE"));
        assertTrue(call(PHONE, "6").contains("alerts are OFF"));

        call(PHONE, "6*1");
        assertEquals(1, count(
                "SELECT COUNT(*) FROM farmers WHERE phone_number = '+254722000001' AND sms_opt_out = FALSE"));
    }

    @Test
    void registeringAnotherPlotNeverUndoesAnOptOut() {
        call(PHONE, "1*1*1");
        call(PHONE, "6*2");
        call(PHONE, "1*2*1");
        assertEquals(1, count(
                "SELECT COUNT(*) FROM farmers WHERE phone_number = '+254722000001' AND sms_opt_out = TRUE"));
    }
}
