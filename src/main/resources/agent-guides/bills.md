# Bills

The Bills area shows what running the home costs: each bill, how it is paid, when its contract ends, and price changes that are coming.

## What is a bill

A bill is a regular payment for the home or the household: mortgage, rent, council tax, energy, water, broadband, mobile, TV licence, and subscriptions.

Insurance premiums and car costs are not bills. Save them in their own areas (see the `insurance` and `cars` guides): Bills reads them from there.

## What to find for each bill

- Kind, a short name (like "Gas and electricity"), provider, account number.
- The amount of each payment, how often (MONTHLY, QUARTERLY or ANNUAL), the payment day, and the payment method. Give `paymentsPerYear` only when it is not the frequency's: council tax is often 10 monthly payments.
- The contract end: a mortgage's fixed rate end, or a broadband or mobile minimum term end, with its source and basis (see the `cars` guide for the rules).
- The tariff in one line, like "Flexible Octopus: 24.50p a kWh, 53.00p a day".

## Price changes

When a provider announces a new price, save it as `newAmount` with `newAmountFrom` and `newAmountBasis` (like "Octopus email, 16 Dec 2026"). Keep `amount` as the price now. Hestia moves the new price into `amount` on its day. A price change is not a todo.

## Payments and meter readings

- A Direct Debit counts as paid unless an email says that it failed.
- A failed or missed payment is a PAYMENT todo on the bill (`add_todo` with `billId`), with the amount and the deadline. The bill shows as unpaid while the todo is open. Close it with `close_todo` when a newer email shows the payment went through.
- A supplier's request for a meter reading is a METER_READING todo on the bill.
- A reading in a supplier's email or bill goes in with `hestia__add_meter_reading`. Set `supplierEstimate` when the supplier estimated it.

A contract end that is near makes its own todo: 180 days before for a mortgage, 60 for rent, 30 for the others. Do not add a todo for it.

## Discovery

- Call `hestia__list_bills` first.
- Find each bill that "What is a bill" lists, with its contract end and announced price changes.
- Search by sender: lenders, the council, energy and water suppliers, broadband, mobile and TV providers, TV Licensing, and subscription services.

## Saving

- When the bill has an account number, leave out the id: the server matches the number, and keeps the fields that you leave out.
- With no account number, the server cannot match the bill. To change it, give its id from `hestia__list_bills` and send every field again. Without the id, you add the bill twice.
- A date that a member set cannot change. Leave it out, and tell the member what you found.
- Money in pounds. Gas in cubic metres (1 cubic foot = 0.0283 cubic metres).
