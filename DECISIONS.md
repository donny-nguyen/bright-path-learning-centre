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
