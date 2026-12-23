package com.example.event_inventory_service.service;

import com.example.event_inventory_service.dto.CreateEventRequest;
import com.example.event_inventory_service.error.DomainException;
import com.example.event_inventory_service.model.Event;
import com.example.event_inventory_service.repository.EventRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class EventService {

    private final EventRepository events;

    public EventService(EventRepository events) {
        this.events = events;
    }

    public Event create(CreateEventRequest request) {
        return events.save(new Event(request.name(), request.description(), request.eventDate(), request.capacity()));
    }

    public List<Event> list(int page, int size) {
        return events.findAll(PageRequest.of(page, size, Sort.by("id"))).getContent();
    }

    public Event get(Long id) {
        return events.findById(id).orElseThrow(() -> DomainException.eventNotFound(id));
    }
}
