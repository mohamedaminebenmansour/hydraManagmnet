# Sous-traitance — contract, responsibilities and private data

Decision (owner, 2026-12-11): the sous-traitant's data is **private by default**. He decides
what each company may see. Some data is always shared because the contract needs it.
Who pays workers, who holds stock, who provides equipment **changes per contract**, so it is
a setting of the contract, not of the app.

## 1. What others do (research, 2026-12)
| Source | What they do | What we take |
|--------|--------------|--------------|
| Procore (US, market leader) | Subcontract = "commitment" with a schedule of values; the sub submits **pay applications** against it; retainage set by contract admins, released per billing period; the sub's contacts are on the commitment's private list; free tier for subcontractors | The contract is the shared object; the sub **submits**, the company **validates**; retenue per contract; sub uses the app for free |
| Field timesheet tools (e.g. 4castplus) | Daily timesheets with labour, equipment, materials; multi-stage approval to internal **and external** approvers; feeds billing and payroll | Presence + equipment + materials in one daily sheet; external approval |
| Cost tools (Autodesk Build, Acumatica) | Match sub invoices to commitments and budget; sub/supplier access | Situation ⇄ contract ⇄ budget match |
| Tâcheronnat contract example (Cameroun, dalots) | The tâcheron brings his own staff, equipment and materials, the main company provides nothing; paid in steps by progress (25 % radier, 40 % piédroits, 25 % dalle, 10 % décoffrage); transport included in prices | Payment by **milestones** (forfait par étape) next to payment by quantities; responsibilities written per contract |
| Generic French BTP subcontract model | Sub, as independent contractor, supplies materials and equipment and hires and pays his staff | Default preset « Fourniture et pose » |

### Tunisia — legal points to check with a lawyer (not legal advice)
- **Law n° 9 of 2025** reformed Code du travail articles 28–30 (former « sous-entreprise de
  main-d'œuvre », now « prestation de services »; labour-only subcontracting restricted).
  Press reports that the company using the service becomes **jointly responsible**
  (responsabilité solidaire) for unpaid wages and social contributions (CNSS) of the
  provider's workers; implementing texts were published in 2025.
  → Two consequences for HYDRA: (a) a contract where the company only rents the sous-traitant's
  workers may be risky — the app shows a ⚠ on the « main-d'œuvre seule » preset and asks to
  confirm; (b) the company has a **legitimate need to check that workers and CNSS were paid**,
  without seeing the amounts (§4 « Conformité »).
- **Public contracts**: decree 2014-1039 (marchés publics) governs subcontracting on
  SONEDE/ONAS/CRDA works (approval of the sous-traitant by the client, limits, responsibility of
  the titulaire). The decree is **under revision** (working session reported 2026-11).
  → The contract stores « Sous-traitant agréé par le maître d'ouvrage : oui/non, date, document ».
- Exact articles were not read in the official JORT text: verify before coding any rule.

## 2. Two workspaces, one shared contract
```
┌─ Entreprise (tenant A) ─────────────┐        ┌─ Sous-traitant (tenant S, free) ─┐
│ projects, bordereau, budget, stock  │        │ his workers, rates, paie,        │
│ ┌──────── CONTRAT DE SOUS-TRAITANCE (shared object) ────────┐ advances, own costs,│
│ │ lots + prices · responsibilities · quantities declared/   │ own equipment, margin│
│ │ validated · situations · deductions · payments · proofs   │ other clients        │
│ └───────────────────────────────────────────────────────────┘                    │
└─────────────────────────────────────┘        └──────────────────────────────────┘
```
- The sous-traitant has **his own free HYDRA workspace**, linked to every company he works for
  (one login, all his clients, all his money in one place). A company can also create a
  « sous-traitant léger » without account; he can claim it later.
- The **contract** lives in the company's tenant; the sous-traitant reads/writes it through
  the link (row access by contract, enforced in SQL, see §6).
- His private data never leaves tenant S unless he grants it (§4).

## 3. Responsibility matrix — chosen per contract
Each line = one question with a few choices. The answers decide which screens each side gets
and which deductions are possible.

| Subject | Choices | Effect |
|---------|---------|--------|
| **Mode de rémunération** | Quantités (prix unitaires du bordereau) · Forfait par étapes (%) · Régie (par jour / heure) · Mixte | Situation built from quantities, milestones or presence |
| **Paie des ouvriers** | Le sous-traitant paie · L'entreprise paie pour le compte du ST (déduit de sa situation) · L'entreprise paie directement (régie) | Who sees the paie screen; deduction lines « Paie versée pour votre compte » |
| **Pointage** | Fait par le ST · Fait par le chef de chantier de l'entreprise · Les deux (contradictoire) | Who has the presence screen; validation step |
| **Matériaux** | Fournis par l'entreprise (fourniture gratuite) · Achetés par le ST · Par article (table) | Free-issue: theoretical consumption, over-consumption deducted; ST purchases: his private costs |
| **Stock sur chantier** | Gardé par l'entreprise (magasin) · Confié au ST (il en est responsable) | Who records exits; ST custody → breakage/loss charged with proof |
| **Matériel / engins** | Matériel du ST · Mis à disposition par l'entreprise (gratuit / tarif journalier déduit) · Loué | Equipment day sheet; rental deduction |
| **Carburant** | ST · Entreprise (déduit ou non) | Fuel vouchers with photo |
| **Avance** | % and repayment rule (per situation %) | Auto deduction |
| **Retenue de garantie** | % and release date / at réception | Shown in « Mon argent » |
| **Pénalités** | Rule (per day of delay, per missing safety item…), cap | Calculated only with a proof and minus blocked days |
| **Délais de paiement** | days after validation | ⚡ late payment alert for both |
| **Agrément maître d'ouvrage** | yes/no + document | ⚠ if work starts without it on a public contract |
| **Partage des données** | default grants (§4) | |

> 24/12/2026: « Tâcheron — l'entreprise gère tout » and « Régie » are **not built** before a lawyer answers (`docs/modules/subcontract/argent-du-sous-traitant.md` §8).

**Presets** (one click, then editable):
| Preset | Paie | Pointage | Matériaux | Stock | Matériel |
|--------|------|----------|-----------|-------|----------|
| « Fourniture et pose » (classic) | ST | ST | ST | ST | ST |
| « Pose seule » (company supplies pipes) | ST | ST | Entreprise | Confié au ST | ST |
| « Tâcheron — l'entreprise gère tout » | Entreprise pour le compte du ST | Entreprise | Entreprise | Entreprise | Entreprise | ⚠ legal check (§1) |
| « Régie » | Entreprise | Entreprise | Entreprise | Entreprise | Entreprise |

The matrix is stored as data (one row per subject), so a new subject = a new row, no new code.

## 4. Data classes and sharing
| Class | Examples | Visible to the company |
|-------|----------|------------------------|
| **Always shared (contract)** | Quantities declared/validated, photos and proofs of work, problems/blockages, situations, deductions, payments, presence **count** per day (safety), material received/returned under the contract | Yes, always |
| **Shared if the contract says the company manages it** | Worker list + presence detail, paie (when « l'entreprise paie »), stock custody | Yes, from the matrix |
| **Conformité (yes/no only)** | « Ouvriers payés pour la semaine ✔ », « CNSS déclarée ✔ », insurance valid ✔ | Yes as a tick + proof date, **without amounts**, if the ST grants it — answers the joint-responsibility need (§1) |
| **Private** | Daily rates, individual pay, advances, his own purchases and prices, margin, other clients | Never, unless granted |
- **Grant** = ST chooses a company + a data class + an optional end date. Revocable. Every grant
  and every read of private data by the company is written in the audit log, visible to the ST
  (« L'entreprise X a consulté votre paie le 12/12 »).
- The company can **ask** for a grant (« Demander l'accès ») with a reason; the ST answers in
  one tap.

## 5. Money between the two
One **relevé de compte sous-traitant** per contract, identical on both sides:
```
  Travaux validés (quantités × prix, ou étapes, ou jours de régie)
+ Révision / travaux supplémentaires validés
− Avance remboursée          − Retenue de garantie
− Paie versée pour son compte (if matrix)
− Matériaux consommés au-delà du théorique (if free-issue)
− Location matériel / carburant (if matrix)
− Contre-charges (casse, nettoyage, reprise) — each with proof, contestable
− Pénalités (rule, minus blocked days)
= Net de la situation      − Paiements reçus      = Reste à payer
```
Each minus line links to its proof. Contested lines stay « En litige » and are excluded from
the net until resolved (setting: or included with a flag).

## 6. Technical notes for the general plan
- Tables (sketch): `subcontract`, `subcontract_term` (matrix rows), `subcontract_price_line`
  (→ bordereau line or lot item), `subcontract_milestone`, `subcontract_declaration`
  (quantity/presence/equipment day), `subcontract_situation`, `subcontract_deduction`,
  `subcontract_payment`, `data_share_grant`, `sub_workspace_link`.
- Cross-tenant access: the contract stays in tenant A; tenant S users get access through
  `sub_workspace_link` checked by RLS policies (core 1b must allow « org = A **or** linked
  contract »). Private data stays in tenant S; a grant creates a read path, never a copy.
- Money `numeric(18,3)`; every matrix choice and grant is audited; nothing deleted.
- Same numbers on both sides: one calculation service, tested with worked examples.

## 7. Open questions (to ask real companies and a lawyer)
1. Which presets are really used in hydraulic works? Share of « pose seule » with pipes supplied?
2. After the 2025 labour law: do companies still pay the tâcheron's workers directly?
3. Do sous-traitants accept a free account? Do they work for several companies at once?
4. Typical retenue %, avance %, penalty rules in sous-traitance contracts (vs the main marché)?
5. Do companies want the sous-traitant to see the **client's** prices? (default: no — only his own.)

## Sources (read 2026-12-11)
- Procore commitments permissions: https://support.procore.com/products/online/user-guide/project-level/commitments/permissions
- Procore payment applications permissions: https://en-gb.support.procore.com/products/online/user-guide/project-level/invoicing/permissions
- Procore Pay permissions: https://v2.support.procore.com/en-gb/process-guides/permissions-matrix/procore-pay-permissions
- 4castplus timesheets: https://4castplus.com/timesheets-software/
- Autodesk cost tracking: https://construction.autodesk.com/tools/expense-and-cost-tracking/
- Acumatica sub contractors: https://www.acumatica.com/cloud-erp-software/construction-management/contractor-software-for-sub-and-specialty-contractors/
- Tâcheronnat contract (Cameroun, dalots): https://fr.scribd.com/document/862550434/DALOT
- French BTP subcontract model: https://www.rocketlawyer.com/fr/fr/entreprise/redigez-vos-contrats-d-entreprise/document/contrat-de-sous-traitance-dans-le-btp
- Tunisia, sous-traitance and Code du travail: https://www.lapresse.tn/2025/05/12/tribune-de-la-sous-traitance-1ere-partie/
- Tunisia, law on work contracts and subcontracting in JORT: https://www.tunisienumerique.com/la-loi-sur-les-contrats-de-travail-et-la-sous-traitance-publiee-au-jort/
- Same, AllAfrica: https://fr.allafrica.com/stories/202509240475.html
- Revision of decree 2014-1039: https://www.leconomistemaghrebin.com/?p=688874
