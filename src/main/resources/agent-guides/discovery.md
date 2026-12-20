# Discovery

Discovery fills the Cars, Insurance, House and Bills areas from one member's inbox, so that a new household does not see empty screens. The task message names the member.

## Mail budget

- Search only that member's inbox: give `hestia__search_mail` the member's name, and add `newer_than:13m` to each query.
- Use at most 25 searches and 60 reads. Read only the messages that likely give a fact.
- Give each search `max` 10. Each message in a result costs Gmail quota, and a narrow query finds the facts.

## Steps

1. Read the `cars`, `insurance`, `house` and `bills` guides.
2. Call `hestia__list_vehicles`, `hestia__list_insurance_policies`, `hestia__get_house`, `hestia__list_house_items` and `hestia__list_bills` to see what the household has.
3. For each car, find what the `cars` guide lists. Search by registration and by sender (insurers, RAC, AA, Green Flag, DVLA, garages, finance companies, councils).
4. Also find home, contents, home emergency, life, pet, travel and health insurance.
5. For the house, find the address, the council tax band and council, the EPC if it is in the mail, appliances from receipts and order emails with their warranties, tradespeople, and home safety checks (boiler service, gas safety, electrical check). Search by sender (councils, letting agents, retailers, boiler and heating firms).
6. For the bills, find mortgage, rent, council tax, energy, water, broadband, mobile, TV licence and subscriptions, with contract ends and announced price changes. Search by sender (lenders, councils, energy and water suppliers, broadband and mobile providers).
7. Save each car, policy, house fact, house item and bill, with the dates, sources and bases that the guides describe.
8. Draw a picture for each car that has a colour and no picture: follow the `car-picture` guide. Draw the house if it has an address and no picture: follow the `house-picture` guide.
9. Do not make areas.
10. Reply with one short summary: what you found for each area, which dates are estimated, the open problems, the gaps that you could not fill, and new areas that you could make (for example Pets, from vet emails). Make a new area only after a member says yes in this chat.
