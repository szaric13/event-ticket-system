package com.example.booking_service.controller;

import com.example.booking_service.dto.BookingResponse;
import com.example.booking_service.dto.CreateBookingRequest;
import com.example.booking_service.service.BookingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.CurrentSecurityContext;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/bookings")
@SecurityRequirement(name = "bearer")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @Operation(summary = "Hold tickets", description = "Repeating a request with the same Idempotency-Key returns "
            + "the original booking instead of holding more tickets.")
    @PostMapping
    public BookingResponse create(
            @Parameter(hidden = true) @CurrentSecurityContext(expression = "authentication.name") String userId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = 64) String idempotencyKey,
            @Valid @RequestBody CreateBookingRequest request) {
        return BookingResponse.from(
                bookingService.create(userId, idempotencyKey, request.eventId(), request.ticketCount()));
    }

    @Operation(summary = "List your bookings, newest first")
    @GetMapping
    public List<BookingResponse> list(
            @Parameter(hidden = true) @CurrentSecurityContext(expression = "authentication.name") String userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return bookingService.list(userId, page, size).stream().map(BookingResponse::from).toList();
    }

    @GetMapping("/{id}")
    public BookingResponse get(
            @Parameter(hidden = true) @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable Long id) {
        return BookingResponse.from(bookingService.get(id, userId));
    }

    @Operation(summary = "Confirm a held booking before it expires")
    @PostMapping("/{id}/confirm")
    public BookingResponse confirm(
            @Parameter(hidden = true) @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable Long id) {
        return BookingResponse.from(bookingService.confirm(id, userId));
    }

    @Operation(summary = "Cancel a held booking and return its tickets to sale")
    @PostMapping("/{id}/cancel")
    public BookingResponse cancel(
            @Parameter(hidden = true) @CurrentSecurityContext(expression = "authentication.name") String userId,
            @PathVariable Long id) {
        return BookingResponse.from(bookingService.cancel(id, userId));
    }
}
