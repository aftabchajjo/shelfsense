package com.expirytrack.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

// Simple pages that anyone can open, even without logging in
@Controller
public class PageController {

    @GetMapping("/about")
    public String about() { return "about"; }
}
