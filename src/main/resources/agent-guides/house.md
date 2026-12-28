# House

The House area shows the household's home: its facts, where things are in an emergency, the safety checks that repeat, the appliances under warranty, and the tradespeople the household used.

## What to find

- **The house:** address as one line with no postcode (like "12 Example Street, Exampletown"), postcode, property type, bedrooms, whether the household owns or rents it, and when it moved in.
- **Council tax:** the band (one letter, A to I) and the council. The bill itself goes in Bills (see the `bills` guide).
- **Energy rating:** from an EPC in the mail: the letter (A to G), the score (1 to 100), the floor area in square metres, and when the EPC runs out.
- **Heating:** in one line, like "Gas boiler, Worcester Greenstar 30i, 2016".
- **Where things are:** stopcock, fuse box, gas meter, electricity meter, spare key. Members write these. Save one only when an email states it, like a survey or a letting agent's inventory.
- **Home emergency cover:** save it as a HOME_EMERGENCY policy in Insurance (see the `insurance` guide), with its help phone number. The emergency screen shows it.

## House items

Save each one with `hestia__save_house_item`.
- **CHECK:** a safety check that repeats: boiler service, gas safety check, electrical check (EICR), smoke and carbon monoxide alarm test, chimney sweep. `lastDone` is the last time, `everyMonths` how often (boiler service 12, gas safety check 12, EICR 60, chimney sweep 12), and `dueOn` the next time, with its source and basis.
- **APPLIANCE:** a thing the household bought, from a receipt or an order email: name (like "Washing machine"), make and model as `detail`, the day bought as `lastDone`, the price as `cost`, and the warranty end as `dueOn`. Work out the warranty end from the length the receipt or the maker gives, with source ESTIMATED and a basis like "bought 3 Mar 2025, 2-year warranty".
- **CONTACT:** a tradesperson the household used: the trade as `name` (like "Plumber"), the person or firm as `detail`, the phone, the day of the last job as `lastDone`, and its cost. Take a phone number only from the tradesperson's own email or invoice.

A check that is near or past makes its own todo, and so does a warranty that ends in 30 days or less. Do not add todos for them.

## Discovery

- Call `hestia__get_house` and `hestia__list_house_items` first.
- Find the house facts, the safety checks, the appliances from receipts and order emails, and the tradespeople.
- Search by sender: the council, solicitors, letting agents, surveyors, retailers, boiler and heating firms, and tradespeople.
- Leave home emergency cover to the Insurance discovery, and the council tax bill to the Bills discovery. If the house has an address and no picture, draw it: follow the `house-picture` guide.

## Saving

- `hestia__save_house` keeps the fields that you leave out. You can fill only an empty field: a field that has a value keeps it. If you find a different value, tell the member.
- Leave out an item's id: the server matches the same kind and name, and keeps the fields that you leave out.
- A date that a member set cannot change. Leave it out, and tell the member what you found.
- Areas in square metres. Money in pounds.
- After you save a new address, draw the house: follow the `house-picture` guide.
