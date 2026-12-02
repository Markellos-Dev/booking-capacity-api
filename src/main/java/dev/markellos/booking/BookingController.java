package dev.markellos.booking;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@Validated
class BookingController {
  record CreateSession(
      @NotBlank @Size(max = 120) String title,
      @NotNull @Future OffsetDateTime startsAt,
      @Min(1) @Max(10000) int capacity) {}

  private final BookingService service;

  BookingController(BookingService service) {
    this.service = service;
  }

  @PostMapping("/sessions")
  @ResponseStatus(HttpStatus.CREATED)
  BookingService.Session create(@Valid @RequestBody CreateSession body) {
    return service.create(body.title(), body.startsAt(), body.capacity());
  }

  @GetMapping("/sessions")
  List<BookingService.Session> list(
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
      @RequestParam(defaultValue = "0") @Min(0) int offset) {
    return service.sessions(limit, offset);
  }

  @PostMapping("/sessions/{id}/bookings")
  BookingService.Booking book(@PathVariable String id, Principal principal) {
    return service.book(id, principal.getName());
  }

  @GetMapping("/bookings")
  List<BookingService.Booking> mine(
      Principal principal,
      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
      @RequestParam(defaultValue = "0") @Min(0) int offset) {
    return service.mine(principal.getName(), limit, offset);
  }

  @DeleteMapping("/bookings/{id}")
  BookingService.Booking cancel(@PathVariable String id, Principal principal) {
    return service.cancel(id, principal.getName());
  }
}
