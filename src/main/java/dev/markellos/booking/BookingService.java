package dev.markellos.booking;

import static org.springframework.http.HttpStatus.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BookingService {
  public record Session(String id, String title, OffsetDateTime startsAt, int capacity) {}

  public record Booking(
      String id, String sessionId, String username, String status, OffsetDateTime createdAt) {}

  private final JdbcTemplate db;

  public BookingService(JdbcTemplate db) {
    this.db = db;
  }

  private final org.springframework.jdbc.core.RowMapper<Session> sessions =
      (r, n) ->
          new Session(
              r.getString("id"),
              r.getString("title"),
              r.getObject("starts_at", OffsetDateTime.class),
              r.getInt("capacity"));
  private final org.springframework.jdbc.core.RowMapper<Booking> bookings =
      (r, n) ->
          new Booking(
              r.getString("id"),
              r.getString("session_id"),
              r.getString("username"),
              r.getString("status"),
              r.getObject("created_at", OffsetDateTime.class));

  @Transactional
  public Session create(String title, OffsetDateTime startsAt, int capacity) {
    var session = new Session(UUID.randomUUID().toString(), title.strip(), startsAt, capacity);
    db.update(
        "INSERT INTO training_session(id,title,starts_at,capacity) VALUES (?,?,?,?)",
        session.id(),
        session.title(),
        session.startsAt(),
        session.capacity());
    return session;
  }

  public List<Session> sessions(int limit, int offset) {
    return db.query(
        "SELECT * FROM training_session ORDER BY starts_at,id OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
        sessions,
        offset,
        limit);
  }

  public List<Booking> mine(String username, int limit, int offset) {
    return db.query(
        "SELECT * FROM booking WHERE username=? ORDER BY created_at,id OFFSET ? ROWS FETCH NEXT ?"
            + " ROWS ONLY",
        bookings,
        username,
        offset,
        limit);
  }

  private Session lockSession(String id) {
    var found = db.query("SELECT * FROM training_session WHERE id=? FOR UPDATE", sessions, id);
    if (found.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Session not found");
    return found.getFirst();
  }

  @Transactional
  public Booking book(String sessionId, String username) {
    // Every capacity-changing operation locks the SAME parent row, including cancellation.
    var session = lockSession(sessionId);
    if (!session.startsAt().isAfter(OffsetDateTime.now()))
      throw new ResponseStatusException(CONFLICT, "Session has started");
    var old =
        db.query(
            "SELECT * FROM booking WHERE session_id=? AND username=?",
            bookings,
            sessionId,
            username);
    if (!old.isEmpty() && !old.getFirst().status().equals("CANCELLED")) return old.getFirst();
    // Wall clocks can return equal or decreasing timestamps; allocate FIFO order under the lock.
    db.update("UPDATE training_session SET next_sequence=next_sequence+1 WHERE id=?", sessionId);
    long position =
        db.queryForObject(
            "SELECT next_sequence FROM training_session WHERE id=?", Long.class, sessionId);
    int count =
        db.queryForObject(
            "SELECT COUNT(*) FROM booking WHERE session_id=? AND status='CONFIRMED'",
            Integer.class,
            sessionId);
    String status = count < session.capacity() ? "CONFIRMED" : "WAITLISTED";
    var result =
        new Booking(
            old.isEmpty() ? UUID.randomUUID().toString() : old.getFirst().id(),
            sessionId,
            username,
            status,
            OffsetDateTime.now(ZoneOffset.UTC));
    if (old.isEmpty())
      db.update(
          "INSERT INTO booking(id,session_id,username,status,created_at,queue_position) VALUES"
              + " (?,?,?,?,?,?)",
          result.id(),
          sessionId,
          username,
          status,
          result.createdAt(),
          position);
    else
      db.update(
          "UPDATE booking SET status=?,created_at=?,queue_position=? WHERE id=?",
          status,
          result.createdAt(),
          position,
          result.id());
    return result;
  }

  @Transactional
  public Booking cancel(String id, String username) {
    var found = db.query("SELECT * FROM booking WHERE id=? AND username=?", bookings, id, username);
    if (found.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Booking not found");
    lockSession(found.getFirst().sessionId());
    // Re-read after acquiring the session lock: another cancellation may have won.
    var current = db.query("SELECT * FROM booking WHERE id=?", bookings, id).getFirst();
    if (current.status().equals("CANCELLED")) return current;
    db.update("UPDATE booking SET status='CANCELLED' WHERE id=?", id);
    if (current.status().equals("CONFIRMED")) {
      var queue =
          db.query(
              "SELECT * FROM booking WHERE session_id=? AND status='WAITLISTED' ORDER BY"
                  + " queue_position FETCH FIRST 1 ROWS ONLY",
              bookings,
              current.sessionId());
      if (!queue.isEmpty())
        db.update("UPDATE booking SET status='CONFIRMED' WHERE id=?", queue.getFirst().id());
    }
    return new Booking(id, current.sessionId(), username, "CANCELLED", current.createdAt());
  }
}
