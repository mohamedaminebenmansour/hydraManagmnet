# Spec — « Historique » on every page (T83)

> Decision **D211** (`docs/plan-metier/39-ARGENT-LECONS.md`). Released by the owner on 23/12/2026 (« make 10 steps automatically, always the best recommendation »). Migration V106.
> The changes were already recorded by the database (F3, V61). They were readable on the purchase order only.

## 1. Purpose
« Who changed this amount, when, and what was it before? » must be answered on the page itself, by anyone who may open that page, without asking the gérant or a developer.

## 2. Rules
- **HI1 — Same right as the page.** Who may open the record may read its history; who may not gets the same answer as the page (403 or 404). No new right.
- **HI2 — Never more than the page shows.** A price, a RIB or an address that needs another right is left out for who does not have it. A RIB shows its last four figures, except to those who see it whole on the page. A password shows « changé ».
- **HI3 — One save, one entry.** Everything written in the same save (an invoice and its 12 lines) is one entry: who, when, from where, why.
- **HI4 — French words only.** Every field and every code has its word in `timeline/words.txt`. A field without a word is never shown raw: `HistoryWordsTest` fails until it has one, or until it is hidden on purpose.
- **HI5 — Before → after** for a change. For a creation, the values are folded.
- **HI6 — Newest first**, 20 saves at a time. A save of more than 30 lines shows 30 and says how many more.
- **HI7 — Read only.** Nobody can change or delete the history, not even HYDRA (V61). Undoing is done on the page, and makes a new entry.
- **HI8 — Loaded when opened**, never before: the page stays as fast as today.
- **HI9 — The journal shows it too** (T345). « Journal d'activité » adds to each line what changed in the same save, before → after, from the same words (`JournalChanges`). Who may not open the record reads « Le détail est réservé à qui ouvre la fiche »; a record without « Historique » is for the gérant. A line that has nothing to show says « Rien de plus n'est noté ». Three changes in the list, all in the panel, and the same words in Excel.

## 3. Pages and API
A closed line « Historique » at the bottom of: chantier, signalement, document, commande, réception, facture, opération, tiers, caisse ou compte, relevé de caisse, contrat de sous-traitance, marché, saisie de terrain, rôle, and « Entreprise ». A button « Historique » in the panel of a user and on the line of an article.

`GET /api/history/{kind}?id=…&page=0` → `{ saves: [{ at, userName, origin, reason, items: [{ action, target, changes: [{ field, before, after }] }], more }], hasMore }`. Kinds: `RecordKind`.

## 4. How it works
Package `timeline`: it reads the other modules, none reads it. The writing stays in `history` and in the database.
`RecordKind` says which tables make a record. `RecordGate` asks the module of the record if this person may read it. `ChangeHistoryService` reads `change_log`. `HistoryWords` reads `words.txt`.
V106 gives the lines of payments, contracts, markets, cash batches, RIBs and rights their parent record, also for the changes already recorded, so that a deleted line stays in the history of its record.

**A new column**: add its word in `words.txt`. **A new table of a record**: `hydra_enable_history('table', 'parent_id')` in its migration, its section in `words.txt`, its name in `RecordKind`. **A new page**: `<hydra-history kind="…" [id]="…" />`.

## 5. Limits
- What was typed before the history existed (V61) has no « Création »: its history starts at its next change.
- The bordereau is not in it: it has its own versions, which T87 is changing.
- Reading is not recorded here; opening a document is in « Journal d'activité ».

## 6. Test by hand
1. Open a draft invoice, change the date, save. At the bottom, « Historique »: your name, now, « Échéance », before → after.
2. Open the same invoice as a person without the right to invoices: the page and its history are both refused.
3. Remove a line of an order: the entry says « Suppression », with the article.
