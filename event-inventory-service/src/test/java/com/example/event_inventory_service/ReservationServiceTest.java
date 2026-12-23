package com.example.event_inventory_service;

import com.example.event_inventory_service.service.AvailabilityGate;
import com.example.event_inventory_service.service.ReservationLedger;
import com.example.event_inventory_service.service.ReservationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** How the Redis gate is compensated when PostgreSQL fails. */
class ReservationServiceTest {

    private final AvailabilityGate gate = mock();
    private final ReservationLedger ledger = mock();
    private final ReservationService service = new ReservationService(gate, ledger, new SimpleMeterRegistry());

    @BeforeEach
    void databaseFails() {
        when(ledger.find(any())).thenReturn(Optional.empty());
        when(ledger.hold(any(), anyLong(), anyInt())).thenThrow(new DataAccessResourceFailureException("down"));
    }

    @Test
    void returnsTicketsToTheGateWhenTheDatabaseFails() {
        when(gate.tryAcquire(anyLong(), anyInt(), any())).thenReturn(AvailabilityGate.Result.ACQUIRED);

        assertThatThrownBy(() -> service.reserve(UUID.randomUUID(), 7L, 2))
                .isInstanceOf(DataAccessResourceFailureException.class);

        verify(gate).giveBack(7L, 2);
    }

    @Test
    void returnsNothingToTheGateWhenNothingWasTakenFromIt() {
        when(gate.tryAcquire(anyLong(), anyInt(), any())).thenReturn(AvailabilityGate.Result.BYPASSED);

        assertThatThrownBy(() -> service.reserve(UUID.randomUUID(), 7L, 2))
                .isInstanceOf(DataAccessResourceFailureException.class);

        verify(gate, never()).giveBack(anyLong(), anyInt());
    }
}
