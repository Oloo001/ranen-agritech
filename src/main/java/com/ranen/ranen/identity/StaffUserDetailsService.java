package com.ranen.ranen.identity;

import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class StaffUserDetailsService implements UserDetailsService {

    private final StaffUserRepository repository;

    public StaffUserDetailsService(StaffUserRepository repository) {
        this.repository = repository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String name = StaffAccounts.normalize(username);
        StaffUserRepository.Login login = repository.findLogin(name)
                .orElseThrow(() -> new UsernameNotFoundException("unknown user"));
        return User.withUsername(login.username())
                .password(login.passwordHash())
                .roles(login.role())          // becomes ROLE_ADMIN or ROLE_REVIEWER
                .disabled(!login.enabled())
                .build();
    }
}
