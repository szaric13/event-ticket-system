package com.example.event_inventory_service.dto;

import com.example.event_inventory_service.model.Event;

import java.time.LocalDateTime;

public record EventResponse(
        Long id,
        String name,
        String description,
        LocalDateTime eventDate,
        int capacity,
        int availableTickets) {

    public static EventResponse from(Event event) {
        return new EventResponse(event.getId(), event.getName(), event.getDescription(), event.getEventDate(),
                event.getCapacity(), event.getAvailable());
    }
}
