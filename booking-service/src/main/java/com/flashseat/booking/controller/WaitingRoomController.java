package com.flashseat.booking.controller;

import com.flashseat.booking.service.WaitingRoom;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/shows/{showId}/waiting-room")
@RequiredArgsConstructor
public class WaitingRoomController {
    private final WaitingRoom waitingRoom;

    public record JoinRequest(@NotNull @Positive Long userId, @NotNull UUID token) {
    }

    @PostMapping
    public WaitingRoom.Admission join(@PathVariable long showId, @Valid @RequestBody JoinRequest request) {
        com.flashseat.booking.config.Identity.requireOwner(request.userId());
        return waitingRoom.join(showId, request.userId(), request.token());
    }
}
