-- Bright Path: conflict-safe booking.
--
-- The rules a clash can break live HERE, as constraints, so no code path (API, seed, a future
-- script, someone's hand-typed SQL) can create a double-booking:
--   * a student, a tutor or a room cannot hold two lessons in the same 30-minute slot  -> reservation UNIQUE key
--   * lessons are 60 or 90 minutes and start on the half hour                          -> lesson CHECKs
--   * the centre is closed on Monday                                                   -> lesson CHECK
--   * a cancelled booking always says when and by whom                                 -> booking CHECK
--   * the change record is never edited or deleted                                     -> booking_change triggers
-- Rules that need counting, the clock or configuration (6 lessons a day, opening hours, the 16:00
-- cut-off, "not in the past") live in the service layer; see DECISIONS.md for why.

CREATE TABLE tutor (
  id      VARCHAR(16)  NOT NULL PRIMARY KEY,
  name    VARCHAR(120) NOT NULL,
  subject VARCHAR(60)  NOT NULL,
  phone   VARCHAR(30)  NOT NULL
);

CREATE TABLE room (
  id VARCHAR(16) NOT NULL PRIMARY KEY
);

CREATE TABLE student (
  id   BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(120) NOT NULL,
  CONSTRAINT uq_student_name UNIQUE (name)
);

-- A lesson is the occupancy: one tutor in one room for a stretch of time.
-- It has one booking, or two for a half-price exam pair.
CREATE TABLE lesson (
  id               BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  tutor_id         VARCHAR(16) NOT NULL,
  room_id          VARCHAR(16) NOT NULL,
  day              DATE        NOT NULL,
  start_time       TIME        NOT NULL,
  duration_min     INT         NOT NULL,
  -- Only the importer sets this: a row the centre really ran that breaks a rule. The API never can.
  legacy_violation VARCHAR(32) NULL,
  CONSTRAINT fk_lesson_tutor FOREIGN KEY (tutor_id) REFERENCES tutor (id),
  CONSTRAINT fk_lesson_room  FOREIGN KEY (room_id)  REFERENCES room (id),
  CONSTRAINT ck_lesson_duration CHECK (duration_min IN (60, 90)),
  CONSTRAINT ck_lesson_half_hour CHECK (MOD(TIME_TO_SEC(start_time), 1800) = 0),
  CONSTRAINT ck_lesson_closed_monday CHECK (legacy_violation IS NOT NULL OR WEEKDAY(day) <> 0),
  INDEX ix_lesson_day (day)
);

-- A booking is one student's place in a lesson. Never deleted: cancelling keeps the row.
CREATE TABLE booking (
  id            BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
  lesson_id     BIGINT       NOT NULL,
  student_id    BIGINT       NOT NULL,
  status        VARCHAR(12)  NOT NULL,
  cancelled_at  DATETIME(3)  NULL,
  cancelled_by  VARCHAR(8)   NULL,
  cancel_reason VARCHAR(255) NULL,
  note          VARCHAR(255) NULL,
  created_at    DATETIME(3)  NOT NULL,
  CONSTRAINT fk_booking_lesson  FOREIGN KEY (lesson_id)  REFERENCES lesson (id),
  CONSTRAINT fk_booking_student FOREIGN KEY (student_id) REFERENCES student (id),
  CONSTRAINT uq_booking_lesson_student UNIQUE (lesson_id, student_id),
  CONSTRAINT ck_booking_status CHECK (status IN ('BOOKED', 'CANCELLED', 'NO_SHOW')),
  CONSTRAINT ck_booking_cancelled_by CHECK (cancelled_by IS NULL OR cancelled_by IN ('FAMILY', 'TUTOR', 'CENTRE')),
  CONSTRAINT ck_booking_cancel_fields CHECK ((status = 'CANCELLED') = (cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL)),
  INDEX ix_booking_lesson (lesson_id)
);

-- Who holds which 30-minute slot. A 90-minute lesson holds three rows per resource.
-- UNIQUE(resource, day, slot) is the whole "no double-booking" guarantee: the database refuses a second holder.
-- Rows exist only while a booking holds the slot: cancelling deletes them (frees the room and the tutor);
-- a no-show keeps them (a no-show frees neither).
--   TUTOR / ROOM rows belong to the lesson; STUDENT rows belong to the booking.
CREATE TABLE reservation (
  id            BIGINT      NOT NULL AUTO_INCREMENT PRIMARY KEY,
  resource_type VARCHAR(8)  NOT NULL,
  resource_id   VARCHAR(64) NOT NULL,
  day           DATE        NOT NULL,
  slot_start    TIME        NOT NULL,
  lesson_id     BIGINT      NOT NULL,
  booking_id    BIGINT      NULL,
  CONSTRAINT fk_reservation_lesson  FOREIGN KEY (lesson_id)  REFERENCES lesson (id),
  CONSTRAINT fk_reservation_booking FOREIGN KEY (booking_id) REFERENCES booking (id),
  CONSTRAINT uq_resource_slot UNIQUE (resource_type, resource_id, day, slot_start),
  CONSTRAINT ck_reservation_type CHECK (resource_type IN ('TUTOR', 'ROOM', 'STUDENT')),
  CONSTRAINT ck_reservation_owner CHECK ((resource_type = 'STUDENT') = (booking_id IS NOT NULL)),
  INDEX ix_reservation_lesson (lesson_id),
  INDEX ix_reservation_booking (booking_id)
);

-- Append-only record of every change to a booking: what it was, what it became, when, and whether
-- the tutor had already been sent that day's schedule (after_cutoff).
CREATE TABLE booking_change (
  id           BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
  booking_id   BIGINT       NOT NULL,
  change_type  VARCHAR(12)  NOT NULL,
  changed_at   DATETIME(3)  NOT NULL,
  after_cutoff BOOLEAN      NOT NULL,
  reason       VARCHAR(255) NULL,
  before_state JSON         NULL,
  after_state  JSON         NOT NULL,
  CONSTRAINT fk_change_booking FOREIGN KEY (booking_id) REFERENCES booking (id),
  CONSTRAINT ck_change_type CHECK (change_type IN ('IMPORTED', 'CREATED', 'MOVED', 'CANCELLED', 'NO_SHOW')),
  INDEX ix_change_booking (booking_id, id)
);

CREATE TRIGGER booking_change_no_update BEFORE UPDATE ON booking_change
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'booking_change is append-only';
CREATE TRIGGER booking_change_no_delete BEFORE DELETE ON booking_change
  FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'booking_change is append-only';

INSERT INTO room (id) VALUES ('R1'), ('R2'), ('R3'), ('R4'), ('R5'), ('R6');
