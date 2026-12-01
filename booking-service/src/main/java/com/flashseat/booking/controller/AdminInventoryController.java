package com.flashseat.booking.controller;

import com.flashseat.booking.service.ShowReadCache;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class AdminInventoryController {
    private final JdbcTemplate db;
    private final ShowReadCache cache;
    public AdminInventoryController(JdbcTemplate db, ShowReadCache cache) {
        this.db = db;
        this.cache = cache;
    }
    private long owner(JwtAuthenticationToken jwt) {
        if (jwt == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        return Long.parseLong(jwt.getName());
    }
    @GetMapping("/events")
    public List<Map<String, Object>> events(JwtAuthenticationToken jwt) {
        return db.queryForList("SELECT id,name,venue,total_seats AS \"totalSeats\",available_seats AS \"availableSeats\" FROM event WHERE creator_id=? ORDER BY id", owner(jwt));
    }
    @GetMapping("/shows")
    public List<Map<String, Object>> shows(JwtAuthenticationToken jwt) {
        return db.queryForList("SELECT s.id,s.event_id AS \"eventId\",e.name AS \"eventName\",to_char(s.start_time, 'YYYY-MM-DD\"T\"HH24:MI:SS') AS \"startTime\",to_char(s.end_time, 'YYYY-MM-DD\"T\"HH24:MI:SS') AS \"endTime\" FROM shows s JOIN event e ON e.id=s.event_id WHERE s.creator_id=? ORDER BY s.start_time", owner(jwt));
    }
    public record Generate(@Min(1) @Max(100) int rows, @Min(1) @Max(100) int seatsPerRow,
                           @NotNull @DecimalMin("0.01") @Digits(integer=8,fraction=2) BigDecimal price,
                           @Size(max=20) String rowLabel, @Size(max=20) String seatNumber) {}
    @PostMapping("/shows/{id}/seats")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String,Integer> generate(@PathVariable long id, @Valid @RequestBody Generate input, JwtAuthenticationToken jwt) {
        var matches = db.queryForList("SELECT s.creator_id,e.total_seats FROM shows s JOIN event e ON e.id=s.event_id WHERE s.id=? FOR UPDATE OF s", id);
        if (matches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        var show = matches.getFirst();
        if (!Long.valueOf(owner(jwt)).equals(show.get("creator_id"))) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        boolean single = input.rowLabel()!=null || input.seatNumber()!=null;
        if (single && (input.rowLabel()==null || input.rowLabel().isBlank() || input.seatNumber()==null || input.seatNumber().isBlank())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        int count = single ? 1 : input.rows()*input.seatsPerRow();
        int existing = db.queryForObject("SELECT count(*) FROM show_seats WHERE show_id=?", Integer.class,id);
        if (count>1000 || existing+count>((Number)show.get("total_seats")).intValue()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Seat capacity exceeded (max 1000 per request)");
        for(int r=0;r<(single?1:input.rows());r++) {
            for(int n=1;n<=(single?1:input.seatsPerRow());n++) {
                String row=single?input.rowLabel().strip():rowName(r);
                String number=single?input.seatNumber().strip():Integer.toString(n);
                if (Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM show_seats ss JOIN seats s ON s.id=ss.seat_id WHERE ss.show_id=? AND s.row_label=? AND s.seat_number=?)",Boolean.class,id,row,number))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Seat already exists: "+row+number);
                Long seat=db.queryForObject("INSERT INTO seats(row_label,seat_number) VALUES (?,?) RETURNING id",Long.class,row,number);
                db.update("INSERT INTO show_seats(show_id,seat_id,price,status) VALUES (?,?,?,'AVAILABLE')",id,seat,input.price());
            }
        }
        cache.invalidateAfterCommit(ShowReadCache.seatsKey(id));
        return Map.of("created",count);
    }
    private String rowName(int index) {
        StringBuilder result=new StringBuilder();
        for(int n=index+1;n>0;n=(n-1)/26) result.insert(0,(char)('A'+(n-1)%26));
        return result.toString();
    }
}
