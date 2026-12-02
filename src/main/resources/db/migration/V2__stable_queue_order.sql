ALTER TABLE training_session ADD next_sequence NUMBER(19) DEFAULT 0 NOT NULL;
ALTER TABLE booking ADD queue_position NUMBER(19) DEFAULT 0 NOT NULL;

-- Preserve the prior timestamp/ID ordering when upgrading an existing database.
UPDATE booking b SET queue_position = (
  SELECT COUNT(*) FROM booking p
  WHERE p.session_id=b.session_id
    AND (p.created_at < b.created_at OR (p.created_at=b.created_at AND p.id <= b.id))
);
UPDATE training_session s SET next_sequence = (
  SELECT COALESCE(MAX(b.queue_position),0) FROM booking b WHERE b.session_id=s.id
);
ALTER TABLE booking ADD CONSTRAINT uq_queue_position UNIQUE(session_id,queue_position);
DROP INDEX ix_booking_queue;
CREATE INDEX ix_booking_queue ON booking(session_id,status,queue_position);
