package com.example.notification_service.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Kept for the external uptime monitor. Orchestrators should use /actuator/health instead. */
@RestController
public class PingController {

    @GetMapping("/ping")
    public String ping() {
        return "Notification service is up!";
    }
}
