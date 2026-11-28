package com.flashseat.booking.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ShowResponse {
    private Long id;
    private Long eventId;
    private LocalDateTime startTime;
    private LocalDateTime endTime;

}
