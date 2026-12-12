package com.ranen.ranen.notifications;

import com.ranen.ranen.calendar.CalendarService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@TestPropertySource(properties = "sms.provider=console")
class ReviewGateTest {

    @Autowired AdviceRepository repository;
    @Autowired CalendarService calendar;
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
        jdbc.sql("DELETE FROM sms_log").update();
        jdbc.sql("DELETE FROM harvests").update();
        jdbc.sql("DELETE FROM crop_plots").update();
        jdbc.sql("DELETE FROM farmers").update();
        jdbc.sql("DELETE FROM advice_messages WHERE language = 'luo'").update();
    }

    @Test
    void anUnapprovedTranslationNeverReachesAFarmer() {
        int templateId = jdbc.sql("SELECT template_id FROM calendar_templates "
                        + "WHERE crop = 'Cassava' AND milestone = 'First Weeding'")
                .query(Integer.class).single();
        String english = jdbc.sql("SELECT message FROM advice_messages WHERE template_id = :t AND language = 'en'")
                .param("t", templateId).query(String.class).single();

        jdbc.sql("INSERT INTO farmers (phone_number, language) VALUES ('+254733000001', 'luo')").update();
        jdbc.sql("INSERT INTO crop_plots (phone_number, crop, planted_date) "
                + "VALUES ('+254733000001', 'Cassava', CURRENT_DATE - 35)").update();
        calendar.saveMessage(templateId, "luo", "Dholuo draft text");

        // Not approved yet: the farmer gets the English message.
        List<DueAdvice> due = repository.findDue();
        assertEquals(1, due.size());
        assertEquals(english, due.get(0).message());

        // Approved: now the farmer gets the Dholuo message.
        calendar.setReviewed(templateId, "luo", true, "tester");
        assertEquals("Dholuo draft text", repository.findDue().get(0).message());

        // Approval removed: back to English.
        calendar.setReviewed(templateId, "luo", false, "tester");
        assertEquals(english, repository.findDue().get(0).message());
    }
}
