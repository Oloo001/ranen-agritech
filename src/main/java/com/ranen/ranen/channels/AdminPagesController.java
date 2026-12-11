package com.ranen.ranen.channels;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.security.Principal;

@Controller
public class AdminPagesController {

    @GetMapping("/admin")
    public String home(Principal principal, Model model) {
        model.addAttribute("user", principal.getName());
        return "admin/home";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }
}
