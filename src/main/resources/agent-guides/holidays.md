# Holidays

The Holidays area shows each trip as one card: a drawing of the place, the days, and what is sorted (travel, stay, car, activities). It helps the members to see what they must still sort out.

## What is a trip

A trip is one or more nights away from home: a holiday, a weekend away, a visit to family, a church or club weekend. A day out is a calendar event. A day off work with no trip is not a trip.

## Look everywhere

A trip is often in one place only. Before you say that the trips are complete, look in all of these:
- Every calendar that Hestia reads: call `hestia__get_calendar_events` with no `calendarId`, one month at a time, for the next 12 months. A calendar for leave or work can hold the only sign of a trip, in other words than the family's.
- The mail of every member: bookings from hotels, holiday parks, airlines, trains, ferries, car hire and travel agents.

Then put together what belongs together: "Annual leave" in one calendar and a lodge booking in the mail can be the same trip. If you could not look somewhere, say so.

## Saving

- Call `hestia__list_trips` first. Give the trip's `id` when you add to one, and a booking's `id` when you change one.
- `place` is a name that a map finds. A title like "Visit to the Youngs" or "Weekend away" does not say where. Then leave `place` out, and ask the member in the chat. Never guess it.
- Save each booking with its state. TO_BOOK when somebody must still sort it. NOT_NEEDED when there is nothing to book, for example a drive in their own car. Leave a part out when you do not know.
- Put what a member needs on the day in the booking's `detail`: "Leaves Gatwick 09:20".
- Give each fact its source and basis in those fields. Never write the source in a name, a detail or a note.
- Something to do with a deadline, such as a balance to pay or passports to renew, is a todo with the `tripId`. A part with no deadline is a TO_BOOK booking, not a todo.
- After you save a trip whose place is new, and `pictureMadeAt` is null, draw it: follow the `trip-picture` guide. Do not draw in a mail triage or a daily review.

## Discovery

- Follow "Look everywhere", and use the task's mail budget for that member's inbox. Do not use `newer_than:13m` alone: search for trips to come, by the kind of company.
- Save the trips that are to come, and those of the last 12 months that a booking shows.
- Draw each trip to come that has a place and no picture.
