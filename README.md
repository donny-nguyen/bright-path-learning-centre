# Bright Path Learning Centre: conflict-safe booking

The one feature built: create, move and cancel lessons, with the centre's rules enforced by the
system and every change recorded. Why this feature, and the design behind it, are in
[DECISIONS.md](DECISIONS.md). The brief is in [requirements/REQUIREMENTS.md](requirements/REQUIREMENTS.md).

Stack: Java 21, Spring Boot 3.3, Spring MVC, Spring Data JPA (Hibernate), Flyway, MySQL 8.

## Run it

You need Java 21, Maven and Docker.

```bash
docker/start-mysql.sh      # MySQL 8 on localhost:3307, creates `brightpath` and `brightpath_test`
mvn spring-boot:run        # API on http://localhost:8080; loads the export on first start
mvn test                   # 28 tests against `brightpath_test`
```

On first start the log should say:

```
Loaded 3 tutors and 34 bookings from the export
4 bookings broke a rule when the centre ran them (loaded as they were, tagged): {L008=student_clash, L027=tutor_daily_cap, L032=centre_closed, L034=tutor_clash}
```

Those four are real rows from the export, loaded as they were and not repaired:

| Row | What it is |
|---|---|
| L008 | Le Minh Chau booked with T2 and T3 at the same time (the owner's nightmare) |
| L027 | T1's seventh lesson on Fri 6 Mar |
| L032 | A lesson on a Monday |
| L034 | T1 in R1 and R2 at the same time |

Restarting does not load twice. To start over: `docker rm -f bright-path-mysql && docker/start-mysql.sh`.

MySQL runs with binary logging off (`--skip-log-bin`) because MySQL refuses `CREATE TRIGGER` without the
SUPER privilege when it is on. On a server with binary logging, set `log_bin_trust_function_creators=1`
or grant the migration user SUPER. The only trigger is the one that keeps the change record append-only.

## "Today" is pinned

The seed data covers 3 to 10 March 2026, so the clock is fixed at **Friday 6 March 2026, 17:00 (+07:00)**,
never the real time. At that moment Saturday's schedule has gone to the tutors (it went out at Friday
16:00) and Sunday's has not (it goes out Saturday 16:00). Override it with:

```bash
BRIGHT_PATH_NOW=2026-03-06T10:00:00+07:00 mvn spring-boot:run     # blank value = the real clock
```

## Try it

```bash
# Saturday as it stands
curl -s 'localhost:8080/bookings?day=2026-03-07'

# A student already at L030 (Sat 15:00): refused, and the booking in the way is named
curl -s -X POST localhost:8080/bookings -H 'Content-Type: application/json' \
  -d '{"student":"Bui An Nhien","tutorId":"T2","roomId":"R2","day":"2026-03-07","start":"15:30","durationMin":60}'

# Mondays are closed
curl -s -X POST localhost:8080/bookings -H 'Content-Type: application/json' \
  -d '{"student":"Le Minh Chau","tutorId":"T1","roomId":"R1","day":"2026-03-09","start":"10:00","durationMin":60}'

# The tutor is sick: cancel L030, then read what changed (afterCutoff: true)
curl -s -X POST localhost:8080/bookings/L030/cancel -H 'Content-Type: application/json' \
  -d '{"cancelledBy":"tutor","reason":"sick"}'
curl -s localhost:8080/bookings/L030/changes
```

What I saw: the second request returned `409` with
`{"error":{"code":"STUDENT_CLASH","message":"Bui An Nhien is already booked on 2026-03-07 at 15:30 (L030).", ...}}`;
the third `409 CENTRE_CLOSED`; the cancel returned `200`, and the change list showed `IMPORTED` then `CANCELLED`
with `before`/`after` states and `"afterCutoff": true`, because the tutor had already been sent Saturday.

## Endpoints

A booking is one student's place in a lesson. References are the ones the centre already uses (`L030`, or just `30`).

| | |
|---|---|
| `POST /bookings` | `student, tutorId, roomId, day, start, durationMin`, optional `note`. Or `student` + `pairWith` to join an exam pair |
| `POST /bookings/{ref}/move` | any of `day, start, durationMin, tutorId, roomId`, plus `reason` |
| `POST /bookings/{ref}/cancel` | `cancelledBy` (`FAMILY`, `TUTOR`, `CENTRE`), optional `reason` |
| `POST /bookings/{ref}/no-show` | the student did not arrive; keeps the room and the slot |
| `GET /bookings?day=&tutorId=` | list |
| `GET /bookings/{ref}` | one booking |
| `GET /bookings/{ref}/changes` | its change record, oldest first |

Rule failures return `409` with `{"error": {"code", "message", "details"}}`. Codes: `STUDENT_CLASH`, `TUTOR_CLASH`,
`ROOM_CLASH`, `TUTOR_DAILY_CAP`, `CENTRE_CLOSED`, `OUTSIDE_HOURS`, `BAD_START`, `BAD_DURATION`, `IN_THE_PAST`,
`LESSON_STARTED`, `NOT_STARTED`, `BAD_STATE`, `PAIR_FULL`, `PAIR_NOT_POSSIBLE`, `CONSTRAINT`. Unknown fields, bad
dates and missing fields return `400`; an unknown booking, tutor or room returns `404`.

## Where things are

- `src/main/resources/db/migration/V1__schema.sql`: tables and the constraints that make clashes impossible
- `service/BookingService.java`: create, move, cancel, no-show, each one transaction
- `service/CentreRules.java`: the rules that need the clock or configuration (hours, cut-off)
- `service/ReservationDao.java`: takes and frees 30-minute slots
- `seed/SeedService.java`: loads the export (CSV copies in `src/main/resources/seed/`)
- `web/`: HTTP routes and error mapping
- `src/test/.../BookingRulesTest.java`: the 28 tests, run on the real export

Settings (opening hours, the 6-a-day cap, cut-off time, the pinned clock) are in `src/main/resources/application.yml`.
