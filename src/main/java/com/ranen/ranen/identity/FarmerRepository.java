package com.ranen.ranen.identity;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class FarmerRepository {

    private final JdbcClient jdbc;

    public FarmerRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // Called when a farmer registers a plot over USSD. Never undoes an opt-out.
    public void registerConsent(String phone) {
        jdbc.sql("""
                INSERT INTO farmers (phone_number, consent_at) VALUES (:phone, now())
                ON CONFLICT (phone_number)
                DO UPDATE SET consent_at = COALESCE(farmers.consent_at, now())
                """)
                .param("phone", phone)
                .update();
    }

    // Works even if we've never seen this number: a STOP always sticks.
    public void optOut(String phone) {
        jdbc.sql("""
                INSERT INTO farmers (phone_number, sms_opt_out, opted_out_at)
                VALUES (:phone, TRUE, now())
                ON CONFLICT (phone_number)
                DO UPDATE SET sms_opt_out = TRUE, opted_out_at = now()
                """)
                .param("phone", phone)
                .update();
    }

    public void setLanguage(String phone, String language) {
        jdbc.sql("""
                INSERT INTO farmers (phone_number, language) VALUES (:phone, :lang)
                ON CONFLICT (phone_number) DO UPDATE SET language = :lang
                """)
                .param("phone", phone)
                .param("lang", language)
                .update();
    }

    public boolean isOptedOut(String phone) {
        return jdbc.sql("SELECT sms_opt_out FROM farmers WHERE phone_number = :phone")
                .param("phone", phone)
                .query(Boolean.class)
                .optional()
                .orElse(false);
    }

    // Re-consent: only ever called because the farmer chose it on their own phone.
    public void optIn(String phone) {
        jdbc.sql("""
                INSERT INTO farmers (phone_number, sms_opt_out, consent_at)
                VALUES (:phone, FALSE, now())
                ON CONFLICT (phone_number)
                DO UPDATE SET sms_opt_out = FALSE, consent_at = now()
                """)
                .param("phone", phone)
                .update();
    }

    public int countFarmers() {
        return jdbc.sql("SELECT COUNT(*) FROM farmers").query(Integer.class).single();
    }

    public int countOptedOut() {
        return jdbc.sql("SELECT COUNT(*) FROM farmers WHERE sms_opt_out").query(Integer.class).single();
    }
}
