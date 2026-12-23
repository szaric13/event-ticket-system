package com.example.booking_service.outbox;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent implements Persistable<UUID> {

    @Id
    private UUID id;

    private String routingKey;

    private String payload;

    private String correlationId;

    private Instant createdAt;

    private Instant publishedAt;

    // The id is assigned here, so without this Spring Data would SELECT before every INSERT.
    @Transient
    private boolean isNew = true;

    protected OutboxEvent() {
    }

    OutboxEvent(UUID id, String routingKey, String payload, String correlationId, Instant createdAt) {
        this.id = id;
        this.routingKey = routingKey;
        this.payload = payload;
        this.correlationId = correlationId;
        this.createdAt = createdAt;
    }

    void markPublished(Instant now) {
        publishedAt = now;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }

    String getRoutingKey() {
        return routingKey;
    }

    String getPayload() {
        return payload;
    }

    String getCorrelationId() {
        return correlationId;
    }
}
