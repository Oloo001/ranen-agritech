package com.ranen.ranen.identity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class StaffBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(StaffBootstrap.class);

    private final StaffAccounts accounts;
    private final StaffUserRepository repository;
    private final String username;
    private final String password;

    public StaffBootstrap(StaffAccounts accounts, StaffUserRepository repository,
                          @Value("${admin.username:admin}") String username,
                          @Value("${admin.password:}") String password) {
        this.accounts = accounts;
        this.repository = repository;
        this.username = username;
        this.password = password;
    }

    // Runs at startup. Does nothing unless the table is empty and a password is configured.
    @Override
    public void run(ApplicationArguments args) {
        if (password.isBlank() || repository.count() > 0) {
            return;
        }
        accounts.create(username, password, "ADMIN").ifPresentOrElse(
                problem -> log.warn("Could not create the first admin account: {}", problem),
                () -> log.info("Created first admin account '{}'", StaffAccounts.normalize(username)));
    }
}
