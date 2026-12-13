# 36 — Le socle, pilier par pilier : comment le construire

Date : 13/12/2026. `18` dit **quoi** exiger (S1–S11). Ce document dit **comment** le
construire, pilier par pilier, d'après ce que font les grands logiciels du BTP et les
standards (sources en fin de page), et dans quel ordre. Le design des écrans est dans
`docs/core/FRONT-FOUNDATION.md`.

## 0. Ce qu'est un socle

Un socle, ce sont les services que **chaque** module utilise sans les refaire : savoir
**qui** agit, **sur quoi** (référentiels communs), **s'il a le droit**, **garder la trace**,
**prévenir** les bonnes personnes, **retrouver** n'importe quoi. Si un module recode l'un de
ces services, le socle a échoué.

| # | Pilier | Exigences `18` | Niveau 1 (V1) | Plus tard |
|---|---|---|---|---|
| P1 | Centralisation (référentiels) | S2, S9 | Sociétés, groupements, projets, tiers, utilisateurs, catalogues | Import en masse, fusion de doublons assistée |
| P2 | Sécurité | S1, S2 | RLS réelle, rôle `hydra_app`, permissions par outil, MFA finance | SSO, journal des connexions avancé |
| P3 | Traçabilité et archive | S3, S4 | Journal automatique de toute modification, aucune suppression, historique par fiche | Clôture de projet en archive figée, export complet |
| P4 | Notifications | S8 | « Mes actions » + cloche, seulement ce qui demande une action | Mail, résumé quotidien, préférences fines |
| P5 | Recherche et filtres | S9 | Barre de filtres commune, vues enregistrées, recherche globale | Recherche dans le contenu des PDF |
| P6 | Paramètres | S6 | Paramètres historisés par société | Pack pays daté |
| P7 | Documents | S5 | Registre unique (`34` DOC-1…3) | `34` DOC-4…8 |
| P8 | Observabilité | — | Santé, erreurs, temps de réponse | Tableau de bord, alertes |

## P1 — Centralisation : une seule fiche par chose réelle

**Ce que font les grands.** Procore a un **annuaire de la société** ; l'annuaire d'un projet
est une **sélection** dans celui de la société, avec un rôle. Viewpoint Vista et Sage Intacct
gardent une **liste maîtresse** (codes de coût, fournisseurs) au niveau société ; un projet
**reprend** cette liste et ne l'invente pas ; un code propre à un projet est l'exception,
déclarée. InEight appelle cela des « bibliothèques de données maîtresses ».

**Conception HYDRA.**

| Règle | Contenu |
|---|---|
| CEN-01 | Une chose réelle = **une fiche** : une société tierce (identifiée par son matricule fiscal), une personne, un article de stock, un type de document. Les variantes d'écriture sont des **alias** de la même fiche (`19` ST-3) |
| CEN-02 | Deux niveaux : **société** (listes maîtresses) et **projet** (sélection + rôle sur le projet). Un projet n'invente pas un tiers ou une catégorie : il choisit dans la liste de la société |
| CEN-03 | Le **porteur** d'un projet est une société ou un groupement ; les parts d'un groupement sont **datées** (`16` §4) |
| CEN-04 | Toute fiche maîtresse a un **code stable**, un statut (active / archivée), jamais supprimée si utilisée (`19` EX-ST6.4) |
| CEN-05 | Création d'un tiers : recherche des doublons d'abord (matricule, nom proche) ; « créer quand même » demande un motif |
| CEN-06 | Un seul module propriétaire par référentiel (`MODULE-RULES.md` MOD-03) : `organization` (sociétés, groupements), `party` (tiers), `project`, `user` |

**Existant** : `organization`, `groupement`, `groupement_member`, `party`, `project`,
`project_member` existent ; manquent l'unicité par matricule, les alias, la recherche de
doublons et un propriétaire unique (`IMPACT-MAP.md` : `project_member` écrit hors de
`project` par la configuration seulement, ce qui est correct).

**Test de fin** : créer « STE BEN SALAH SARL » puis « Sté Ben Salah » → HYDRA propose la fiche existante.

## P2 — Sécurité : quatre couches

**Ce que font les grands et les standards.**
- Procore : par outil, un niveau **Aucun / Lecture / Standard / Admin**, plus des
  **permissions fines** ajoutables ; des **modèles de permissions** réutilisés sur tous les
  projets.
- Isolation multi-sociétés sur PostgreSQL (guides AWS et retours d'expérience) : la RLS est un
  **filet de sécurité**, pas le seul contrôle ; l'application se connecte avec un rôle **qui
  n'est pas propriétaire des tables** (sinon la RLS est ignorée), ou avec `FORCE ROW LEVEL
  SECURITY` ; avec un regroupeur de connexions, le contexte de la société doit être **limité à
  la transaction** (`set_config(…, true)` / `SET LOCAL`), sinon il peut fuir vers la requête
  suivante d'une autre société.
- OWASP ASVS : niveau 2 visé pour une application métier ; MFA et nouvelle authentification
  pour les actions sensibles.
- Tunisie : loi organique 2004-63 et décret 2007-3004 : **déclaration préalable** à l'INPDP des
  traitements de données personnelles (à faire par chaque société cliente, et par l'éditeur
  pour ses propres traitements). À vérifier avec un juriste.

**Conception HYDRA.**

| Couche | Règle |
|---|---|
| 1. Identité | SEC-01 Mots de passe longs (≥ 12) contrôlés contre la liste des mots de passe courants (déjà présente) ; verrouillage progressif ; **MFA obligatoire** pour gérant, DAF, administrateur ; nouvelle authentification avant un paiement et un changement de droits |
| 2. Permissions | SEC-02 Par **outil** (module) : Aucun / Lecture / Standard / Admin + permissions fines (ex. « viser un paiement > seuil ») ; **modèles de rôles** appliqués à tous les projets ; jamais de contrôle par nom de rôle (`22` BE-12) |
| 3. Portée | SEC-03 Un droit s'applique à une **portée** : société, groupement, projet. Un chef de chantier « Standard » sur PRJ-B ne voit rien de PRJ-C |
| 4. Isolation en base | SEC-04 RLS avec politique sur **chaque** table métier ; application connectée en `hydra_app` (non propriétaire) ; contexte posé **par transaction** ; test d'isolation automatique qui échoue si une table n'a pas de politique |
| Transverse | SEC-05 Secrets jamais dans Git (déjà) ; sauvegarde chiffrée hors de la base (`DEPLOY-PLAN.md` D3) ; dépendances surveillées (Dependabot) ; journal des connexions et des changements de droits |

**Écart trouvé dans HYDRA** : `TenantAwareDataSource` pose le contexte avec
`set_config(…, false)` (portée **session**) et le remet à zéro au retour de la connexion. C'est
correct tant que la connexion vers Supabase est en **mode session** (port 5432). En **mode
transaction** (port 6543), c'est une fuite possible entre sociétés. → passer au contexte par
transaction dans l'étape A1 et vérifier le port de `DB_URL`.

**Test de fin** : un utilisateur de la société A ne voit, par l'API **et** en SQL direct avec
`hydra_app`, aucune ligne de la société B, sur toutes les tables.

## P3 — Traçabilité et archive

**Ce que font les grands et la pratique.**
- Deux façons de tracer : **déclencheur en base** (capture tout, impossible à oublier, mais ne
  connaît que l'utilisateur de la base et pas le « pourquoi ») ou **événement applicatif** (connaît
  le sens métier et le motif, mais un développeur peut oublier de l'écrire).
- Procore : historique des changements par projet et par outil, indiquant si le changement vient de
  l'écran, d'une intégration ou d'un import ; **archive de projet** exportable pour la clôture.
- Tunisie : Code de commerce, art. 2 et 9 : pièces justificatives et livres conservés **10 ans**.

**Conception HYDRA : les deux, chacun pour ce qu'il fait bien.**

| Règle | Contenu |
|---|---|
| TRA-01 | **Déclencheur générique** sur chaque table métier : avant / après (JSON des colonnes changées), table, identifiant, société, **utilisateur applicatif** et **motif** lus dans le contexte de la transaction (`set_config('app.user_id' / 'app.reason', …, true)`), origine (écran, import, système) |
| TRA-02 | **Événement métier** pour le sens : « BC validé », « paiement contre-passé » (`FLOWS.md`) ; il porte l'identifiant de la ligne du journal technique |
| TRA-03 | Journal en **ajout seul** : `update` et `delete` interdits au rôle `hydra_app` sur les tables de journal |
| TRA-04 | **Aucune suppression** de donnée métier : `archived_at` ; argent : contre-passation (`31`) ; le bouton « Supprimer » n'existe que pour un brouillon jamais validé |
| TRA-05 | Chaque fiche a un onglet **Historique** : qui, quand, quoi (avant → après), pourquoi, lisible par un non-informaticien |
| TRA-06 | Projet clôturé → état **Archivé** : lecture seule, export complet (documents + tableaux + historique) ; conservation 10 ans minimum ; « gel légal » possible sur un projet en litige |

**Existant** : `event_log` et audit partiel ; suppressions physiques encore présentes (audit D-02).

**Test de fin** : modifier un montant par l'écran, par un import et par SQL avec `hydra_app` →
les trois apparaissent dans l'historique avec l'utilisateur et l'origine.

## P4 — Notifications : seulement ce qui demande une action

**Ce que disent les retours d'expérience.** La fatigue vient du manque de **pertinence et de
contrôle**, pas seulement du nombre. Chaque notification doit mener à **une action** ; sinon on
la supprime ou on la met dans un résumé. Les alertes urgentes ne sont **jamais** regroupées.
Slack a dû reconstruire ses notifications parce que les réglages étaient devenus
incompréhensibles. Le bon destinataire compte autant que le canal.

**Conception HYDRA** (détail dans `30` : niveaux P1–P4, NOT-01…11).

| Règle | Contenu |
|---|---|
| NOT-A | Chaîne unique : **événement** (`FLOWS.md`) → **règle** (qui doit agir ?) → **destinataire** calculé (rôle sur le projet, pas « tout le monde ») → **canal** → éventuel **résumé** |
| NOT-B | **« Mes actions »** est l'écran d'accueil de chacun (liste de travail : viser, justifier, réceptionner) ; la cloche n'en est qu'un raccourci |
| NOT-C | V1 : dans l'application seulement, et seulement les actions à faire ; mail et résumé quotidien en V2 |
| NOT-D | Une notification disparaît quand l'action est faite (par n'importe qui d'habilité) |
| NOT-E | Réglages : par type, un interrupteur ; enregistrés immédiatement ; défauts par rôle (`30`) |

**Test de fin** : un BC dépasse le seuil → seul le viseur reçoit l'action ; il vise ; l'action
disparaît pour tous.

## P5 — Recherche et filtres : la même mécanique partout

**Ce que font les grands.** SAP Fiori distingue les pages par usage : **liste** (trouver et
agir dans un grand ensemble : barre de filtres), **liste de travail** (traiter une file), **fiche**
(un objet), **assistant** (3 à 8 étapes), **page d'analyse**. Barre de filtres simple, **vues
enregistrées** (appelées « vues », pas « variantes ») avec une vue par défaut. Les guides de
tableaux : 3 à 5 filtres mis en avant, les autres par colonne ; chaque filtre se retire seul ;
une bonne vue par défaut évite à la plupart des gens de filtrer.

**Conception HYDRA.**

| Règle | Contenu |
|---|---|
| FIL-01 | **Une barre de filtres commune** à toutes les listes : recherche texte + 3 à 5 filtres mis en avant (choisis par module) + « Plus de filtres » ; puces retirables une à une |
| FIL-02 | **Vues enregistrées** : nom, filtres, colonnes, tri ; personnelles ou partagées par rôle ; une vue par défaut par rôle livrée par HYDRA (« Mes BC à viser ») |
| FIL-03 | L'état des filtres est **dans l'adresse** de la page : un lien copié montre la même liste |
| FIL-04 | Filtrage, tri, pagination **côté serveur** ; total des lignes filtrées toujours affiché (`CLAUDE.md`) ; « Exporter Excel » exporte **ce qui est filtré** |
| FIL-05 | Côté serveur, un **seul** traducteur filtres → SQL, avec une **liste blanche** de champs par liste (jamais de nom de colonne venu du navigateur) |
| FIL-06 | **Recherche globale** (Ctrl+K) : numéro ou nom de n'importe quelle fiche (projet, tiers, BC, document, article) ; insensible aux accents et aux fautes (`unaccent` + `pg_trgm`), limitée aux droits de l'utilisateur |
| FIL-07 | Montants et dates : filtres par intervalle ; statuts : cases à cocher avec le **nombre** de lignes par statut |

**Test de fin** : « benslah » trouve « Sté Ben Salah » ; un lien filtré envoyé à un collègue
ouvre la même liste (dans ses droits).

## P6 à P8 — en bref

| Pilier | Règle principale | Référence |
|---|---|---|
| P6 Paramètres | Tout ce qui varie par société est une donnée historisée, figée dans le document validé | `CHANGE-IMPACT.md`, `MODULE-RULES.md` MOD-07 |
| P7 Documents | Registre unique, classé par attributs | `34` |
| P8 Observabilité | `/health`, erreurs regroupées, temps de réponse par écran, identifiant de requête dans chaque journal | `22` PERF-12, BE-16 |

## Ordre de construction (module par module, chacun utilisable)

| Étape | Pilier | Livre | Porte |
|---|---|---|---|
| S0 | P2 Sécurité (base) | RLS sur toutes les tables, `hydra_app`, contexte par transaction, test d'isolation | Test d'isolation vert sur 100 % des tables |
| S1 | P3 Traçabilité | Déclencheur générique, journal en ajout seul, onglet Historique, fin des suppressions | Test TRA (3 origines) |
| S2 | P1 Centralisation | Sociétés, groupements (parts datées), tiers sans doublons, projets, annuaire projet | Test CEN (doublon proposé) |
| S3 | P2 Sécurité (droits) | Permissions par outil × portée, modèles de rôles, MFA finance | Tests 200 / 403 par rôle et par projet |
| S4 | P5 Recherche et filtres | Barre commune, vues, recherche globale, traducteur filtres → SQL | Test FIL |
| S5 | P4 Notifications | « Mes actions », cloche, règles par événement | Test NOT |
| S6 | P6, P7 | Paramètres historisés ; registre de documents DOC-1…3 | — |

Puis le flux d'argent de la V1 (`35` §4) **sur** ce socle. Chaque étape : une branche, une fiche
dans `FLOWS.md` si elle crée un flux, la section Impact de la PR.

**Pourquoi la sécurité avant la centralisation** : les tables de la centralisation sont les
premières à recevoir des données réelles ; les créer sans RLS obligerait à les reprendre.
**Pourquoi la recherche avant les notifications** : « Mes actions » est une liste filtrée ; elle
réutilise la barre commune.

## Piliers ajoutés le 13/12/2026 (P9–P14)

Après lecture du code et des tables existantes, six piliers manquaient à la liste. Détail, état
actuel et étape de construction : `docs/core/FOUNDATION-STEPS.md` §3b.

| # | Pilier | Pourquoi c'est du socle |
|---|---|---|
| P9 | Référentiels de base (unités, TVA, retenue à la source, timbre, devises), datés | Chaque ligne d'achat, de facture et de paiement en dépend ; une TVA changée ne doit pas modifier les anciens documents |
| P10 | Circuits de validation (visas) et tâches | Tout document d'argent passe par un visa ; un seul mécanisme pour tous, sinon chaque module refait le sien |
| P11 | Numérotation légale par société, type et année, sans trou | Factures et BC numérotés en continu ; aujourd'hui une seule séquence globale |
| P12 | Verrou après validation et clôture de période | Un document validé ou payé ne change plus ; correction par contre-document ; un mois clôturé est figé |
| P13 | Moteur d'import / export | Un seul import Excel (aperçu, erreurs par ligne, annulation) et un seul export pour toutes les listes |
| P14 | Coque, navigation, registre des modules | Le menu vient des modules activés par société : ajouter ou retirer une fonction sans casser le reste |

**Ordre révisé** : S0 sécurité (F1–F2) → S1 traçabilité (F3) → S2 centralisation + P9 + P6 minimal
(F4) → S3 droits (F5) → P14 + table commune (F6) → P10 + P4 (F7) → P11 + P12 (F8) → flux d'argent V1,
pendant lequel S4 recherche globale, P7 documents et P13 import sont construits (`35` SOC-03).

| # | Décision |
|---|---|
| D127 | Six piliers ajoutés au socle : P9 référentiels de base, P10 visas et tâches, P11 numérotation, P12 verrou et clôture, P13 import/export, P14 coque et registre des modules |
| D128 | F7 (visas, « Mes actions », cloche) et F8 (numérotation, verrou) ouvrent le flux d'argent V1, 2–3 semaines après F1–F6 |

## Décisions

| # | Décision |
|---|---|
| D101 | Ordre du socle S0 → S6 ci-dessus, avant le flux d'argent V1 |
| D102 | Contexte de société posé par transaction ; RLS + filtre applicatif (défense en profondeur) |
| D103 | Traçabilité hybride : déclencheur générique (tout) + événement métier (sens et motif) |
| D104 | Permissions par outil (Aucun / Lecture / Standard / Admin + fines) × portée, en modèles |
| D105 | Une barre de filtres, des vues enregistrées et une recherche globale communes à tout HYDRA |
| D106 | Notifications V1 = actions à faire, dans l'application seulement |

## Questions

| # | Français | العربية | English |
|---|---|---|---|
| Q34 | Qui doit pouvoir créer un nouveau fournisseur ou sous-traitant : tout le monde, l'acheteur, la comptabilité ? | شكون ينجم يزيد مزوّد ولا مقاول فرعي جديد: الكل، المشتري، المحاسبة؟ | Who may create a new supplier or subcontractor: anyone, the buyer, accounting? |
| Q35 | Le gérant accepte-t-il un code par SMS ou une application à chaque connexion depuis un nouvel appareil ? | المسيّر يقبل كود بالـSMS ولا تطبيقة كل ما يدخل من جهاز جديد؟ | Will the manager accept a code (SMS or app) when logging in from a new device? |
| Q36 | Quelles listes regardez-vous chaque jour, et avec quels filtres ? | شنوّة القوائم اللي تشوفوها كل يوم، وبأي فلاتر؟ | Which lists do you look at every day, and with which filters? |

## Sources

- [Procore — Project permissions templates](https://support.procore.com/products/online/user-guide/company-level/permissions/tutorials/create-a-project-permissions-template)
- [Procore — Granular permissions, Directory](https://support.procore.com/faq/what-granular-permissions-are-available-for-the-project-level-directory-tool)
- [Procore — Change history of a project](https://support.procore.com/products/online/user-guide/project-level/admin/view-the-change-history-of-a-project)
- [Procore — Project Archive](https://support.procore.com/products/online/user-guide/project-level/project-archive)
- [Sage Intacct Construction — Master cost codes](https://help.sagecm.intacct.com/Content/GettingStarted/ImplementationPlan_Financials_Opt_MasterCostCodes.htm)
- [Procore — Viewpoint Vista standard cost codes](https://support.procore.com/products/online/user-guide/company-level/erp-integrations/viewpoint-vista/tutorials/add-viewpoint-vista-standard-cost-codes-to-a-project)
- [InEight — Master data libraries](https://learn.ineight.com/Platform/Content/DataLibraries/Overview.htm)
- [AWS — Multi-tenant isolation with PostgreSQL RLS](https://aws.amazon.com/blogs/database/multi-tenant-data-isolation-with-postgresql-row-level-security)
- [AWS — RLS recommendations](https://docs.aws.amazon.com/prescriptive-guidance/latest/saas-multitenant-managed-postgresql/rls.html)
- [Encore — Postgres RLS for multi-tenant](https://encore.dev/articles/postgres-row-level-security-multi-tenant)
- [OWASP ASVS](https://owasp.org/asvs) · [OWASP Authentication Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html)
- [Loi organique 2004-63](https://legislation-securite.tn/wp-content/uploads/sites/5/2023/11/Loi-n°-2004-63-du-27-Juillet-2004-Fr.pdf) · [Décret 2007-3004](https://legislation-securite.tn/wp-content/uploads/sites/5/2023/11/Decret-n°-2007-3004-du-27-Novembre-2007-Fr.pdf) · [DLA Piper — Tunisia](https://www.dlapiperdataprotection.com/?t=law&c=TN)
- [Code de commerce tunisien (WIPO)](https://wipolex-res.wipo.int/edocs/lexdocs/laws/fr/tn/tn075fr.pdf)
- [PostgreSQL wiki — Audit trigger](https://wiki.postgresql.org/wiki/Audit_trigger) · [Pydantic — audit logs vs triggers](https://pydantic.dev/articles/audit-logs-replace-database-triggers) · [Bytebase — Postgres audit logging](https://www.bytebase.com/blog/postgres-audit-logging/)
- [Courier — Notification fatigue](https://www.courier.com/blog/how-to-reduce-notification-fatigue-7-proven-product-strategies-for-saas) · [Slack — Rebuilding notifications](https://slack.engineering/how-slack-rebuilt-notifications/) · [SuprSend — Batching and digest](https://docs.suprsend.com/docs/best-practices-for-batching-digest)
- [SAP Fiori — Filter bar](https://www.sap.com/design-system/fiori-design-web/v1-148/ui-elements/filter-bar/usage) · [Variant management](https://www.sap.com/design-system/fiori-design-web/v1-139/ui-elements/variant-management/usage)
- [Pega — Tables: sorting, filtering, personalization](https://forums.pega.com/t/making-tables-work-harder-a-practitioner-s-guide-to-sorting-filtering-grouping-personalization-in-constellation/11311) · [Algolia — Search filter UX](https://www.algolia.com/de/blog/ux/search-filter-ux-best-practices)
- [PostgreSQL — unaccent](https://www.postgresql.org/docs/17/unaccent.html) · [French search with pg_trgm](https://dev.to/sartois/full-text-search-on-a-2-gb-postgresql-instance-337j)
