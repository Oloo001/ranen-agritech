package com.ranen.ranen.calendar;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@TestPropertySource(properties = "sms.provider=console")
class AdviceMessagesTest {

    @Autowired CalendarService calendar;
    @Autowired JdbcClient jdbc;

    private int templateId;

    @BeforeEach
    void setUp() {
        clean();
        templateId = jdbc.sql("SELECT MIN(template_id) FROM calendar_templates")
                .query(Integer.class).single();
    }

    @AfterEach
    void tearDown() {
        clean();
    }

    private void clean() {
        String db = jdbc.sql("SELECT current_database()").query(String.class).single();
        assertEquals("ranen_test", db, "Refusing to run: tests must use the ranen_test database");
        jdbc.sql("DELETE FROM advice_messages WHERE language = 'luo'").update();
    }

    private AdviceMessage luo() {
        return calendar.listMessages().stream()
                .filter(m -> m.templateId() == templateId && m.language().equals("luo"))
                .findFirst().orElseThrow();
    }

    @Test
    void aMissingTranslationShowsAsMissing() {
        assertFalse(luo().exists());
        assertEquals("missing", luo().status());
    }

    @Test
    void aNewTranslationStartsUnapproved() {
        assertTrue(calendar.saveMessage(templateId, "luo", "draft one"));
        assertTrue(luo().exists());
        assertFalse(luo().reviewed());
        assertEquals("needs review", luo().status());
    }

    @Test
    void approvalRecordsWhoApprovedAndEditingRemovesIt() {
        calendar.saveMessage(templateId, "luo", "draft one");
        assertTrue(calendar.setReviewed(templateId, "luo", true, "officer"));
        assertTrue(luo().reviewed());
        assertEquals("officer", luo().reviewedBy());

        calendar.saveMessage(templateId, "luo", "draft two");
        assertFalse(luo().reviewed());
        assertEquals("", luo().reviewedBy());
    }

    @Test
    void savingTheSameTextKeepsTheApproval() {
        calendar.saveMessage(templateId, "luo", "draft one");
        calendar.setReviewed(templateId, "luo", true, "officer");
        calendar.saveMessage(templateId, "luo", "draft one");
        assertTrue(luo().reviewed());
    }

    @Test
    void badInputIsRejected() {
        assertFalse(calendar.saveMessage(-1, "luo", "x"));
        assertFalse(calendar.saveMessage(templateId, "fr", "x"));
        assertFalse(calendar.setReviewed(templateId, "luo", true, "officer"));   // nothing to approve yet
    }
}