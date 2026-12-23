package com.example.event_inventory_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "events")
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private String description;

    /** Local time at the venue. */
    private LocalDateTime eventDate;

    private int capacity;

    /** Changed only by ReservationLedger's conditional updates, never by saving this entity. */
    @Column(updatable = false)
    private int reserved;

    protected Event() {
    }

    public Event(String name, String description, LocalDateTime eventDate, int capacity) {
        this.name = name;
        this.description = description;
        this.eventDate = eventDate;
        this.capacity = capacity;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public LocalDateTime getEventDate() {
        return eventDate;
    }

    public int getCapacity() {
        return capacity;
    }

    public int getAvailable() {
        return capacity - reserved;
    }
}
