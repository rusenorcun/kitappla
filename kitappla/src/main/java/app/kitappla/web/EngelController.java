package app.kitappla.web;

import app.kitappla.domain.ReportKind;
import app.kitappla.security.AppUserDetails;
import app.kitappla.service.EngelService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Üye engelleme ve engellenenler listesi. */
@Controller
public class EngelController {

    private final EngelService engeller;

    public EngelController(EngelService engeller) {
        this.engeller = engeller;
    }

    @GetMapping("/engellenenler")
    public String liste(@AuthenticationPrincipal AppUserDetails principal, Model model) {
        model.addAttribute("engeller", engeller.engellediklerim(principal.getUser()));
        return "engellenenler";
    }

    @PostMapping("/engelle/{kind}/{refId}")
    public String engelle(@AuthenticationPrincipal AppUserDetails principal,
                          @PathVariable String kind, @PathVariable Long refId,
                          @RequestParam(required = false) String geri, RedirectAttributes ra) {
        try {
            var e = engeller.engelle(principal.getUser(), ReportKind.of(kind), refId);
            ra.addFlashAttribute("basari", e.getBlocked().getName() + " engellendi. Engeli buradan kaldırabilirsin.");
            return "redirect:/engellenenler";
        } catch (IllegalArgumentException | IllegalStateException ex) {
            ra.addFlashAttribute("hata", ex.getMessage());
            return "redirect:" + ReportController.icAdres(geri);
        }
    }

    @PostMapping("/engellenenler/{id}/kaldir")
    public String kaldir(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         RedirectAttributes ra) {
        try {
            engeller.kaldir(principal.getUser(), id);
            ra.addFlashAttribute("basari", "Engel kaldırıldı.");
        } catch (IllegalStateException ex) {
            ra.addFlashAttribute("hata", ex.getMessage());
        }
        return "redirect:/engellenenler";
    }
}
