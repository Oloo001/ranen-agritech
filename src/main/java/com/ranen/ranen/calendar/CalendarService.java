package com.ranen.ranen.calendar;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

@Service
public class CalendarService {

    private static final RowMapper<Milestone> TO_MILESTONE = (rs, rowNum) -> new Milestone(
            rs.getString("milestone"),
            rs.getString("advice"),
            rs.getInt("dap_start"),
            rs.getInt("dap_end"));

    private final JdbcClient jdbc;

    public CalendarService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // The milestone whose window contains today, if any.
    public Optional<Milestone> currentMilestone(String crop, long dap) {
        return jdbc.sql("""
                SELECT milestone, advice, dap_start, dap_end
                FROM calendar_templates
                WHERE crop = :crop AND :dap BETWEEN dap_start AND dap_end
                LIMIT 1
                """)
                .param("crop", crop)
                .param("dap", (int) dap)
                .query(TO_MILESTONE)
                .optional();
    }

    // The soonest milestone that hasn't started yet, if any.
    public Optional<Milestone> nextMilestone(String crop, long dap) {
        return jdbc.sql("""
                SELECT milestone, advice, dap_start, dap_end
                FROM calendar_templates
                WHERE crop = :crop AND dap_start > :dap
                ORDER BY dap_start
                LIMIT 1
                """)
                .param("crop", crop)
                .param("dap", (int) dap)
                .query(TO_MILESTONE)
                .optional();
    }

    // Every template in every language, including the ones nobody has written yet.
    public List<AdviceMessage> listMessages() {
        return jdbc.sql("""
                SELECT t.template_id, l.language, t.crop, t.milestone,
                       COALESCE(m.message, '')     AS message,
                       COALESCE(m.reviewed, FALSE) AS reviewed,
                       (m.template_id IS NOT NULL) AS exists_row,
                       COALESCE(m.reviewed_by, '') AS reviewed_by
                FROM calendar_templates t
                CROSS JOIN (VALUES ('en'), ('sw'), ('luo')) AS l(language)
                LEFT JOIN advice_messages m
                       ON m.template_id = t.template_id AND m.language = l.language
                ORDER BY t.crop, t.dap_start, t.template_id,
                         CASE l.language WHEN 'en' THEN 0 WHEN 'sw' THEN 1 ELSE 2 END
                """)
                .query((rs, rowNum) -> new AdviceMessage(
                        rs.getInt("template_id"),
                        rs.getString("language"),
                        rs.getString("crop"),
                        rs.getString("milestone"),
                        rs.getString("message"),
                        rs.getBoolean("reviewed"),
                        rs.getBoolean("exists_row"),
                        rs.getString("reviewed_by")))
                .list();
    }

    // Create or edit a message. Changed text loses its approval; identical text keeps it.
    public boolean saveMessage(int templateId, String language, String message) {
        try {
            jdbc.sql("""
                    INSERT INTO advice_messages (template_id, language, message, reviewed)
                    VALUES (:template, :lang, :msg, FALSE)
                    ON CONFLICT (template_id, language) DO UPDATE SET
                        message     = :msg,
                        reviewed    = (advice_messages.reviewed AND advice_messages.message = :msg),
                        reviewed_by = CASE WHEN advice_messages.message = :msg THEN advice_messages.reviewed_by END,
                        reviewed_at = CASE WHEN advice_messages.message = :msg THEN advice_messages.reviewed_at END
                    """)
                    .param("template", templateId)
                    .param("lang", language)
                    .param("msg", message)
                    .update();
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;   // unknown template or language
        }
    }

    // Approve or un-approve. Records who and when. Returns false if that message doesn't exist.
    public boolean setReviewed(int templateId, String language, boolean reviewed, String by) {
        return jdbc.sql("""
                UPDATE advice_messages
                SET reviewed    = :reviewed,
                    reviewed_by = CASE WHEN :reviewed THEN CAST(:by AS text) END,
                    reviewed_at = CASE WHEN :reviewed THEN now() END
                WHERE template_id = :template AND language = :lang
                """)
                .param("reviewed", reviewed)
                .param("by", by)
                .param("template", templateId)
                .param("lang", language)
                .update() == 1;
    }
}
