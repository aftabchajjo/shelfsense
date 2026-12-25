package com.expirytrack.controller;

import com.expirytrack.model.ShopNote;
import com.expirytrack.repo.ShopNoteRepository;
import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Controller
public class NoteController {
    private static final DateTimeFormatter NICE_DATE = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd MMM");
    private final ShopNoteRepository notes;

    public NoteController(ShopNoteRepository notes) {
        this.notes = notes;
    }

    @GetMapping("/notes")
    public String page(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                       @RequestParam(defaultValue = "all") String scope,
                       HttpSession session, Model model) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";

        LocalDate today = LocalDate.now();
        List<ShopNote> all = notes.findByUserIdOrderByDoneAscNoteDateAscIdDesc(uid);
        List<ShopNote> shown;
        if (date != null) {
            shown = all.stream().filter(n -> date.equals(n.getNoteDate())).toList();
            scope = "date";
        } else {
            shown = switch (scope) {
                case "today" -> all.stream().filter(n -> today.equals(n.getNoteDate())).toList();
                case "upcoming" -> all.stream().filter(n -> n.getNoteDate() != null && n.getNoteDate().isAfter(today)).toList();
                default -> all;
            };
        }

        // Group note counts by date so days with notes are highlighted for the user
        Map<LocalDate, Long> byDate = new LinkedHashMap<>();
        all.stream().filter(n -> n.getNoteDate() != null)
                .sorted((a, b) -> a.getNoteDate().compareTo(b.getNoteDate()))
                .forEach(n -> byDate.merge(n.getNoteDate(), 1L, Long::sum));
        List<Map<String, Object>> markedDates = byDate.entrySet().stream().map(e -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("iso", e.getKey().toString());
            m.put("label", e.getKey().equals(today) ? "Today (" + e.getKey().format(SHORT_DATE) + ")" : e.getKey().format(SHORT_DATE));
            m.put("count", e.getValue());
            m.put("selected", e.getKey().equals(date));
            return m;
        }).toList();

        long doneCount = all.stream().filter(ShopNote::isDone).count();
        model.addAttribute("notes", shown);
        model.addAttribute("markedDates", markedDates);
        model.addAttribute("today", today);
        model.addAttribute("todayLabel", today.format(NICE_DATE));
        model.addAttribute("selectedDate", date != null ? date : today);
        model.addAttribute("filterDate", date);
        model.addAttribute("scope", scope);
        model.addAttribute("doneCount", doneCount);
        model.addAttribute("allCount", all.size());
        return "notes";
    }

    @PostMapping("/notes/add")
    public String add(@RequestParam String title,
                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate noteDate,
                      @RequestParam(defaultValue = "FUTURE") String noteType,
                      @RequestParam(defaultValue = "all") String scope,
                      HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        if (title == null || title.isBlank()) {
            ra.addFlashAttribute("error", "Please enter a note or item.");
        } else {
            LocalDate d = noteDate != null ? noteDate : LocalDate.now();
            String type = List.of("FUTURE", "RECEIVED", "TASK").contains(noteType) ? noteType : "FUTURE";
            notes.save(new ShopNote(uid, d, title.trim(), type));
            ra.addFlashAttribute("success", "Note added for " + d.format(NICE_DATE) + ".");
        }
        if ("date".equals(scope) && noteDate != null) ra.addAttribute("date", noteDate);
        else if (!"all".equals(scope)) ra.addAttribute("scope", scope);
        return "redirect:/notes";
    }

    @PostMapping("/notes/toggle/{id}")
    public String toggle(@PathVariable Long id,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate filterDate,
                         @RequestParam(defaultValue = "all") String scope,
                         HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        notes.findByIdAndUserId(id, uid).ifPresent(n -> {
            n.setDone(!n.isDone());
            notes.save(n);
        });
        if (filterDate != null) ra.addAttribute("date", filterDate);
        else if (!"all".equals(scope)) ra.addAttribute("scope", scope);
        return "redirect:/notes";
    }

    @PostMapping("/notes/delete/{id}")
    public String delete(@PathVariable Long id,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate filterDate,
                         @RequestParam(defaultValue = "all") String scope,
                         HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        notes.findByIdAndUserId(id, uid).ifPresent(notes::delete);
        if (filterDate != null) ra.addAttribute("date", filterDate);
        else if (!"all".equals(scope)) ra.addAttribute("scope", scope);
        return "redirect:/notes";
    }

    @PostMapping("/notes/clear-done")
    @Transactional
    public String clearDone(HttpSession session, RedirectAttributes ra) {
        Long uid = (Long) session.getAttribute("userId");
        if (uid == null) return "redirect:/login";
        notes.deleteByUserIdAndDoneTrue(uid);
        ra.addFlashAttribute("success", "Completed notes cleared.");
        return "redirect:/notes";
    }
}
