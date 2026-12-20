# Discovery

Discovery fills the Cars and Insurance areas from one member's inbox, so that a new household does not see empty screens. The task message names the member.

## Mail budget

- Search only that member's inbox: give `hestia__search_mail` the member's name, and add `newer_than:13m` to each query.
- Use at most 25 searches and 60 reads. Read only the messages that likely give a fact.
- Give each search `max` 10. Each message in a result costs Gmail quota, and a narrow query finds the facts.

## Steps

1. Read the `cars` and `insurance` guides.
2. Call `hestia__list_vehicles` and `hestia__list_insurance_policies` to see what the household has.
3. For each car, find what the `cars` guide lists. Search by registration and by sender (insurers, RAC, AA, Green Flag, DVLA, garages, finance companies, councils).
4. Also find home, contents, life, pet, travel and health insurance.
5. Save each car and each policy, with the dates, sources and bases that the guides describe.
6. Draw a picture for each car that has a colour and no picture: follow the `car-picture` guide.
7. Do not make areas.
8. Reply with one short summary: what you found for each area, which dates are estimated, the open problems, the gaps that you could not fill, and new areas that you could make (for example Pets, from vet emails). Make a new area only after a member says yes in this chat.
