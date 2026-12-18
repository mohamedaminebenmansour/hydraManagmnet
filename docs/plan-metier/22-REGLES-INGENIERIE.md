# 22 — Règles d'ingénierie : performance, backend, base de données, frontend, design

Version 1.0 — 13/12/2026. Statut : **proposition (D51)**. Ces règles s'ajoutent à `docs/AI-RULES.md`
(qui reste prioritaire) et à `04-REGLES-TRANSVERSES.md`. Chaque règle a un identifiant, est
**vérifiable** (revue de code, test ou CI) et s'applique à toute nouvelle branche. Le code existant est
mis en conformité seulement par des branches `chore/…` dédiées (`docs/core/ARCHITECTURE-PLAN.md` §6).

Objectif chiffré : **1 000 utilisateurs connectés en même temps** (≈ 30 à 100 requêtes/s en pointe),
sur 1 à 2 serveurs applicatifs et une base PostgreSQL, avec les temps du §1.

---

## 1. Performance (PERF)

| Id | Règle | Vérification |
|---|---|---|
| PERF-01 | Temps de réponse serveur au 95e centile : lecture ≤ 300 ms, écriture ≤ 800 ms, recherche ≤ 500 ms | Test de charge k6 en CI de nuit |
| PERF-02 | Scénario de charge de référence : 1 000 utilisateurs virtuels, 1 action toutes les 15 s, 70 % lectures ; taux d'erreur < 0,5 % | Script k6 dans le dépôt ; lancé avant chaque version |
| PERF-03 | Une requête SQL > 100 ms en test = analysée (`EXPLAIN (ANALYZE, BUFFERS)`) avant fusion | `pg_stat_statements` + journal des requêtes lentes |
| PERF-04 | Aucune requête dans une boucle (N+1) : charger en lot (`where id = any(?)`) puis assembler en Java | Revue + test qui compte les requêtes sur les listes |
| PERF-05 | Toute liste est **paginée côté serveur** ; taille max 200 ; réponse `{items, total, page, size}` | Revue ; test |
| PERF-06 | Exports Excel en flux (`SXSSFWorkbook`), jamais toute la liste en mémoire | Revue |
| PERF-07 | Imports Excel : lecture en flux pour .xlsx, **tâche de fond** au-delà de 2 Mo, au plus 2 imports simultanés par serveur, statut suivi par l'interface | Revue ; test de fichier 20 Mo |
| PERF-08 | Fichiers : envoi **direct vers le stockage** (URL pré-signée) au-delà de 5 Mo ; jamais `getBytes()` d'un gros fichier ; vignettes générées pour les photos | Revue |
| PERF-09 | Données de référence (permissions d'un utilisateur, rôles, paramètres, pack pays, catégories) en cache (Caffeine ; Redis si 2+ serveurs), invalidé à chaque modification | Revue |
| PERF-10 | Tableaux de bord et carte : **vues de lecture** (projections) mises à jour par les événements, pas de grosses jointures à chaque affichage | Revue (`14` §7 CQRS) |
| PERF-11 | Écran terrain : réponse JSON ≤ 100 Ko, photos en vignette d'abord, utilisable en 3G | Mesure dans les tests e2e |
| PERF-12 | Mesurer avant d'optimiser : Actuator + Micrometer (Prometheus) activés, tableau de bord temps de réponse / pool / erreurs | Présent en production |

## 2. Backend Spring Boot (BE)

| Id | Règle | Vérification |
|---|---|---|
| BE-01 | Un module = `tn.hydra.<module>` ; API publique à la racine, le reste dans `internal` ; dépendances vers le bas seulement ; pas de cycle | Test de frontières (Spring Modulith `verify` ou ArchUnit) en CI |
| BE-02 | Organisation interne **(D149, 18/12/2026)** : un sous-paquet par sujet, comme `cash/bank/` ; dedans, des classes courtes nommées par leur rôle : `…Controller` (HTTP seulement), `…Service` (écrit, transactions), `…Query` (lit), `…Rules` (règles en Java pur). Remplace `api / application / domain / infra`, qu'aucun module n'a utilisé | Revue |
| BE-03 | **SQL seulement dans `…Service`, `…Query` ou un dépôt** (D149) ; un contrôleur n'injecte jamais `JdbcTemplate` ni un dépôt | ArchUnit |
| BE-04 | Taille : classe ≤ 400 lignes (avertissement), ≤ 800 (refus) ; méthode ≤ 60 lignes ; les grosses classes existantes se découpent par façade (`ARCHITECTURE-PLAN.md` §3.2) | Contrôle de taille en CI |
| BE-05 | Commande (écriture) et requête (lecture) séparées : `…Service` écrit, `…Query` lit avec `@Transactional(readOnly = true)` et des projections DTO | Revue |
| BE-06 | Une action utilisateur = une transaction ; les réactions des autres modules par **événement après commit** | Revue (AI-RULES 14, `14` I-06) |
| BE-07 | Les échanges entre modules sont des **records immuables**, jamais des entités JPA | ArchUnit |
| BE-08 | Toute création venant du terrain porte une **clé d'idempotence** ; rejouer ne crée rien de plus | Test |
| BE-09 | Verrou optimiste (`version`) sur tout enregistrement modifiable ; conflit → 409 « modifié par X, rechargez » | Test |
| BE-10 | Argent : `Money` (BigDecimal, échelle 3, arrondi centralisé) ; jamais `double` | ArchUnit (interdit `double` dans `domain` argent) |
| BE-11 | Calculs réglementaires = **pipeline de règles** (Stratégie + valeurs datées), jamais de `if` sur un taux | Revue (`14` §7) |
| BE-12 | Contrôle d'accès par **permission** (`hasAuthority`), jamais par nom de rôle ; chaque nouvel endpoint a un test 200 (rôle autorisé) / 403 (autre rôle) | Test |
| BE-13 | Threads virtuels activés ; pool Hikari dimensionné (≈ 20 par serveur), délai d'attente 5 s, détection de fuite | `application.properties` |
| BE-14 | Aucun état en mémoire qui empêche 2 serveurs (limiteurs de débit, verrous, tâches planifiées) : base ou Redis, ShedLock pour les tâches | Revue |
| BE-15 | Erreurs : messages français en trois parties (quoi, pourquoi, que faire) ; jamais de trace ni de SQL au client | `GlobalExceptionHandler` |
| BE-16 | Journaux structurés avec identifiant de requête et tenant ; aucune donnée personnelle ni montant en DEBUG en production | Revue |

## 3. Base de données PostgreSQL (DB)

| Id | Règle | Vérification |
|---|---|---|
| DB-01 | Toute table métier : `id uuid`, `org_id uuid not null`, `created_at/by`, `updated_at/by`, `version`, `archived_at` ; politique RLS | Test d'isolation qui échoue sur une table sans politique |
| DB-02 | Tout index d'une table métier **commence par `org_id`** ; toute clé étrangère a un index | Requête de contrôle en CI (`ARCHITECTURE-PLAN.md` §5.3) |
| DB-03 | Index partiels pour le travail ouvert (`where archived_at is null`, `where status in (…)`) ; `pg_trgm` pour les recherches `ilike '%…%'` | Revue |
| DB-04 | Argent `numeric(18,3)` ; quantités `numeric(18,4)` avec unité ; dates de valeur `date`, horodatages `timestamptz` | Revue de migration |
| DB-05 | Tables en ajout seul (audit, événements, écritures validées, captures terrain) : interdiction d'`update`/`delete` par droits ou déclencheur ; index BRIN sur la date ; **partition par mois** au-delà de ~10 M lignes | Test |
| DB-06 | Soldes **jamais stockés comme vérité** ; s'ils sont mis en cache (projection), ils sont recalculables et contrôlés chaque nuit (invariants `15` §11) | Tâche de nuit |
| DB-07 | Numérotation sans trou : table de compteurs par (org, série, année) verrouillée `FOR UPDATE` dans la transaction de validation ; jamais `max()+1` ni séquence | Test 100 validations simultanées (`18` S9.4) |
| DB-08 | Migrations Flyway en avant seulement ; une migration longue (index sur grosse table) utilise `CREATE INDEX CONCURRENTLY` dans une migration séparée | Revue |
| DB-09 | Géographie : extension **PostGIS**, `geometry(Point/LineString, 4326)`, index GiST ; PK calculé par `ST_LineLocatePoint` | Revue (`PROGRESS-AND-METRE.md`) |
| DB-10 | Lien inter-entreprises (contrat ST) : accès par politique RLS sur le contrat lié, jamais par copie des données privées | Test d'isolation dédié |
| DB-11 | Contexte tenant : `set_config` au niveau session tant que Hikari seul ; passage en `set_config(…, true)` par transaction **avant** tout PgBouncer en mode transaction | Décision consignée dans `DB-ROLES.md` |
| DB-12 | Sauvegarde quotidienne + archivage WAL ; **restauration testée** chaque trimestre | Liste de contrôle `SECURITY.md` |

## 4. Frontend Angular (FE)

| Id | Règle | Vérification |
|---|---|---|
| FE-01 | Organisation par fonctionnalité : `features/<module>/{data, pages, components}` + `<module>.routes.ts` chargé à la demande ; `core/` = transversal ; `shared/ui` = composants sans métier | Revue |
| FE-02 | Composants **autonomes**, `ChangeDetectionStrategy.OnPush`, état en **signals** ; page = composant « intelligent », enfants = présentation (`input()/output()`) | Lint |
| FE-03 | Aucun `.subscribe()` sans nettoyage : `toSignal()`, `async` ou `takeUntilDestroyed()` | Lint |
| FE-04 | Une seule grille commune `hydra-grid` (pagination serveur, filtres type Excel, total filtré, sommes, export) ; aucun module ne fait son propre tableau | Revue |
| FE-05 | Recherche : anti-rebond 300 ms + `switchMap` (annule l'ancienne requête) | Revue |
| FE-06 | Listes longues : défilement virtuel ; onglets lourds en `@defer` | Revue |
| FE-07 | Budgets de construction : initial ≤ 500 Ko (avertissement), ≤ 1 Mo (erreur) ; aucun module métier dans le paquet initial | `angular.json` (AI-RULES 15) |
| FE-08 | Taille : composant ≤ 400 lignes TS ; gabarit > 80 lignes dans un fichier `.html` ; modèles TS découpés par sous-domaine | Contrôle de taille en CI |
| FE-09 | Mode Terrain = PWA : service worker, cache des écrans, **file d'attente hors ligne** (IndexedDB) avec clé d'idempotence, état d'envoi visible (☁️✔ / ⏳ / ✖) | Test e2e hors ligne |
| FE-10 | Photos compressées sur l'appareil (≈ 1 280 px, qualité 0,7) avant envoi ; GPS + précision + heure lus à la prise | Test |
| FE-11 | CSS en **propriétés logiques** (`margin-inline-start`, pas `margin-left`) pour être prêt au RTL | Lint stylelint |
| FE-12 | Textes français centralisés (un fichier par module), aucun texte en dur dans les gabarits terrain | Revue |
| FE-13 | Accessibilité : contraste ≥ 4,5:1, cibles tactiles ≥ 48 px en Terrain, `aria-label` sur les boutons icône | Contrôle axe en e2e |

## 5. Design et ergonomie (DS)

| Id | Règle | Vérification |
|---|---|---|
| DS-01 | Deux visages : **Terrain** (téléphone, gros boutons, photo + voix, pas de tableau) et **Bureau** (grilles type Excel, panneau latéral) ; même donnée derrière (`docs/core/DESIGN-RULES.md`) | Revue de maquette |
| DS-02 | Couleurs d'état **réservées** (vert OK, ambre en attente, rouge problème, bleu info, gris inactif, orange commandé) ; toujours couleur + icône + mot | Revue ; fichier unique de tokens |
| DS-03 | **Budget de clics** dans chaque fiche module : tâche quotidienne = 1 clic depuis l'accueil, hebdomadaire ≤ 2 ; saisie terrain ≤ 4 touchers et ≤ 15 s | Test e2e qui compte les clics par rôle |
| DS-04 | **Gain de temps visé** par rôle écrit dans la fiche, puis mesuré en pilote (avant / après) | Fiche module §3 ; rapport de pilote |
| DS-05 | Accueil par rôle : seulement ses tuiles ; tuile = icône + mot + nombre + âge du plus ancien ; en retard d'abord ; plusieurs rôles = une section par rôle | Revue |
| DS-06 | Le chiffre utile **avant** l'action (reste à payer, fonds restant, valeur de la quantité déclarée) | Revue |
| DS-07 | Terrain : aucun champ que le téléphone connaît (date, heure, GPS → chantier, utilisateur) ; choix par tuiles image (≤ 6) ; zéro clavier obligatoire | Revue |
| DS-08 | « Bouclier, pas espion » : chaque preuve dit qu'elle protège (🛡 « Preuve enregistrée ») ; GPS seulement à la saisie (D52) | Relecture des textes |
| DS-09 | WARN avant BLOCK ; messages en trois parties ; ton neutre | Relecture |
| DS-10 | Toute nouvelle liste : vue Tableau obligatoire + vues utiles (Cartes, Kanban, Calendrier, Carte) choisies dans la fiche (`docs/core/VIEWS-RULES.md`) ; export / modèle / import Excel si le rôle tient aujourd'hui cette liste en Excel | Revue |
| DS-11 | Test « sans lire » : l'écran Terrain est compris avec les libellés masqués (essai avec 2 vrais utilisateurs avant fusion) | Compte-rendu dans la PR |

## 6. Définition de « terminé » pour une branche (en plus d'AI-RULES 8–9)

- [ ] Règles BE / DB / FE / DS concernées respectées (cocher dans la description de la PR)
- [ ] Tests : permissions 200/403, isolation tenant, idempotence si saisie terrain, chiffres de référence si un Excel existe
- [ ] Aucune requête nouvelle > 100 ms sur les données de test ; listes paginées
- [ ] Budget de clics du rôle respecté (DS-03)
- [ ] `docs/MAP.md` à jour (AI-RULES 16)
