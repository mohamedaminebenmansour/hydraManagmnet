# Two companies on the same version, by settings only

T456 (ROAD-16 step 16). The story `frontend/e2e/stories/456-two-companies.mjs` sets a small company and a large one on the same server and reads the same day in both.

## Rules
- **DE1.** A difference between two companies is a setting, never a copy of the code. What a company did not choose is the value of HYDRA.
- **DE2.** « Entreprise », « Taux et contrats », « Conditions habituelles »: HT or TTC, retention, largest advance, days before the retention is given back and what to do with what we provide (subcontractor); retention and its base (client). **Proposed** on a new contract and by the Excel import. A contract that exists never changes. Rates of TVA and withholding are above, on the same page.
- **DE3.** « Logo et numéros »: each numbered paper has its own look: BC, bon pour paiement, opération, relevé de caisse, comptage. `{ANNEE}` and `{NUMERO}` are always kept; the counter goes on, so a number is never used twice. `{CHANTIER}` is for an order only.
- **DE4.** The papers given to a subcontractor (contract, attachement, relevé) carry the logo, the name, the matricule and the address of « Entreprise », as the bon pour paiement and the letters do.

## What two companies may already have different, without a developer
| | Where |
|---|---|
| Parts of HYDRA shown | `/entreprise/modules` |
| Jobs and their rights, a new job | `/roles` |
| Who approves, from what amount | « Commandes », « Paiements », `/processus` |
| Checks: nothing, warn, a reason, a second person, block; from what amount | « Contrôles », three ready sets |
| Limits of cash, bank, advance, ticket | `/tresorerie/caisses` |
| Words of the lists (tests, causes, steps of a work, kinds of problem, trades) | « Contrôles », `/fiches` |
| Payment modes, look and title of the bon, own paper bon | `/tresorerie/reglages-paiement` |
| Letters, contract models in French and Arabic, clauses | `/courriers`, `/sous-traitants` « Modèles de contrat » |
| Folders of a chantier and who opens them | « Dossiers » |
| Who is told, by e-mail or on a device, and when | « E-mails et notifications » |
| Usual conditions and numbers (new) | « Taux et contrats », « Logo et numéros » |

## What still needs a developer, the most useful first
1. ~~The usual conditions of a contract (5 %, 10 %, TTC were written in the code)~~: corrected, DE2.
2. ~~The look of the numbers other than the BC~~: corrected, DE3.
3. ~~The logo and the matricule on the papers of a subcontractor~~: corrected, DE4.
4. The words of the menus and of the pages: « Chantier » cannot become « Affaire » or « Projet ».
5. The natures of an expense (Matériel, Transport, Location…): ten, the same for all; a company cannot add « Assurance » or rename one. The costs and the circuits use their code.
6. Another language than French on the web site. The phone has French, Arabic and English.
7. Another currency than the dinar with three decimals, and the identifiers of another country (RIB, matricule).
8. A field of its own on a form (for example « N° d'engin du loueur »).
9. The layout of the relevé, of the attachement and of the décompte: their content is fixed, only the head changes.
10. The states of a paper and their order (draft, sent, validated, paid).
11. A new check: its rule is code. Its mode and its limit are settings.
12. The dashboard of the gérant: its blocks are the same for all.

Not proposed to be made now: 4, 5 and 8 wait for a real company that asks (V1 principle: no feature without a user).
