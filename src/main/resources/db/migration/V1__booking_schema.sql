CREATE TABLE training_session (
  id VARCHAR(36) PRIMARY KEY,
  title VARCHAR(120) NOT NULL,
  starts_at TIMESTAMP WITH TIME ZONE NOT NULL,
  capacity NUMBER(10) NOT NULL CHECK (capacity > 0)
);
CREATE TABLE booking (
  id VARCHAR(36) PRIMARY KEY,
  session_id VARCHAR(36) NOT NULL REFERENCES training_session(id),
  username VARCHAR(80) NOT NULL,
  status VARCHAR(16) NOT NULL CHECK (status IN ('CONFIRMED', 'WAITLISTED', 'CANCELLED')),
  created_at TIMESTAMP WITH TIME ZONE NOT NULL,
  CONSTRAINT uq_booking_user UNIQUE (session_id, username)
);
CREATE INDEX ix_booking_queue ON booking(session_id, status, created_at, id);
