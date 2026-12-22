# 1 — Opinion on the founder review

Date: 22/12/2026. Checked on `main` at `7febb6e`. An outside AI reviewed the project; this is the answer to it.

**The strategy is right: start from money and make data entry easy for each role.** HYDRA now needs a real month on one
site more than another module. Three things stand before that month: a private repository, a tested backup, and the site
data that HYDRA cannot record yet.

## Where HYDRA stands

| Area | Honest answer | Evidence and gaps |
|---|---|---|
| Backend | Most core APIs are implemented | Order, delivery, invoice, payment, bank, cash count and month close exist. Issuing invoices, the main-contractor account and withholding tax on subcontractor payments are not finished |
| Screens | Most modules are usable | Every menu page opens on computer and phone in the automatic test. That test does not click through forms |
| Testing | Automated tests, no real workflow test | About 750 backend and 215 screen tests, all on invented data |
| Deployment | A test environment | No restore test is recorded |
| Real users | None recorded | No trial has started in `TASKS.md` |

## The outside review

**Agreed**
- One real project beside Excel for a month, with every difference explained.
- A restore of the database **and** the files is tested before real money goes in.
- Mobile stays frozen; tenders and the main-contractor account wait.
- The margin is not shown as final: salaries and own machines are not counted, so it looks too good.

**Out of date or wrong**
- It says invoices can be issued. They cannot yet: step S1 of T35 adds the client address and lists what is missing.
- It asks for tests of company separation and rights. Many exist and run on every pull request. A manual try with real roles is still useful.
- Its dates (2 to 3 months to a pilot, 9 to 15 months to ten companies) are guesses without sales information.

**Missed**
- Machine hours and workers' days: HYDRA has nowhere to record them.
- The starting position: banks and cash boxes have an opening balance, but none was found for a subcontractor or client account on a site already running.

## Minimum data, easiest way and benefit, by role

The owner's sentence is the test for V1: « I need data, so make it easy to give ». The office roles pass it best. The site
roles hold the first piece of information and get the least back.

| Role | Minimum to give | Easiest way | What they get back | Missing today |
|---|---|---|---|---|
| Site manager | Photo of the ticket or delivery note, amount. Each day: work done, machines, workers | Photo first; site and date already filled | Tickets accepted and cash refilled, no monthly dispute | No machine or worker days. No list « accepted, refused, still to justify » on the home page. Needs internet |
| Storekeeper | What came in, what went out, for whom | Pick the order, type what the paper says | Proof when material is missing | No ready-made role; the buyer's role is used |
| Buyer | Supplier, site, articles, price | Known price proposed from past orders | Sees what is late, unpriced or billed too high | Little; this part is good |
| Site or project engineer | Quantity measured per article | Type only this period; HYDRA adds the total | Subcontractor statement and client décompte without Excel | Accepted site quantities are not proposed in the subcontractor form, so they are typed again |
| Finance | Invoice number, date, total; who is paid; bank file | Start from the order or invoice; import the bank statement | Fewer lost papers, faster matching | Several bank and tax rules wait for answers (`docs/plan-metier/52`) |
| Accountant | Confirm tax rates and rules once | One list of questions | One monthly file with its proofs | Answers on withholding, invoices, stamp duty |
| Owner | Approve or refuse; a few limits | Decide from the home page | Cash, debts, gaps and forecast | Figures are only as good as the rows above |
| Subcontractor | Agree on the measured quantity | Receives a one-page PDF statement | Knows what is earned, deducted and left | No access of their own; fine for V1 |

**Two changes would bring the most data:**
1. **A one-minute daily site sheet.** Yesterday's machines and workers are already listed; the site manager corrects the hours.
2. **« My tickets and my advance »** on the site manager's home page. This is the benefit that brings them back. Keep the
   present rule that hides the box balance before a count.

**Caution:** never copy a site quantity into the client's signed décompte. They are two independent proofs, and comparing
them is what finds errors.

## The rule for V1: every payment has a reason

HYDRA follows it in part:
- Every payment needs a site and an approval.
- Material and rental payments without an invoice need a delivery number or a written reason.
- A supplier payment without an invoice asks for a reason on the screen, and is counted at month close.
- Other payments, such as a salary or a miscellaneous cost, can pass with no linked document or reason.

Proposal, without blocking people: each payment names one source (invoice, subcontractor account, delivery, salary, tax,
advance, refund or cash ticket). « No document » stays possible, with a reason. The owner sees one figure each month: the
share of money paid with a source.

## The trial succeeds if

- Bank and cash balances match the statement and the count, and every difference with Excel is explained. Excel can be wrong.
- The site manager records entries on most working days without a reminder.
- Five timed tasks are faster than before (`docs/plan-metier/51-QUESTIONS-ARGENT-PATRON-ET-BUREAU.md`, part F).
- At least 90 % of the money paid has a named source (proposed target).

**After the trial:** the new forecast screen, tenders, the main-contractor account, more dashboards, the visual redesign, mobile.
