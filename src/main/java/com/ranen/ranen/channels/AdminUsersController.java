package com.ranen.ranen.channels;

import com.ranen.ranen.identity.StaffAccounts;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.util.Optional;

@Controller
public class AdminUsersController {

    private final StaffAccounts accounts;

    public AdminUsersController(StaffAccounts accounts) {
        this.accounts = accounts;
    }

    private String done(Optional<String> error, String success, RedirectAttributes redirect, String to) {
        error.ifPresentOrElse(e -> redirect.addFlashAttribute("error", e),
                () -> redirect.addFlashAttribute("message", success));
        return "redirect:" + to;
    }

    // ---- ADMIN only (see SecurityConfig) ----

    @GetMapping("/admin/users")
    public String list(Model model, Principal principal) {
        model.addAttribute("users", accounts.list());
        model.addAttribute("me", principal.getName());
        return "admin/users";
    }

    @PostMapping("/admin/users/create")
    public String create(@RequestParam String username, @RequestParam String password,
                         @RequestParam String role, RedirectAttributes redirect) {
        return done(accounts.create(username, password, role), "Account created.", redirect, "/admin/users");
    }

    @PostMapping("/admin/users/enabled")
    public String setEnabled(@RequestParam String username, @RequestParam boolean enabled,
                             Principal principal, RedirectAttributes redirect) {
        return done(accounts.setEnabled(principal.getName(), username, enabled),
                "Account updated.", redirect, "/admin/users");
    }

    @PostMapping("/admin/users/password")
    public String resetPassword(@RequestParam String username, @RequestParam String newPassword,
                                RedirectAttributes redirect) {
        return done(accounts.resetPassword(username, newPassword), "Password set.", redirect, "/admin/users");
    }

    // ---- any signed-in staff member ----

    @GetMapping("/admin/password")
    public String passwordForm() {
        return "admin/password";
    }

    @PostMapping("/admin/password")
    public String changePassword(@RequestParam String current, @RequestParam String newPassword,
                                 Principal principal, RedirectAttributes redirect) {
        return done(accounts.changeOwnPassword(principal.getName(), current, newPassword),
                "Your password was changed.", redirect, "/admin/password");
    }
}
