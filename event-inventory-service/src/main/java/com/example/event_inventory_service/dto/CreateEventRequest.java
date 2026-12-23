package com.example.event_inventory_service.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record CreateEventRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 255) String description,
        @Future LocalDateTime eventDate,
        @NotNull @Min(1) @Max(1_000_000) Integer capacity) {
}
