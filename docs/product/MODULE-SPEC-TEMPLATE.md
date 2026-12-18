# Module spec template

How a module is built:
1. The owner explains the module in conversation (how the company works today, their Excel files).
2. Claude writes `docs/modules/<module>/spec.md` from this template, asks the open questions,
   the owner answers. **No code before the spec is accepted.**
3. Claude cuts the spec into steps (one branch each) and shows the plan for step 1.

Copy everything below into `docs/modules/<module>/spec.md`.

---

# Module « <Nom en français> » (`<code>`)

## 1. Purpose
One paragraph: what problem, for whom, which lifecycle phase (`docs/product/VISION.md` §3).

## 2. Today (before HYDRA)
How the company does it now: Excel files (columns, sheets), paper, WhatsApp. Pain points.
Attach a **fake** sample in `docs/modules/<module>/sample.*` (never real company data).

## 3. Roles and routines
| Role | Daily | Weekly | Monthly | Quarterly | Semester | Yearly |
|------|-------|--------|---------|-----------|----------|--------|
Add or update the matching sections in `docs/core/ROLES-ROUTINES.md`.

## 4. Permissions
| Permission | Libellé FR | Default roles |
|------------|-----------|---------------|
Names follow `docs/product/ROLES-AND-ACCESS.md` §2.

## 5. Records (data)
For each record: fields (name, type, required, example), status list + allowed transitions,
links (project, ouvrage, bordereau line, party, document…).
Money `numeric(18,3)`, `org_id` on every table, archive instead of delete.

## 6. Business rules and calculations
Numbered rules (R1, R2…) with a worked example in numbers. Each rule gets a test.
If an Excel/script is the reference, name it; the app must give the same numbers.

## 7. Controls (soft)
| Control | What it checks | Default mode (OFF/INFO/WARN/BLOCK) | Message FR |
|---------|---------------|----------------------------------|-----------|

## 8. Screens and views
For each screen: who, entry point (home tile / menu), views (`docs/core/VIEWS-RULES.md` §1),
columns, filters, primary action, side panel tabs. Sketch in words or ASCII.

## 9. Excel in / out
Exports, template, import (columns, matching key, preview rules).

## 10. Events, alerts, links to other modules
Domain events published, alerts (⚡) with their timing, what other modules read from it.

## 11. Steps (one branch each)
| # | Branch | Content | Migration | Tests |
|---|--------|---------|-----------|-------|

## 12. Acceptance
What the owner checks by hand (French test script, like `docs/TEST-CONTROLE.md`).

## 13. Open questions
Questions for a real company / accountant. Nothing is coded on a guess.
