# « Chercher… »: one box for everything (T242, T243, D320)

Who gains: the office and finance. « Which payment is cheque 7788? » took the right page, then its search. Now: Ctrl K, 7788, Entrée.

| Rule | |
|---|---|
| **CP1** | Two letters at least. Found: payments, invoices, orders, deliveries, letters, contracts, client markets, suppliers and other parties, articles of the catalogue, documents (title or reference, T309); and the pages and chantiers as before |
| **CP2** | By number, number of cheque or voucher, reference, name (without accents for a party), or **the exact amount**: « 1 234,500 » finds the payment and the invoice |
| **CP3** | **Each kind asks the right and the chantiers of its own list.** What a page refuses is never named here, not even « one result hidden ». A document asks the rights of its folder |
| **CP4** | Four of each kind, the newest first. More letters are quicker than a long list |
| **CP5** | No amount in the result: a phone is read over a shoulder |
| **CP6** | When the server does not answer, the pages are still found and the box says it |
| **CP7** | Before a word is typed: the last six pages opened on this device by this person. Names only. Erased when they sign out |

Not found here on purpose: requests, tickets and voices of the site (their own rules of privacy), and people.
Code: back `find/RecordFinder`, `GET /api/find?q=`; front `features/shell/page-finder.component.ts`, `core/recent-pages.ts`. Tests: `RecordFinderTest`, `finder.spec.ts`. A new kind = one line in `RecordFinder.KINDS`, with the right of its list.
