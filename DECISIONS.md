# DECISIONS

## Phase 1 · Read the situation

### What actually hurts

Three things the people described, in order of damage:

1. **Double-booking.** A family turns up and nobody knew. The owner says it must never happen again. It is the only complaint with a hard, testable definition.
2. **Changes that don't reach the tutor.** Cancellations arrive at night, the sheet is fixed in the morning, and the tutor has already left home. Tutors can't tell which message is the real one.
3. **No single view of today.** The owner wants to open the laptop and see it, not scroll.

Mentioned but not hurting yet: Mai being the only person who understands the sheet (a risk in 8 weeks, not a daily pain), telling the next family that a slot opened up, and pricing.

### Questions for the owner

Each one lists what a different answer would change.

1. **Is the 6-bookings cap hard or overridable?** The owner wants it enforced and Mai says she is desperate when she breaks it.
   - Hard: the database refuses the seventh booking.
   - Overridable by the owner with a reason: it needs a role and an override log.
2. **Who may change the schedule, and who is told?** Is it only Mai, or can tutors and families act too?
   - Only Mai: no login or permissions work.
   - Others too: I need authentication and an audit trail of who did what.
3. **How does a tutor get their day?** WhatsApp has no official hook for them, so is a link to a page they open enough, or must it be pushed to WhatsApp?
   - A page: I can build it, but tutors must remember to open it.
   - Pushed to WhatsApp: it needs the WhatsApp Business API and a budget.
4. **After 16:00, what must the tutor see?** Is it a "changed since you were told" flag, or a full re-send?
   - A flag: I store changes against a published version of the schedule.
   - A re-send: the notification channel becomes the main feature.
5. **Who pays when the tutor cancels?** Late-cancellation charges apply to families. If a tutor is sick, does the family still pay, and does the tutor still get paid?
   - This decides whether I need a "cancelled by" field and different charging logic.
6. **Is anything money-related in scope?** Fees, half price and tutor pay are not in the export.
   - If yes: I need a price table.
   - If no: I only record that a late cancellation is chargeable.
7. **What are the real numbers?** The brief says 12 tutors and 6 rooms, but the export has 3 and 3 (see below).
   - This changes how much I have to worry about scale and seed data, and whether "12 tutors" or the export is the truth.
8. **Opening hours and Mondays.** What are the exact hours? Can a lesson ever be scheduled on a Monday, e.g. by owner's exception?
    - It decides whether "closed Monday" is a hard rule or a default.

### Where the brief does not hold together

Each item gives the reading I chose.

| What doesn't fit | Reading I chose |
|---|---|
| **"Changes after the cut-off still happen"**, but the cut-off says tomorrow's schedule is "final". | "Final" means published to tutors, not frozen. After 16:00 changes are still allowed but recorded as changes against what the tutor was told. |
| **A tutor-sick cancellation (L017) at 14:40 for a 16:00 lesson** is inside the 4-hour window, but the rule is written for families and says the lesson is "charged in full". | A tutor-initiated cancellation is never chargeable. This needs a "cancelled by" field the export doesn't have, so I infer it from the note text and ask the owner (question 5). |
| **"Smallest thing that takes the pain away"** against three different asks (no double-booking, visible changes, see today). | I pick one, argue for it in Phase 2, and say what stays broken. |
| **"Lessons run from mid-morning to mid-evening"**, but the export starts at 09:00 and has a lesson at 20:30. | Both phrases are vague. I make opening hours configuration rather than a hard-coded rule. |
| **"One particular week"**, but the data runs Tue 3 Mar to Tue 10 Mar, which is eight days. | I read it as the week of 3 March and use the full range. |

### What the data shows against the rules

I checked the export with a script and every row below is real.

| Row(s) | What happened | Rule it breaks or tests |
|---|---|---|
| L007, L008 (Wed 4 Mar, 09:00) | Le Minh Chau booked with T3 in R3 and with T2 in R2 at the same time. L008 is noted "added by phone; family confirmed". | **The owner's nightmare**: one student in two places. |
| L009, L010 (Wed 4 Mar, 11:00) | Two students, same tutor T1, same room R1, same slot. | The exam pair. Breaks room and tutor exclusivity on purpose. |
| L033, L034 (Tue 10 Mar, 09:00) | T1 is in R1 and R2 at the same time. | A tutor can only be in one room at a time. |
| Friday 6 Mar, T1 | 7 bookings in one day (L018, L021 to L027). | The cap of 6. |
| L032 (Mon 9 Mar) | A lesson on a closed day, noted "moved from Sunday at the family's request". | Closed Mondays. It is also a **moved** booking with no record of the original. |
| L017 (Thu 5 Mar) | Cancelled at 14:40 for a 16:00 lesson, noted "tutor sick". | A late cancellation that is not the family's fault. |
| L005 (Tue 3 Mar) | Cancelled at 08:15 for a 14:00 lesson, noted "family cancelled". | A valid free cancellation: 5 h 45 min notice. |
| L015 (Thu 5 Mar) | `no_show`. | The room and slot stay occupied. |

### Assumptions I had to invent

- **Clashes are never allowed.** A student in two places, a tutor in two rooms and a room with two lessons are all hard constraints.
- **The half-price exam pair is allowed.** It is the one explicit exception to the tutor and room exclusivity above, so a lesson can be shared by two students with one tutor in one room.
- **The pinned "today" is Friday 6 March 2026.** It is the busiest day, with the 7-booking breach, and "tomorrow" (Sat 7 Mar) has lessons, so the cut-off can be demonstrated. The export date of 10 March has nothing booked for the following day. The real clock is never used.
- **Times are Da Nang local time (UTC+7).** `cancelled_at` carries `+07:00`, so I treat all times as local.
- **Lesson length is 60 or 90 minutes** and a lesson occupies the room and the tutor for its full length. Lessons that merely touch, one ending when the next starts, do not overlap.
- **Rooms are R1 to R3 in the data.** I take the brief's "six rooms" as the capacity, so R4 to R6 exist but are unused in the export.
- **Student identity is by name.** There is no student ID, so two families with the same name would collide. Six names appear in the export.
- **A no-show keeps its slot and room**, and a cancellation frees both, exactly as the rules table says.
- **No notification channel is assumed.** The tool records what the tutor was told and when, but sending WhatsApp messages is out of scope.
- **One reception user (Mai)** until question 2 is answered.
- **Phone numbers are masked** (`090xxx1122`) and I treat them as opaque strings.

## Phase 2 · Choose what to build

### Features the tool needs

1. **Conflict-safe booking.** Create, move and cancel a lesson, with the centre's rules (no student, tutor or room clashes, 6-a-day cap, closed Mondays) enforced by the system, not by Mai's memory.
2. **Today view.** One screen showing today's lessons by tutor and room.
3. **Tutor day view with changes.** Each tutor sees their day, and anything changed since the 16:00 cut-off is marked as a change.
4. **Cancellation handling.** Free vs late cancellation, no-show, and who is charged.
5. **Slot-opened alerts.** When a cancellation frees a slot, prompt Mai to offer it to the tutor's next family.
6. **Spreadsheet import and violation report.** Load the old sheet and list what breaks the rules, so Mai can leave without anyone having to understand the sheet.

### What I build: 1, conflict-safe booking

**Why this one first**

- **It is the only complaint with a "never" attached.** The owner said a double-booking "can never happen again — if the system allows it, the system is broken". The other features are conveniences; this one defines whether the system is correct.
- **The data shows it happens.** The export has a student booked in two places (L007/L008), a tutor in two rooms (L033/L034), a tutor over the cap (7 on Fri 6 Mar) and a lesson on a closed Monday (L032). That is four rule breaks in one week from three tutors.
- **Everything else is built on it.** A today view or tutor view is only worth looking at if the bookings behind it are valid. Notifying a tutor of a change needs a trustworthy record of the change. Charging a late cancellation needs a real cancellation record.
- **It takes the knowledge out of Mai.** She is leaving in eight weeks and is the only person who understands the sheet. Rules held in the system survive her; rules held in her head do not.
- **It is the smallest slice that still earns its keep.** A schema and a write API can be shown working with real data inside the time box. A screen with nothing enforcing it behind it can't.

**Why the rest wait**

- **Today view (2).** It is cheap to add later, as a read over valid data. The owner asked for it, but a clear view of an invalid schedule only shows the double-booking more clearly.
- **Tutor day view and changes (3).** This is the second pain. It depends on this feature's change record, so I design that record now but leave the screen and the sending.
- **Cancellation handling (4).** Free vs late is a rule I can compute from timestamps later, once cancellations are recorded properly.
- **Slot-opened alerts (5).** It saves Mai effort but isn't something anyone said hurts.
- **Import and violation report (6).** It is useful, but I only need enough of it to load the seed data.

**What I leave broken by choosing it**

- **Tutors still don't learn about changes.** The change is recorded, but nothing tells the tutor, so the worst tutor complaint (driving in for a cancelled lesson) is not solved yet.
- **There is no screen.** The owner still can't "open the laptop and see today". It is an API only.
- **Cancellation charges are not computed.** Whether a cancellation was late is not worked out or shown.
- **Freed slots are not offered to anyone.** Mai still has to remember.
- **No login.** Anyone who can reach the API can change the schedule.
- **The seed data's existing violations are loaded as-is.** The new rules govern new changes, so the old clashes stay in the data until someone fixes them.

## Phase 3 · Design and build conflict-safe booking

Stack: Java 21, Spring Boot, Spring MVC, Spring Data JPA (Hibernate), Flyway, MySQL 8. Commands and what I saw are in [README.md](README.md).

### Data model

| Table | What it is |
|---|---|
| `tutor`, `room`, `student` | The people and places. Six rooms exist; the export uses R1 to R3. |
| `lesson` | The **occupancy**: one tutor in one room on a day, from a start time for 60 or 90 minutes. |
| `booking` | One **student's place in a lesson**, with a status: `BOOKED`, `CANCELLED` or `NO_SHOW`. This is the thing the API addresses (`L030`). |
| `reservation` | One row per 30-minute slot per tutor, room or student. `UNIQUE (resource, day, slot)` is the whole no-clash guarantee. |
| `booking_change` | Append-only record of every change to a booking. |

- **An exam pair is one lesson with two bookings.** That is why the half-price pair is allowed while a tutor and room still hold only one lesson at a time. Each student still holds their own slot, so the pair cannot hide a student who is double-booked elsewhere.
- **A booking is never deleted.** Cancelling changes its status and frees its slots; the row and its history stay.

### How a booking cancelled or moved after the tutor was told is represented

- **Every change writes a `booking_change` row** with the type (`CREATED`, `MOVED`, `CANCELLED`, `NO_SHOW`), when, the reason, the **state before** and the **state after** (tutor, room, day, start, length, status, who cancelled).
- **`after_cutoff` says whether the tutor had already been sent that day.** A day's schedule goes out at 16:00 the day before, so a change made at or after that moment, to a lesson on that day, is flagged. For a move it is flagged if either the old or the new day had already gone out. The flag is stored at the time of the change, so a later change to the cut-off setting does not rewrite history.
- **A move keeps the same booking reference.** The tutor's earlier message ("L030 at 15:00") can be matched to the change that replaced it, instead of a new reference appearing.
- **Nothing is overwritten quietly.** The database refuses `UPDATE` and `DELETE` on `booking_change`, so the record cannot be edited, including by me.
- **What this gives the next feature:** "what changed since the tutor was told" is the changes where `after_cutoff` is true for that tutor's day. I have not built that view.

### Which rules are in the database and which are in code

| Rule | Where | Why |
|---|---|---|
| A student, tutor or room cannot hold two lessons at once | **Database**: unique key on slots | This is the owner's "if the system allows it, the system is broken". It has to hold under concurrent requests and for any code that writes, including scripts and the importer. A check in code can be raced; a unique key cannot. |
| Lessons are 60 or 90 minutes and start on the half hour | **Database**: CHECK | Fixed facts, and the slot model depends on them. |
| Closed on Mondays | **Database**: CHECK | It is a fixed fact about the centre. The only exception is a tag only the importer can set, because the export really contains a Monday lesson. |
| A cancelled booking has a time and a "by whom" | **Database**: CHECK | Keeps cancelled rows complete, which the later charging rule needs. |
| The change record is never edited | **Database**: triggers | The history is only worth anything if it cannot be rewritten. |
| No more than 6 lessons per tutor per day | **Code**, with a row lock on the tutor | It is a count across rows, and MySQL has no constraint for that. The lock makes two people booking the same tutor wait for each other, so the count cannot be raced. The weakness: something that bypasses the service can break it. |
| Opening hours, 16:00 cut-off, "not in the past", "not after it started", pair of at most two | **Code** | They need the clock or configuration. The brief only says "mid-morning to mid-evening", so hours are a setting. |

### API shape

| | |
|---|---|
| `POST /bookings` | Create. With `pairWith` it joins an existing lesson as the second student. |
| `POST /bookings/{ref}/move` | Change any of day, start, length, tutor, room. |
| `POST /bookings/{ref}/cancel` | Needs `cancelledBy`: `FAMILY`, `TUTOR` or `CENTRE`. |
| `POST /bookings/{ref}/no-show` | Only after the lesson has started. |
| `GET /bookings?day=&tutorId=`, `GET /bookings/{ref}`, `GET /bookings/{ref}/changes` | Reads. |

Refusals are `409` with a code, a sentence a receptionist can act on, and the booking in the way.

**An endpoint I rejected: `PATCH /bookings/{id}` that takes any fields, and `DELETE /bookings/{id}`.**
- A generic update lets a caller set `status` or the time directly, so the system cannot tell a cancellation by a sick tutor from a move, cannot require `cancelledBy`, and cannot write a before/after record. One endpoint per intention puts each rule next to the action it guards.
- `DELETE` would erase the history the owner and the tutors need. A cancelled booking has to remain, as cancelled.

### Assumptions made while building

- **The 6-a-day cap counts lessons, not students.** An exam pair is one lesson for the tutor.
- **Past lessons are fixed.** Once a lesson has started it cannot be moved or cancelled; it can only be marked a no-show.
- **A late cancellation (inside 4 hours) is allowed.** I record when and by whom, but do not decide who is charged.
- **A rule-breaking row from the export holds no slot it was never entitled to.** L008 has no student slot (L007 holds it), and L034 has no tutor slot (L033 holds it). Moving one through the API repairs it and clears its tag.
- **Students are identified by name.** MySQL's default collation ignores case and accents, so "Lê Minh Chau" and "Le Minh Chau" are the same student. That is probably right for a spreadsheet, and wrong if two real children share a name.
- **The JVM runs in UTC.** Instants are stored in UTC and a lesson's day and time are plain local values, so no machine zone can shift a 15:00 lesson. The centre's zone is a setting.
- **"Today" is Friday 6 March 2026, 17:00 (+07:00).** It is after Saturday's cut-off and before Sunday's. The real clock is never used unless you blank `bright-path.now`.
- **There is no login.** Anyone who can reach the API can change the schedule (listed as broken in Phase 2).

### What I checked

28 tests run on the real export against a real MySQL. They cover each clash, the pair, the cap (including a cancellation making room), cancel, no-show and move, the cut-off flag, a failed move leaving nothing behind, repairing an exported row, the database refusing a clash, a Monday and an edit of the change record when I bypass the service, and 8 people racing for one slot (exactly one wins).

## Phase 4 · Reflect

### What I would build next with another week

1. **Tutor day view with changes (feature 3).** It is the second pain and the data is ready: the tutor's day is the current bookings, and "what changed since you were told" is the `booking_change` rows with `after_cutoff` true. It needs one read endpoint and a page.
2. **Today view (feature 2).** One screen for the owner: today by tutor and room. A read over the same data.
3. **Answers to the owner's questions**, before anything else is built. Questions 2 (who may change the schedule) and 5 (who pays when a tutor cancels) decide whether I need login and charging logic.
4. **Cancellation charging.** Late means under 4 hours, and a tutor-initiated cancellation is never charged. The `cancelled_by` field and timestamps for it are already stored.
5. **A way to tell the tutor.** WhatsApp, or a link to the tutor view, once the owner has chosen (question 3).
6. **A report of the export's four rule-breaks**, so Mai can resolve them by moving or cancelling them.

### What I know is weak

- **The 6-a-day cap is only enforced in code.** Anything that writes around the service (a script, hand-typed SQL) can break it. The clash rules do not have this weakness; the cap does.
- **`reservation` is derived data.** It is kept in step with `booking` by the service, not by the database. Changing a booking's status by hand would leave stale slots. I have no consistency check that compares the two.
- **Only creates are tested for concurrency.** Two simultaneous moves or cancels rely on the same unique key and the tutor lock, but I did not test them, and I did not test a deadlock between two moves.
- **No tests at the HTTP layer.** The service is tested thoroughly; the error mapping (409 codes, 400 for unknown fields) I checked by hand with `curl`.
- **The legacy tag is a blunt tool.** One text column on `lesson`, and the Monday rule has an exception for any row where it is set. The API never sets it, but a direct SQL insert could.
- **The tests need a running MySQL and clean it with Flyway `clean`.** Pointed at the wrong database, that would wipe it. There is no CI, and no Testcontainers to make it self-contained.
- **The slot grid assumes lessons start on the half hour.** True for the export, and enforced, but a centre that wants a 10:15 lesson needs a different model.
- **Student identity is a name.** Two children with the same name would be treated as one person, and a clash would be reported between them.
- **The list view runs extra queries per booking.** Fine for a day of about 30 lessons, not for a month.
- **`IMPORTED` change rows carry the pinned "now"**, so their `afterCutoff` flag is not meaningful. Only changes made through the API are.
- **No screen, no login, no notification.** These are the choices I made in Phase 2, not accidents.

### Where my AI assistant helped

I used Claude Code throughout, and it did most of the typing. I steered it and reviewed what it produced.

- **Reading the situation.** It transcribed the six brief screenshots, then checked the export with a script to find the rows that break the rules (the double-booked student, the tutor in two rooms, the seventh lesson on a Friday, the Monday lesson). I confirmed those against the CSV.
- **Drafting.** It drafted Phases 1 to 3 of this file, which I then cut down: I told it to stop asking two of its owner questions and record them as assumptions, and to drop two items from the "does not hold together" table.
- **The code and tests.** It wrote the schema, the Spring service, the API, the seed loader and the 28 tests, in the Spring Boot, JPA and MySQL stack I asked for.
- **Where it was wrong, and running it caught it:**
  - It set a Hibernate time-zone option that shifted every lesson by five hours on my machine. Fixed by running the JVM in UTC, with a test that would catch it.
  - It wrote a Docker Compose file; Compose is not installed here. Replaced with a shell script.
  - MySQL refused the trigger migration without SUPER because binary logging was on.
  - A student "pairing with themselves" hit the raw unique key instead of a readable error.
  - A failed CHECK constraint would have surfaced as a 500.

### A suggestion I threw away, and why I was right to

**Enforcing the 6-a-day cap with a database trigger, so it would have no weakness above.** It is attractive: the rule would then hold for every writer, like the clash rules.

I rejected it for three reasons:
- **It would have to count rows inside the trigger.** Under concurrent inserts a count in a trigger is the very race the tutor row lock exists to prevent, so it would need the same lock anyway.
- **The refusal would be a generic SQL error.** The receptionist would see "database error" instead of "Tutor T1 already has 6 lessons on Friday".
- **The owner has not said whether the cap can be overridden** (question 1). A trigger is hard to change and hide an exception inside; a line of code with a setting is not.

I paid for that with the weakness listed above, and I say so rather than hide it. If the owner answers "never, no exceptions", a trigger becomes the right answer.
