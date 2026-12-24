# Spec — Work in addition to the contract (T122, was T64)

> Decision **D251**, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 24/12/2026 (« always the best recommendation », « configurable per company »).
> The delays caused by the client are already in « Arrêts » (T94) and in « Argent à réclamer » (T104). This page is only for work that was done.

## 1. Purpose
The client says « casse aussi ce regard », nobody writes it, and three months later nobody can prove it. The chef de chantier writes it the same day with a photo; the office gives a price; one letter asks for all.
Roles: chef de chantier, conducteur, ingénieur and métreur write; the chef de projet and the gérant price and ask. Click budget (DS-03): 2 to open the form from the sheet of the day, about 6 to save.

## 2. Rules
- **TP1 — Photo first.** At least one photo, 5 at most. A company may make it optional.
- **TP2 — The site sees no price.** The form asks none. Prices and amounts are only for who holds « Voir les prix du client ».
- **TP3 — The same work of the same day is asked again.** Same words (accents, capitals, one letter or the small words may differ; the numbers may not), or same article and quantity, on the same chantier: HYDRA names who wrote it, the person says « C'est un autre travail ». The same record sent twice by the network is one.
- **TP4 — Who asked, and on what paper.** The name is optional (nobody asked: found on the site). Without a written order the page says so until it is joined; it can be joined at any time, also after the request.
- **TP5 — Late.** When the client has received nothing after the days of the company (7 on the first day), the line is late. HYDRA says also when the work was written days after.
- **TP6 — The price.** Of the article, when one is chosen with the same unit and its price is not provisional; else a person writes it. A line without a price is on the home page and never holds the others.
  All the priced lines of one chantier are one proposal of « Argent à réclamer », kind « Travaux en plus »; the letter carries one line for each. When it is asked the price is written for good, so a new bordereau changes nothing.
- **TP7 — Nothing is asked twice.** A work is in one request. When the request is cancelled its works wait again. « Ne pas demander » needs a reason and can be taken back. A line written by mistake is cancelled by its author or by who
  follows the market, with a reason, and never erased. After the request it cannot be changed: cancel the request first.
- **TP8 — No money is written.** What the client accepts enters the next bill, or an avenant, by hand.

## 3. What a company can change
| Setting | First day | Where |
|---|---|---|
| Days to ask the client | 7 | « Règles » of the page (right « Paramètres de l'entreprise ») |
| Photo required | yes | the same |
| Causes | six | Entreprise, « Contrôles » |
| Text of the letter | a model | Courriers, models |
| Who may write one | five roles and the gérant | Rôles, `EXTRA_WRITE` |

The 7 days are a choice of HYDRA, not a rule of the law: check the contract.

## 4. Where
| What | Where |
|---|---|
| Back | `market/extra/`: `ExtraRules` (pure), `ExtraQuery`, `ExtraService`, `ExtraSettings`, `ExtraClaims` (what `market/claim` proposes, attaches, releases), `ExtraController` `/api/extra-works` |
| Front | `features/market/extra/`: page `/travaux-en-plus` (`?travail=`, `?nouveau=<chantier>&jour=`), button on the page of a day |
| Tables (V134) | `extra_work_setting`, `extra_work`, `extra_work_file`; list `EXTRA_CAUSE`; kind `EXTRA_WORK` of `mkt_claim`; model of letter `EXTRA_WORK` |
| Rights | read `EXTRA_WRITE` or `MARKET_READ` on the chantier; write `EXTRA_WRITE`; price, drop, ask `MARKET_WRITE` |
| Tests | `market/extra/*Test`, `extra.spec.ts` |

## 5. Not done
Without network the form cannot be sent. The photos are not joined to the letter by themselves. The accepted amount does not enter the bill alone.
