package com.example.event_inventory_service.service;

import com.example.event_inventory_service.error.DomainException;
import com.example.event_inventory_service.service.AvailabilityGate.Result;
import com.example.event_inventory_service.service.ReservationLedger.Reservation;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class ReservationService {

    private static final Logger log = LoggerFactory.getLogger(ReservationService.class);

    private final AvailabilityGate gate;
    private final ReservationLedger ledger;
    private final MeterRegistry metrics;

    public ReservationService(AvailabilityGate gate, ReservationLedger ledger, MeterRegistry metrics) {
        this.gate = gate;
        this.ledger = ledger;
        this.metrics = metrics;
    }

    /** Holds tickets. Repeating a call with the same arguments succeeds without holding more. */
    public void reserve(UUID id, Long eventId, int quantity) {
        // A retry must succeed even if the event has sold out since, so look before asking the gate.
        Optional<Reservation> existing = ledger.find(id);
        if (existing.isPresent()) {
            acceptRepeat(existing.get(), eventId, quantity);
            return;
        }

        Result gateResult = gate.tryAcquire(eventId, quantity,
                () -> ledger.available(eventId).orElseThrow(() -> DomainException.eventNotFound(eventId)));
        if (gateResult == Result.SOLD_OUT) {
            count("sold_out_at_gate");
            throw DomainException.soldOut(eventId);
        }

        boolean held = false;
        try {
            held = ledger.hold(id, eventId, quantity);
        } catch (DomainException e) {
            count("refused_by_ledger");
            throw e;
        } finally {
            if (!held && gateResult == Result.ACQUIRED) {
                gate.giveBack(eventId, quantity);
            }
        }

        if (held) {
            count("held");
            log.info("Held {} tickets of event {} for reservation {}", quantity, eventId, id);
        } else {
            acceptRepeat(ledger.find(id).orElseThrow(), eventId, quantity);
        }
    }

    public void release(UUID id, Long eventId) {
        int released = ledger.release(id, eventId);
        if (released > 0) {
            gate.giveBack(eventId, released);
            count("released");
            log.info("Released {} tickets of event {} from reservation {}", released, eventId, id);
        } else {
            log.info("Reservation {} had nothing to release", id);
        }
    }

    private void acceptRepeat(Reservation existing, Long eventId, int quantity) {
        if (!existing.isHeld()) {
            throw DomainException.reservationReleased();
        }
        if (!existing.eventId().equals(eventId) || existing.quantity() != quantity) {
            throw DomainException.reservationMismatch();
        }
        count("repeated");
    }

    private void count(String outcome) {
        metrics.counter("inventory.reservations", "outcome", outcome).increment();
    }
}
