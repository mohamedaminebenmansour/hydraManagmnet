# Module « Factures émises » (`sales`)

> **Status: step S1 built (22/12/2026, V92): client address, missing mentions, shared words. The invoice itself (S2) is not coded.** Decision **D170** (`39` §9.3). Written on the owner's words of 22/12/2026 (« make the 3 next steps
> automatically and take best recommendation as expert »): the recommended option is written everywhere, and the points only the accountant can
> settle are in §13. **S2 starts when K-07, K-08, K-10, K-11, K-12 and K-14 (`52`) are answered.** All names and amounts here are invented.

## 1. Purpose
The company sends its client an invoice that says exactly what the issued décompte says, with a number that is never used twice, all the
required mentions, and an amount in words that matches the figures. Phase 7–8 of the project (`docs/product/VISION.md` §3). It closes field
lessons B1 to B6 (`docs/core/FIELD-LESSONS.md` part B) and prepares B7 (electronic invoice).

## 2. Today (before HYDRA)
Each invoice is a Word or Excel file copied from the last one. Seen on real records: the invoice is calculated backwards from the money
received; the same number on two invoices; an invoice changed after it was given; totals one millime off; missing unit price, address or tax id;
words typed by hand.

## 3. Roles and routines
| Role | Daily | Weekly | Monthly | Yearly |
|---|---|---|---|---|
| Chef de projet | — | — | Issues the décompte (exists, T27), then « Préparer la facture » | — |
| Gérant | — | — | Reads and issues the invoice | — |
| Finance | Finds an invoice by number or client | Which décomptes have no invoice yet | Excel of the month for the accountant | Checks the first number of the year |
| Comptable externe | — | — | Reads and exports | Reads the full series |

## 4. Permissions
| Permission | Libellé FR | Default roles |
|---|---|---|
| `SALES_INVOICE_READ` | Voir les factures émises et les avoirs | Gérant, Direction, Finance, Comptable externe, Chef de projet |
| `SALES_INVOICE_WRITE` | Préparer une facture ou un avoir | Gérant, Finance, Chef de projet |
| `SALES_INVOICE_POST` | Émettre une facture ou un avoir (numéro définitif) | Gérant |

`INVOICE_READ` and `INVOICE_WRITE` already exist for **supplier** invoices: never re-use them here. A role « Chantiers affectés » sees the
invoices of its chantiers only (`hydra_sees_project`). The same person may prepare and issue: a company of two people must be able to work.

## 5. Records
| Table | Fields | Notes |
|---|---|---|
| `sal_invoice` | kind `INVOICE` / `CREDIT`, status `DRAFT` → `ISSUED`, `decompte_id`, `credits_id` (the invoice an avoir corrects), project, client, number, `issued_on`, ht, vat_rate, vat, stamp, ttc, words, reason (avoir), snapshot of the issuer and of the client, PDF key and its sha-256 | Draft: no number. Issued: every column frozen by a trigger |
| `sal_invoice_line` | position, article n°, designation, unit, quantity, unit price HT, amount HT | Copied at issue, then frozen |
| `sal_settings` | first number of the year already used outside HYDRA, stamp amount, payment terms, extra mentions | One row per company |

Changes to existing data: `party` got `address`, `city` and `rne` (V92; same name as `company_profile.rne`). The company record already has name, tax id,
RNE, address, bank and RIB. Money `numeric(18,3)`, `org_id` and row security on each table, history on each table.
The migration number is the next free one on the day of coding.

Transitions: `DRAFT → ISSUED`, or the draft is dropped (it had no number, so no gap). There is no « annulée » status to click:
an invoice is « Annulée par avoir » when issued avoirs cover all of it. This is calculated, never stored.

## 6. Rules and calculations
- **IF1 — Source.** An invoice comes from one **issued décompte**. Never from a payment (MK7, B1), never from nothing. One living invoice per
  décompte: a second one is possible only after the first is fully covered by an avoir.
- **IF2 — Same money as the décompte.** HT = line C, TVA = line D, both read from the frozen décompte, not calculated again. TTC = C + D + timbre.
- **IF3 — Lines.** One line per article with a quantity in the period: quantity × price of the décompte, rounded to the millime (half up).
  If prices changed (avenant), Σ lines may differ from C: the difference is one line, « Régularisation de prix sur les travaux déjà décomptés ».
  It is shown, never hidden inside another line.
- **IF4 — Number.** Taken when issuing, inside the same transaction, from the existing gap-free counter (`DocumentNumbering`, F8): `FA-2027-0001`; avoirs
  have their own series `AV-2027-0001` (K-10). Nobody types it. If issuing fails, the number goes back.
- **IF5 — First year.** A company that starts HYDRA in the middle of a year gives the last number it already used, **once**, before the
  first issue of that year. After the first issue the setting is locked. Without this, HYDRA would re-create numbers that clients already hold (B2).
- **IF6 — Dates follow numbers.** The date is today by default. It cannot be in the future, before the end of the décompte's period, before the last issued invoice of the
  same series, or in a closed month.
- **IF7 — Mentions.** Issuing is refused while a required mention is missing, and the screen gives the list with a link to each place to fix.
  Issuer: name, tax id, address, RC/RNE, bank and RIB. Client: name, address, tax id. Invoice: date, unit prices HT, TVA rate, timbre, payment
  terms, market reference, décompte number and period. Exact list: K-08.
- **IF8 — Words.** « Arrêtée la présente facture à la somme de … » is written by the function that already prints the bons de paiement
  (`common/AmountInWords`, moved in S1). Nobody writes a second one (T36 uses it too).
- **IF9 — Frozen.** Names, address, tax id, RIB, lines, words are **copied** at issue. A client who moves later does not change an old invoice.
  The PDF made at issue is stored with its sha-256 and the same file is served every time (B3).
- **IF10 — Correction = avoir.** An avoir names the invoice, gives a reason and has its own number. Step 1 allows only a **full** avoir; the
  décompte can then be invoiced again. A décompte whose period is negative makes a **partial** avoir on an earlier invoice of the same market,
  never above what is left of it.
- **IF11 — No second debt.** « Reste à encaisser » stays Dû − Encaissé of the market (MK3). An invoice adds nothing to it. The one exception to
  decide is the timbre (K-12): it is in the invoice and not in the décompte.
- **IF12 — Taxes kept by the client.** Retenue de garantie, retenue à la source and TVA retenue are not subtracted in the invoice total. By
  default the invoice shows the TTC only (K-11); the net to pay stays on the décompte.

**Example (numbers of MK2, timbre 1,000).** Each row is a test.

| | Décompte n°1 | Décompte n°2 |
|---|---|---|
| Lines | 400 ml × 20,000 = 8 000 · 2 u × 500,000 = 1 000 | 600 ml × 20,000 = 12 000 · 8 u × 500,000 = 4 000 |
| HT (C) | 9 000,000 | 16 000,000 |
| TVA 19 % (D) | 1 710,000 | 3 040,000 |
| Timbre | 1,000 | 1,000 |
| **TTC** | **10 711,000** | **19 041,000** |
| Words | Dix mille sept cent onze dinars | Dix-neuf mille quarante et un dinars |

Price change (IF3): if the pipe goes to 21,000 before n°2, then A = 1 000 × 21 + 10 × 500 = 26 000 and C = 26 000 − 9 000 = 17 000. The lines give
600 × 21 + 4 000 = 16 600. « Régularisation de prix » = **400** (the first 400 ml × 1,000). Without this line the invoice would not add up.

## 7. Controls
| Control | Mode | Message FR |
|---|---|---|
| Mention manquante | BLOCK (at issue only) | « Il manque : adresse du client, RIB de la société. Complétez avant d'émettre. » |
| Décompte déjà facturé | BLOCK | « Ce décompte a déjà la facture FA-2027-0004. Faites un avoir pour la remplacer. » |
| Date avant la dernière facture | BLOCK | « La dernière facture est du 12/01/2027 : la date ne peut pas être avant. » |
| Premier numéro inconnu | BLOCK (first issue of the year) | « Quel est le dernier numéro déjà utilisé cette année ? Mettez 0 si aucun. » |
| Décompte émis sans facture | INFO, home of Finance and Gérant | « 2 décomptes émis n'ont pas encore de facture. » |
| Facture électronique | INFO until K-07 is answered | « Vérifiez avec votre comptable si cette facture doit passer par El Fatoora. » |

## 8. Screens
- **« Factures émises »** (`/factures-emises`, tab in « Argent »). Columns: N°, Date, Client, Chantier, Décompte, HT, TVA, Timbre, TTC, État (Brouillon, Émise,
  Annulée par avoir). Filters: period, client, chantier, état, kind. Search, total of the filtered rows (avoirs count as minus), « Exporter Excel ».
  Amounts are not added to « Reste à encaisser » anywhere.
- **Market page, tab « Décomptes »**: each issued décompte shows its invoice number, or the button « Préparer la facture ».
- **Invoice page**: the paper as it will print, and beside it the check list of IF7. Main action « Émettre », with a confirmation that says the number
  becomes final. After issue: « Télécharger le PDF », « Faire un avoir ».
- **Clicks**: from the décompte, « Préparer la facture » → « Émettre » → confirm: **3 clicks, 0 field typed**.
- Phone: read and download only.

## 9. Excel in / out
Out: the list; one row per invoice and per TVA rate for the accountant. In: nothing. Old invoices are not imported: only the last number is asked (IF5).

## 10. Links to other modules
Reads `mkt_*` through a query of the market module, `company_profile`, `party`, closed months. Writes only `sal_*`. Never `cash_pot`, `cash_movement` or `ctl_*`.
Events `SALES_INVOICE_ISSUED`, `SALES_CREDIT_ISSUED`. No automatic e-mail to the client.
« Pack pays »: the electronic format is an export behind an interface (`45` §4.5), so another country or no obligation at all changes nothing here.

## 11. Steps (one branch each)
| # | Content | Migration | Tests | Waits for |
|---|---|---|---|---|
| S1 **done** | `common/AmountInWords`; client address, city, RNE (`cash/PartyAddressService`); « il manque » on the market page (`market/InvoiceMentions`) | V92 | `VoucherPdfTest` (words), `InvoiceMentionsTest`, `MarketTest`, `PartyDuplicateTest` | nothing |
| S2 | Invoice from a décompte, number, freeze, PDF, list, Excel, first number of the year | yes | the example, price change, two issues at the same time, rollback gives the number back, other company sees nothing, frozen row | K-08, K-10, K-11, K-12 |
| S3 | Avoir (full, then partial for a negative décompte) | — | cover, re-invoice, never above the rest | S2 |
| S4 | Electronic invoice: TEIF file, manual deposit, reference and QR on the PDF | yes | file against the official schema | K-07 |
| later | Invoice for the start advance (K-14), share of a groupement, re-invoicing, machine rental (`45` §4.4 B2–B4) | | | owner |

If K-07 says that electronic invoicing already applies, **S4 comes with S2**: a paper invoice alone would not be the legal one.

## 12. Acceptance (by hand, in French)
1. Marché de l'exemple, décompte n°1 émis → « Préparer la facture » : HT 9 000,000, TVA 1 710,000, timbre 1,000, **TTC 10 711,000**, montant en lettres juste.
2. Client sans adresse : « Émettre » est refusé et dit ce qui manque. Compléter, puis émettre : numéro `FA-…-0001`.
3. Changer l'adresse du client, télécharger de nouveau : le PDF est le même.
4. Une deuxième facture du même décompte est refusée. Avoir total, puis nouvelle facture : `AV-…-0001` et `FA-…-0002`.
5. « Reste à encaisser » du marché n'a pas changé entre 1 et 4 (hors timbre, selon K-12).

## 13. Open questions (accountant, `52`)
| # | What it changes | Default written here |
|---|---|---|
| K-07 | Electronic invoice compulsory for works? | Not assumed. S4 ready to move up |
| K-08 | Exact list of mentions | The list of IF7 |
| K-10 | One series per year? Avoirs apart? | Yes and yes |
| K-11 | Show withholdings and net on the invoice? | No, TTC only |
| K-12 | Is the timbre due on invoices to public clients, and is it added to what the client owes? | 1,000 on the invoice, shown apart, not added to the market account |
| K-13 | Is the décompte itself accepted as the invoice (« décompte valant facture »)? | No: a separate invoice. If yes, S2 numbers the décompte PDF instead |
| K-14 | Does the start advance need its own invoice, with TVA? | Not made by HYDRA before the answer |
