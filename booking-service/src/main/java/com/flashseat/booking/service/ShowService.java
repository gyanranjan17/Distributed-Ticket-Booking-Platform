package com.flashseat.booking.service;

import com.flashseat.booking.dto.CreateShowRequest;
import com.flashseat.booking.dto.ShowResponse;
import com.flashseat.booking.entity.Event;
import com.flashseat.booking.entity.Show;
import com.flashseat.booking.exception.ResourceNotFoundException;
import com.flashseat.booking.repository.EventRepository;
import com.flashseat.booking.repository.ShowRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

import java.time.Duration;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ShowService {
    private final ShowRepository showRepository;
    private final EventRepository eventRepository;

    private final ShowReadCache cache;

    @Transactional
    public ShowResponse createShow(
            Long eventId,
            CreateShowRequest request
    ) {
        // Check whether the event exists
        Event event = eventRepository.findById(eventId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Event not found with id: " + eventId
                ));

        AdminIdentity.requireOwner(event.getCreatorId());

        // Validate show timings
        if (!request.getEndTime().isAfter(request.getStartTime())) {
            throw new IllegalArgumentException(
                    "End time must be after start time"
            );
        }

        //Create the show entity
        Show show = new Show();
        show.setEvent(event);
        show.setCreatorId(AdminIdentity.current());
        show.setStartTime(request.getStartTime());
        show.setEndTime(request.getEndTime());

        //Save to PostgreSQL
        Show savedShow = showRepository.save(show);

        //Return response DTO
        cache.invalidateAfterCommit(ShowReadCache.showsKey(eventId));
        return mapToResponse(savedShow);
    }

    @Transactional(readOnly = true)
    public List<ShowResponse> getShowsByEventId(Long eventId) {
        return cache.read(ShowReadCache.showsKey(eventId), Duration.ofMinutes(5),
                new TypeReference<List<ShowResponse>>() {
                }, () -> loadShows(eventId));
    }

    private List<ShowResponse> loadShows(Long eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new ResourceNotFoundException(
                    "Event not found with id: " + eventId
            );
        }
        return showRepository.findByEventId(eventId)
                .stream()
                .map(this::mapToResponse)
                .toList();
    }

    private ShowResponse mapToResponse(Show show) {
        return new ShowResponse(
                show.getId(),
                show.getEvent().getId(),
                show.getStartTime(),
                show.getEndTime()
        );
    }
}
