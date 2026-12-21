# Cars

The Cars area shows what owning each car involves: is it legal to drive, what is coming up, what it costs, and what needs a member now.

## What to find for each car

- **Car:** make and model as `name` (like "VW Golf"), registration, year of first registration, colour, fuel, main driver.
- **Legal to drive:** road tax (due date, Direct Debit or not, yearly cost), MOT (due date, advisories), and insurance (see the `insurance` guide).
- **Breakdown cover:** save it as a BREAKDOWN policy that names the car, even when it is an add-on to the car insurance. Get the breakdown phone number, the membership number (as `policyNumber`) and what the cover includes. A member uses these when the car breaks down.
- **Running it:** mileage and the day it was read, the last service (day, mileage, garage), the next service (date or mileage).
- **Service:** look for emails from main dealers, garages and service plans (like "service due", "service reminder", "maintenance due", "booking confirmed", "invoice"). Save the service in the service fields, never as a todo: `serviceDue` with its source and basis, `serviceDueKm`, and `lastService`. A due date in the past is correct: the app shows the service as overdue. Save it even when no email shows that the service was done. A service that an email shows was done becomes `lastService`; then work out the next one.
- **Finance or lease:** kind, lender, monthly payment, start and end dates, final payment, yearly mileage limit, and the charge for each extra kilometre.
- **Todos:** unpaid parking and traffic fines, road charges (Dart Charge, ULEZ, Clean Air Zones), safety recalls, MOT failures and faults. Add each with `add_todo`, linked to the car, as the core rules say. A failed insurance payment is a todo on the policy, not on the car.
- **Sold:** if the household no longer has the car, set `soldOn`.

## Dates

Save each date in its field with a source and a basis.
- Source EMAIL: an email states the date. Basis: the sender and the day of the email, like "DVLA email, 2 Jul 2026".
- Source ESTIMATED: no email states it, so you work it out from the yearly cycle. Basis: how, like "test booked 26 Jun 2026, plus one year". Use an estimate only when it is in the future.

Yearly cycles:
- MOT: valid for one year. Due = the last test date plus one year, minus one day. The first MOT is due three years after first registration.
- Road tax: due at the end of the month before the month in which it last renewed, one year later.
- Insurance and breakdown cover: renewal = the start date plus one year, minus one day.
- Service: the last service plus one year, unless an email gives a mileage or another date.

## Discovery

- Call `hestia__list_vehicles` first, to see the cars that the household has.
- Find each car that the household has had in the last 13 months, then what "What to find for each car" lists.
- Search by registration, and by sender: DVLA, DVSA, main dealers, garages, service plans, finance companies, councils and parking firms.
- Leave insurance and breakdown cover to the Insurance discovery. Draw a picture for each car that has a colour and no picture: follow the `car-picture` guide.

## Saving

- Leave out the id: the server matches a known registration, and keeps the fields that you leave out.
- A date that a member set cannot change. Leave it out, and tell the member what you found.
- Distances in kilometres (1 mile = 1.609 km). Money in pounds.
- After you add a car, or change its name, year or colour, draw its picture: follow the `car-picture` guide.
