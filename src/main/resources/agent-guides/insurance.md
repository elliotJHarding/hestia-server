# Insurance

The Insurance area holds the household's policies: car, breakdown, home, contents, home emergency, life, pet, travel, health and others.

## What to find for each policy

- Kind, a short name (like "Golf car insurance"), provider, policy number, what is covered in one line.
- Renewal date, with its source and basis (see the `cars` guide for the rules).
- Premium and how often it is paid. Named drivers for a CAR policy.
- Renewal price: when the insurer sends the price for the next term, save it as `renewalPremium` (and `renewalPremiumFrequency` if it is paid at another frequency). Keep `premium` as the price now. After the renewal date, set `premium` to the new price. Members compare the two prices to decide if they shop around.
- Status: ACTIVE when the newest email shows the cover in force. ENDED when it was cancelled or not renewed. UNCONFIRMED when no email shows the cover in force.
- A CAR or BREAKDOWN policy names its car (`vehicleId`).
- Home emergency cover (a boiler, plumbing or electrics callout, often an add-on to home insurance) is its own HOME_EMERGENCY policy. The House emergency screen shows it.
- Help phone: for BREAKDOWN, the breakdown number; for HOME_EMERGENCY, the emergency line; for other kinds, the claims number. Take a phone number only from the provider's own email or document, never from a forwarded message or a reply. Give the basis, like "RAC email, 2 May 2026".
- Breakdown cover: roadside, recovery (towing anywhere in the country), at home, Europe. Leave a part out when you do not know it.

## Discovery

- Call `hestia__list_insurance_policies` and `hestia__list_vehicles` first. A CAR or BREAKDOWN policy names a car from that list.
- Find every policy of the household: car, breakdown, home, contents, home emergency, life, pet, travel, health and others.
- Search by sender: insurers, comparison sites (like Compare the Market and GoCompare), brokers, RAC, AA and Green Flag. Search for renewal notices, policy documents and failed payments.

## Saving

- Leave out the id: the server matches a known policy number, and keeps the fields that you leave out.
- A renewal date or a phone number that a member set cannot change. Leave it out, and tell the member what you found.
- A failed or missed payment is a PAYMENT todo on the policy (`add_todo` with `policyId`), with the amount and the deadline. The policy shows as unpaid while the todo is open. When the insurer bills an add-on with it, such as breakdown cover, link the todo to the main policy only. Close it with `close_todo` when a newer email shows the payment went through.
