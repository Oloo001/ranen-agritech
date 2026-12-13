package com.ranen.ranen.channels;

import com.ranen.ranen.calendar.AdviceMessage;
import com.ranen.ranen.calendar.CalendarService;
import com.ranen.ranen.farm.PlotStore;
import com.ranen.ranen.identity.FarmerRepository;
import com.ranen.ranen.notifications.AdviceRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.security.core.Authentication;

import java.security.Principal;
import java.util.List;
import java.util.Set;

@Controller
public class AdminPagesController {

    private static final Set<String> LANGUAGES = Set.of("en", "sw", "luo");
    private static final int MAX_LENGTH = 459;   // three SMS parts of 153 characters

    private final FarmerRepository farmers;
    private final PlotStore plots;
    private final AdviceRepository sms;
    private final CalendarService calendar;

    public AdminPagesController(FarmerRepository farmers, PlotStore plots,
                                AdviceRepository sms, CalendarService calendar) {
        this.farmers = farmers;
        this.plots = plots;
        this.sms = sms;
        this.calendar = calendar;
    }

    /*@GetMapping("/login")   // keep only if you use your own login.html
    public String login() {
        return "login";
    }*/

    @GetMapping("/admin")
    public String home(Principal principal, Authentication authentication, Model model) {
        model.addAttribute("user", principal.getName());
        model.addAttribute("isAdmin", authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")));
        model.addAttribute("farmerCount", farmers.countFarmers());
        model.addAttribute("optedOut", farmers.countOptedOut());
        model.addAttribute("activePlots", plots.countActive());
        model.addAttribute("pending", sms.pendingCount());
        model.addAttribute("spend", sms.dailySpend(14));
        model.addAttribute("delivery", sms.deliverySummary(14));
        return "admin/home";
    }

    @GetMapping("/admin/messages")
    public String messages(Model model) {
        List<AdviceMessage> all = calendar.listMessages();
        model.addAttribute("messages", all);
        model.addAttribute("needsReview", all.stream().filter(m -> m.exists() && !m.language().equals("en") && !m.reviewed()).count());
        model.addAttribute("missing", all.stream().filter(m -> !m.exists()).count());
        return "admin/messages";
    }

    @PostMapping("/admin/messages/save")
    public String save(@RequestParam int templateId, @RequestParam String language,
                       @RequestParam String message) {
        String text = message.strip();
        if (!LANGUAGES.contains(language) || text.isEmpty() || text.length() > MAX_LENGTH
                || !calendar.saveMessage(templateId, language, text)) {
            return "redirect:/admin/messages?error=invalid";
        }
        return "redirect:/admin/messages#t" + templateId + "-" + language;
    }

    @PostMapping("/admin/messages/review")
    public String review(@RequestParam int templateId, @RequestParam String language,
                         @RequestParam boolean approve, Principal principal) {
        if (LANGUAGES.contains(language)) {
            calendar.setReviewed(templateId, language, approve, principal.getName());
        }
        return "redirect:/admin/messages#t" + templateId + "-" + language;
    }
}
