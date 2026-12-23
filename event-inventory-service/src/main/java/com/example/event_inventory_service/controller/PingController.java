package com.example.event_inventory_service.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Kept for the external uptime monitor. Orchestrators should use /actuator/health instead. */
@Hidden
@RestController
public class PingController {

    @GetMapping("/ping")
    public String ping() {
        return "Event-Inventory is up!";
    }
}
