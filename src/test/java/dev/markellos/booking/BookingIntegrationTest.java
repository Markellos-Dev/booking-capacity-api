package dev.markellos.booking;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@AutoConfigureMockMvc
class BookingIntegrationTest {
  @Autowired BookingService service;
  @Autowired MockMvc api;
  @Autowired org.springframework.jdbc.core.JdbcTemplate db;

  @Test
  void concurrentRequestsCannotOverbook() throws Exception {
    var session = service.create("Last seat", OffsetDateTime.now().plusDays(1), 1);
    int workers = 12;
    var ready = new CountDownLatch(workers);
    var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(workers)) {
      var futures = new ArrayList<Future<BookingService.Booking>>();
      for (int i = 0; i < workers; i++) {
        final String username = "concurrent-" + i;
        futures.add(
            pool.submit(
                () -> {
                  ready.countDown();
                  start.await();
                  return service.book(session.id(), username);
                }));
      }
      assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      var results = new ArrayList<BookingService.Booking>();
      for (var future : futures) results.add(future.get(15, TimeUnit.SECONDS));
      assertThat(results.stream().filter(b -> b.status().equals("CONFIRMED")).count()).isEqualTo(1);
      assertThat(results.stream().filter(b -> b.status().equals("WAITLISTED")).count())
          .isEqualTo(11);
    }
  }

  @Test
  void cancellationPromotesOldestAndRetryIsIdempotent() {
    var session = service.create("Queue", OffsetDateTime.now().plusDays(1), 1);
    var first = service.book(session.id(), "alice");
    var waiting = service.book(session.id(), "bob");
    var third = service.book(session.id(), "carol");
    // Force equal wall-clock timestamps: the allocation sequence must still preserve FIFO.
    db.update(
        "UPDATE booking SET created_at=? WHERE session_id=?",
        OffsetDateTime.parse("2026-01-01T00:00:00Z"),
        session.id());
    assertThat(service.book(session.id(), "bob").id()).isEqualTo(waiting.id());
    service.cancel(first.id(), "alice");
    service.cancel(first.id(), "alice");
    assertThat(service.book(session.id(), "bob").status()).isEqualTo("CONFIRMED");
    assertThat(service.book(session.id(), "carol").status()).isEqualTo("WAITLISTED");
    assertThat(third.id()).isNotBlank();
  }

  @Test
  void cannotCancelSomeoneElsesBooking() {
    var session = service.create("Private", OffsetDateTime.now().plusDays(1), 1);
    var booking = service.book(session.id(), "alice");
    assertThatThrownBy(() -> service.cancel(booking.id(), "bob"))
        .isInstanceOf(ResponseStatusException.class);
    assertThat(service.book(session.id(), "alice").status()).isEqualTo("CONFIRMED");
  }

  @Test
  void authenticationAuthorizationAndValidation() throws Exception {
    api.perform(get("/api/sessions")).andExpect(status().isUnauthorized());
    api.perform(
            post("/api/sessions")
                .with(httpBasic("member", "test-member-password"))
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
    api.perform(
            post("/api/sessions")
                .with(httpBasic("admin", "test-admin-password"))
                .contentType("application/json")
                .content(
                    """
                    {"title":"Bad","startsAt":"2020-01-01T10:00:00Z","capacity":0}
                    """))
        .andExpect(status().isBadRequest());
    api.perform(
            post("/api/sessions/missing/bookings")
                .with(httpBasic("member", "test-member-password")))
        .andExpect(status().isNotFound());
    api.perform(get("/api/sessions?limit=101").with(httpBasic("member", "test-member-password")))
        .andExpect(status().isBadRequest());
  }
}
