# Roles and access — flexible for a company of 2 or of 200

Rule for Claude: never check a **role** in code. Code checks a **permission**
(`hasAuthority('PERM_X')`). Roles are just bundles of permissions the company can change.

## 1. Model (already in the database, keep it)

```
permission      PROJECT_READ, CASH_SUBMIT, CTL_IMPORT…   (fixed list, defined by code + migrations)
role            bundle of permissions                    (company can create / copy / edit)
user_role       user ↔ many roles                        (one person, many jobs)
project_member / project_role_assignee
                user ↔ role on ONE chantier (+ substitute) (scope)
toxic_pair      roles that should not be held together    (segregation of duties)
```

Scope (F5, D133): each role has a scope. « Toute la société » (`role.scope_type = 'ALL'`) gives its permissions on
every chantier; « Chantiers affectés » (`ASSIGNED`) only on the chantiers where the person is a member
(`project_member`). One SQL rule for every module: `hydra_sees_project(project, user, permission)` (V63).
A role made by the company starts with « Chantiers affectés »; a copy keeps the scope of its source; « Rôles » shows it and changes it (T154, D271).
Still missing (later): scope per assignment (one entity · one site) and owner-defined visibility.

## 2. Permission naming
`<MODULE>_<ACTION>`, actions from this short list only:
`READ` (see) · `WRITE` (create/edit drafts) · `SUBMIT` · `VALIDATE` · `POST` (make final) ·
`EXPORT` · `IMPORT` · `ADMIN` (settings of the module).
Each new module adds its permissions in its migration and grants them to the default roles
below. Each permission has a French label and a one-line French description (shown in the
role matrix).

## 3. Default roles (templates the company starts from)

| Code | Libellé | Job |
|------|---------|-----|
| `OWNER` | Gérant | Everything, settings, final decisions |
| `DIRECTION` | Direction | All projects, approvals, reports |
| `ETUDES_PRIX` | Études de prix | Tenders, bordereaux, prices |
| `CHEF_PROJET` | Chef de projet | His projects end to end |
| `INGENIEUR` | Ingénieur méthodes / bureau d'études | Plans, notes, agréments |
| `PLANIFICATEUR` | Planning | Planning and progress |
| `CONDUCTEUR` | Conducteur de travaux | Several sites, daily execution |
| `CHEF_CHANTIER` | Chef de chantier | One site, journal, site cash, photos |
| `TEAM_LEAD` | Chef d'équipe | His team on his chantiers: sheet of the day, papers, problems (T162) |
| `MECHANIC` | Mécanicien | The machines of every chantier: stopped, what is missing, repaired; no amount (T171) |
| `METREUR` | Métreur | Attachements and décomptes |
| `TOPOGRAPHE` | Topographe | Implantation, levés, récolement |
| `QA` | Qualité | Essais, PV, réserves |
| `HSE` | HSE | Safety incidents, inspections |
| `ACHAT` | Achats | BC, suppliers |
| `MAGASIN` | Magasinier | BL, stock moves |
| `FINANCE` | Finance / saisie | Cash and bank entries, pièces |
| `CONTROLE` | Contrôle | Validates others' entries, rapprochement |
| `RH` | RH / pointage | Workers, attendance |
| `COMPTABLE_EXT` | Comptable externe | Read + export only |
| `SOUS_TRAITANT` | Sous-traitant | Only his lots, limited |

Some exist already in migrations (see `V14`, `V13`); new ones are added by the module
that needs them, never all at once.

## 4. Packs for small companies (one click at setup)
At company creation the owner picks a pack; it only pre-assigns roles, everything stays editable.

| Pack | People | Typical assignment |
|------|--------|--------------------|
| **Solo / 2 personnes** | Gérant + 1 | Gérant = OWNER + ETUDES_PRIX + CHEF_PROJET + CONTROLE. Assistant = FINANCE + ACHAT + MAGASIN + METREUR |
| **Bureau 3–5** | Gérant, assistant(e), ingénieur, 1–2 chefs de chantier | Ingénieur = CHEF_PROJET + METREUR + QA; chefs = CHEF_CHANTIER |
| **PME 6–30** | One role per person mostly | Defaults |
| **Personnalisé** | — | Start from the matrix |

## 5. Segregation of duties for small offices
In a 2-person office the same person must sometimes enter **and** validate. So:
- Toxic pairs and "never validate your own entry" are **soft controls** (`WARN` by default).
- When the same person enters and validates, the system asks for a **reason** and the owner
  sees it in « Exceptions ». Only the owner can switch it to `BLOCK`.
- Hard rule that never relaxes: tenant isolation between companies.

## 6. What the UI does with roles
- Menu and home page are built from the user's **permissions** (union of all roles).
- A person with many roles sees one home page with sections per role
  (« En tant que Métreur », « En tant que Finance »), only sections with work in them.
- Owner screen « Rôles et droits »: matrix role × permission with French labels, copy a role,
  « Qui a ce rôle ? », impact preview before saving (exists in `features/roles`).
- **« Voir comme… »** (owner, read-only): see the app with another role's menu and home.
  Used to configure — and to **test roles easily without other accounts**.

## 7. Testing roles simply
18/12/2026: the target rights per role are in `docs/core/ACCESS-MATRIX.md`. Session, web headers and second factor are no
longer « later »: they are planned there, before real data (plan, D151).
What stays on because removing it later is expensive: login, org isolation, permission checks.
To keep testing easy:
- Profile `demo` creates a company with one user per role (`docs/DEMO.md`), one password.
- « Voir comme… » above.
- Backend tests use a helper that logs in as a role, e.g. `asRole("METREUR")`.
- Every new endpoint gets one test: allowed role → 200, other role → 403.
