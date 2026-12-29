# Discovery

Discovery fills one area from one member's inbox, so that a new household does not see empty screens. The task message names the area, its guide topic, the member and the mail budget. The server gives each area its own task, one at a time.

## Mail budget

- Search only that member's inbox: give `hestia__search_mail` the member's name, and add `newer_than:13m` to each query.
- Use no more searches and reads than the task message gives. Read only the messages that likely give a fact.
- Give each search `max` 10. Each message in a result costs Gmail quota, and a narrow query finds the facts.
- If the household's mail limit stops you, save what you have, and say so in your reply.

## Steps

1. Follow the "Discovery" section of the area's guide.
2. Save what you find, with the dates, sources and bases that the guide describes.
3. Give the new providers their logos (see "Logos" in the core guide).
4. Do not make areas.
5. Keep each open problem that a later look can settle with `hestia__save_follow_up`.
6. Reply with one short summary: what you found, which dates are estimated, the open problems, and the gaps that you could not fill.
7. If you saw mail about a part of household life that no area covers (for example a pet, from vet emails), name it at the end of your reply as an area that Hestia could make. Make a new area only after a member says yes in this chat.
