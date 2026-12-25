package com.expirytrack.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

// Simple pages and lightweight health endpoint
@Controller
public class PageController {

    @GetMapping("/about")
    public String about() { return "about"; }

    // Lightweight endpoint for UptimeRobot / cron-job.org (does not hit the database)
    @GetMapping("/health")
    @ResponseBody
    public String health() { return "ok"; }
}
