# 4. One place to type, one truth to read

22/12/2026. Checked in the code of `main` at `68fec68`.

## Two rules

1. **A fact is typed once**, by the person who sees it first. Every other page reads it.
2. **A figure has one calculation**, on the server. Two pages that show it use the same one.

## Money: this is already well built

| Question | Answer in the code |
|---|---|
| How many forms to pay, receive or transfer? | **One** (`features/cash/operation`): « Payer », « Encaisser », « Transférer » |
| How many ways to write money on the server for this form? | One: `OperationService` uses the existing payment and cash services |
| Can a double click pay twice? | No: one key per form |
| Where does the balance come from? | The lines of the accounts, not a typed number |

Three other entries exist, for good reasons: the **site ticket**, checked in a relevé; the **bank line** that has no operation yet; the **decision on a cash gap**.
Do not merge them into the form: the person and the proof are different.

## What is still missing

| # | Gap | Effect | Proposal |
|---|---|---|---|
| 1 | From a box, a party or a site, the money form opens as a **page**; from an invoice it opens as a **panel** | The person loses the list | The panel everywhere. The piece exists (`pay-panel`) |
| 2 | The button has several names and places | People search | One « + Opération » at the top, always the same, for those who have the right |
| 3 | After saving, the person does not see **where the money went** | Doubt, then a second check | « Où c'est allé » with links (`hydra-chain`) |
| 4 | Four pages show balances | They can be read on different days or filters, and seem to disagree | One page « Comptes »; the others link to it |
| 5 | A quantity accepted on site is typed again in the subcontractor's attachement | Double work, differences | Proposed beside the signed quantity; a person confirms |
| 6 | The supplier is free text in the site entry | The office searches again | Usual suppliers of the site as buttons, « Autre » last |
| 7 | The unit of a work entry is free text | Quantities cannot be added | Choice among the units of the site's bordereau |
| 8 | Two old server addresses, `POST /api/cash/movements` and `/submit-payment`, are called by no page | A second door that nobody watches | Check the mobile application, then close them |
| 9 | « Contrôle Excel » lives beside HYDRA | Two truths | End date: two closed months without a difference |

## Each fact: where it is typed, where it is read

| Fact | Typed once by | In | Read in |
|---|---|---|---|
| Order | Buyer | Nouvelle commande | Site, reception, invoice, forecast |
| Delivery | Site manager (photo), completed by the office | Saisie de terrain | Stock, invoice comparison, costs |
| Invoice | Finance | Nouvelle facture | À payer, forecast, supplier, costs |
| Payment | Finance | The money form | Box or bank, invoice, supplier, site cost, bank matching |
| Transfer | Finance | The money form | Both accounts; the receiver confirms |
| Site ticket | Site manager | Bon de caisse | Relevé, box, site cost, person's advance |
| Work done | Site manager | Travail réalisé | Progress, then **proposed** to the attachement |
| Signed quantity | Métreur | Attachement | Subcontractor's account, control of the client's market |
| Décompte | Project manager | Marché client | « On nous doit », margin, forecast |
| Bank line | The bank's file | Import | Matching, proof of the balance |
| Person, rights | Gérant | Utilisateurs | Every approval |

**One exception, on purpose**: the client's décompte never takes the subcontractor's quantities alone. The difference between the two is a control.

## The path of a payment, as the person should see it

1. Finance opens « À payer » and touches the invoice: the panel opens, amount and account proposed.
2. « Envoyer 1 250,000 TND pour validation ». The panel answers: « Attend M. le gérant ».
3. The gérant sees the line on the home page, with the paper, and presses « Valider ».
4. Finance sees « À exécuter ». The bon is ready.
5. The bank file arrives: the line matches alone, by a written rule.
6. The chain of the invoice is complete. Nobody typed the amount twice.
