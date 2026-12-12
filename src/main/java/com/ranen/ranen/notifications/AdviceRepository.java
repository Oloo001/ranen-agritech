package com.ranen.ranen.notifications;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.time.LocalDate;

import java.util.List;

@Service
public class AdviceRepository {

    private final JdbcClient jdbc;

    public AdviceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // Plots whose milestone window is open today and haven't been messaged yet.
    public List<DueAdvice> findDue() {
        return jdbc.sql("""
                SELECT p.plot_id, t.template_id, p.phone_number,
                       COALESCE(loc.message, en.message,
                                'Hello, ' || t.crop || ' - ' || t.milestone || ': ' || t.advice) AS message
                FROM crop_plots p
                JOIN calendar_templates t ON t.crop = p.crop
                LEFT JOIN farmers f ON f.phone_number = p.phone_number
                LEFT JOIN advice_messages loc
                       ON loc.template_id = t.template_id
                      AND loc.language = COALESCE(f.language, 'en')
                      AND loc.reviewed = TRUE
                LEFT JOIN advice_messages en
                       ON en.template_id = t.template_id AND en.language = 'en'
                WHERE ((now() AT TIME ZONE 'Africa/Nairobi')::date - p.planted_date)
                          BETWEEN t.dap_start AND t.dap_end
                            AND p.status = 'active'
                  AND COALESCE(f.sms_opt_out, FALSE) = FALSE
                  AND NOT EXISTS (
                      SELECT 1 FROM sms_log s
                      WHERE s.plot_id = p.plot_id AND s.template_id = t.template_id)
                """)
                .query((rs, rowNum) -> new DueAdvice(
                        rs.getInt("plot_id"),
                        rs.getInt("template_id"),
                        rs.getString("phone_number"),
                        rs.getString("message")))
                .list();
    }

    // Try to record "I am sending this". Returns true only for the caller that wins.
    public boolean claim(int plotId, int templateId) {
        int rows = jdbc.sql("""
                INSERT INTO sms_log (plot_id, template_id, status)
                VALUES (:plot, :template, 'pending')
                ON CONFLICT (plot_id, template_id) DO NOTHING
                """)
                .param("plot", plotId)
                .param("template", templateId)
                .update();
        return rows == 1;
    }

    // Claim a whole group in ONE statement, rows in a fixed order. Whoever gets the first row
    // holds the rest, so two runs can't split one farmer's group between them.
    // Returns only the items this caller actually won.
    public List<DueAdvice> claimAll(List<DueAdvice> group) {
        List<DueAdvice> sorted = new ArrayList<>(group);
        sorted.sort(Comparator.comparingInt(DueAdvice::plotId).thenComparingInt(DueAdvice::templateId));

        StringBuilder sql = new StringBuilder("INSERT INTO sms_log (plot_id, template_id, status) VALUES ");
        for (int i = 0; i < sorted.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("(:p").append(i).append(", :t").append(i).append(", 'pending')");
        }
        sql.append(" ON CONFLICT (plot_id, template_id) DO NOTHING RETURNING plot_id, template_id");

        JdbcClient.StatementSpec spec = jdbc.sql(sql.toString());
        for (int i = 0; i < sorted.size(); i++) {
            spec = spec.param("p" + i, sorted.get(i).plotId())
                    .param("t" + i, sorted.get(i).templateId());
        }
        Set<String> won = new HashSet<>(spec
                .query((rs, rowNum) -> rs.getInt("plot_id") + ":" + rs.getInt("template_id"))
                .list());

        List<DueAdvice> mine = new ArrayList<>();
        for (DueAdvice a : sorted) {
            if (won.contains(a.plotId() + ":" + a.templateId())) {
                mine.add(a);
            }
        }
        return mine;
    }

    // Confirm the send and keep the provider's receipt, cost and message parts.
    public void markSent(int plotId, int templateId, SendReceipt receipt) {
        jdbc.sql("""
                UPDATE sms_log
                SET status = 'sent', provider_ref = :ref, cost = :cost, parts = :parts
                WHERE plot_id = :plot AND template_id = :template
                """)
                .param("ref", receipt.providerRef())
                .param("cost", receipt.cost(), java.sql.Types.NUMERIC)
                .param("parts", receipt.parts(), java.sql.Types.INTEGER)
                .param("plot", plotId)
                .param("template", templateId)
                .update();
    }

    // A delivery report from the SMS provider. Returns how many log rows matched the message id.
    // Reports can arrive twice or out of order, so a final 'Success' is never overwritten.
    public int recordDelivery(String providerRef, String status, String failureReason, String networkCode) {
        return jdbc.sql("""
                UPDATE sms_log
                SET delivery_status = :status,
                    failure_reason = NULLIF(:reason, ''),
                    network_code = NULLIF(:network, ''),
                    delivery_updated_at = now()
                WHERE provider_ref = :ref
                  AND (COALESCE(delivery_status, '') <> 'Success' OR :status = 'Success')
                """)
                .param("status", status)
                .param("reason", failureReason)
                .param("network", networkCode)
                .param("ref", providerRef)
                .update();
    }

    // Crash recovery: forget claims that have been 'pending' too long so they can be retried.
    public int requeueStale(int olderThanMinutes) {
        return jdbc.sql("""
                DELETE FROM sms_log
                WHERE status = 'pending'
                  AND sent_at < now() - (:minutes * interval '1 minute')
                """)
                .param("minutes", olderThanMinutes)
                .update();
    }

    // Undo a claim if sending failed, so tomorrow's run can retry.
    public void release(int plotId, int templateId) {
        jdbc.sql("DELETE FROM sms_log WHERE plot_id = :plot AND template_id = :template")
                .param("plot", plotId)
                .param("template", templateId)
                .update();
    }

    public List<DailySpend> dailySpend(int days) {
        return jdbc.sql("""
                SELECT (sent_at AT TIME ZONE 'Africa/Nairobi')::date AS day,
                       COUNT(DISTINCT provider_ref)  AS sms_sent,
                       COUNT(*)                      AS plot_notices,
                       COALESCE(SUM(parts), 0)       AS parts,
                       COALESCE(SUM(cost), 0)        AS cost
                FROM sms_log
                WHERE status = 'sent' AND sent_at >= now() - (:days * interval '1 day')
                GROUP BY 1
                ORDER BY 1 DESC
                """)
                .param("days", days)
                .query((rs, rowNum) -> new DailySpend(
                        rs.getObject("day", LocalDate.class),
                        rs.getInt("sms_sent"),
                        rs.getInt("plot_notices"),
                        rs.getLong("parts"),
                        rs.getBigDecimal("cost")))
                .list();
    }

    public List<DeliveryCount> deliverySummary(int days) {
        return jdbc.sql("""
                SELECT COALESCE(delivery_status, '(no report yet)') AS status,
                       COUNT(DISTINCT provider_ref) AS sms
                FROM sms_log
                WHERE status = 'sent' AND sent_at >= now() - (:days * interval '1 day')
                GROUP BY 1
                ORDER BY 2 DESC
                """)
                .param("days", days)
                .query((rs, rowNum) -> new DeliveryCount(rs.getString("status"), rs.getInt("sms")))
                .list();
    }

    // Claims that never finished: more than a few minutes means a crash or a stuck send.
    public int pendingCount() {
        return jdbc.sql("SELECT COUNT(*) FROM sms_log WHERE status = 'pending'")
                .query(Integer.class).single();
    }
}
