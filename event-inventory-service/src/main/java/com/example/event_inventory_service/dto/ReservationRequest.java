package com.example.event_inventory_service.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ReservationRequest(@NotNull Long eventId, @NotNull @Min(1) Integer quantity) {
}
