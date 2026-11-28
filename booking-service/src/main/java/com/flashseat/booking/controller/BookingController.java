package com.flashseat.booking.controller;

import com.flashseat.booking.dto.BookingResponse;
import com.flashseat.booking.dto.CreateBookingRequest;
import com.flashseat.booking.service.BookingService;
import com.flashseat.booking.service.SeatAdmissionLock;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;
    private final SeatAdmissionLock seatAdmissionLock;
    private final com.flashseat.booking.service.WaitingRoom waitingRoom;

    @PostMapping
    public ResponseEntity<BookingResponse> createBooking(
            @Valid @RequestBody CreateBookingRequest request,
            @RequestHeader(value = "X-Admission-Token", required = false) java.util.UUID token) {

        waitingRoom.authorize(request.getShowSeatId(), request.getUserId(), token);

        BookingResponse response =
                seatAdmissionLock.execute(request.getShowSeatId(),
                        () -> bookingService.createBooking(request));

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PatchMapping("/{bookingId}/cancel")
    public ResponseEntity<Void> cancelBooking(
            @PathVariable Long bookingId) {

        bookingService.cancelBooking(bookingId);

        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{bookingId}")
    public ResponseEntity<BookingResponse> getBookingById(
            @PathVariable Long bookingId) {
        BookingResponse response = bookingService.
                getBookingById(bookingId);
        return ResponseEntity.ok(response);
    }

}
