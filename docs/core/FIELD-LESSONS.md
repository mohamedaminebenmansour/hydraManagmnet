# General lessons for HYDRA (no real names, no real amounts)

Lessons from a study of the real records of one hydraulic-works site (cash book, payment vouchers, the site's daily report).
The records stay private; this file keeps only general rules. Every company, person and project here is **invented**
(SOC-A = the company doing the work, SOC-B = the main contractor, ST-1/ST-2 = subcontractors, FRN-1 = a supplier, PRJ-1 = a site).
Rule for editing this file: no real name, no real amount, no file name from the study.

## Lesson 1 — The site record is the best evidence; build on it
On PRJ-1 the site team kept a daily workbook: machine hours per day, sand trucks per delivery, purchase orders.
Matched line by line with the payments, machine pointage agreed exactly on most machines.
The weak points were in the office: how payments were booked, not what was done on site.
→ **HYDRA: the site's daily entries (pointage, deliveries) are the source documents; payments are generated from them.**

## Lesson 2 — Advances are where money leaks
Two machine owners received an advance during the month. The site's monthly total did not include it, and the month-end payment was the full amount.
→ **An advance is a document linked to a supplier and a period. Every later payment to that supplier shows « minus open advances ». An advance never closed is on a list.**

## Lesson 3 — A payment must name what it pays
One sand payment was booked to ST-2 while the trucks were logged to ST-1. Since sand is deducted from the subcontractor's account, one ST paid for the other's sand.
→ **A payment line points to the delivery / pointage / invoice it settles. HYDRA refuses a payment to ST-2 for a delivery logged to ST-1.**

## Lesson 4 — « Possible double payment » needs the delivery side
Pairs of bons with the same text and amount a few days apart looked like doubles. The site log showed enough deliveries for both.
→ **Duplicate detection compares payments with deliveries, not payments with payments.**

## Lesson 5 — Typed totals lie
Summary boxes and SUBTOTAL headers were not updated or skipped hidden rows; the lines were right.
→ **No typed total anywhere. Every total is computed from the lines.**

## Lesson 6 — A bon written early must be versioned
A bon said « hours up to day 24 »; the month's full hours were paid. Paper and bank disagree, with no trace of why.
→ **The bon is generated from the pointage; if the amount changes, a new version with the reason.**

## Lesson 7 — Link documents by id, not by file path
The purchase-order register linked each BC to its invoice by a path in a shared drive. Half the chain was missing, one supplier never had an invoice linked, and two BC numbers were used twice.
→ **BC → BL → invoice → payment linked by document ids; BC numbers unique per project; a screen shows each BC's stage (ordered, delivered, invoiced, paid).**

## Lesson 8 — Deliveries without a price
Trucks delivered and logged without a price were not yet billed; they will come back later as a surprise.
→ **A « to be priced » list for every delivery without a price.**

## Lesson 9 — Read every record before designing screens
Two workbooks (the cash book and the site report) answered questions that interviews had left open. Read the records first; build the model from what the records really contain.
