# 37 — Le terrain hors ligne : application mobile et synchronisation

> **24/12/2026** : idées et raisons. Le plan actuel de l'application, avec la table de ce qu'il remplace ici, est dans le dépôt `hydra_v0`, `docs/PLAN.md` (§6). Ce que le serveur répond : `docs/modules/terrain-mobile.md` §0.

Date : 13/12/2026. Réponse du propriétaire : **sur les chantiers, le réseau est rare, parfois
absent ; au bureau, toujours présent.** L'exception prévue dans `35` §10 s'applique : l'application
mobile hors ligne entre dans la **V1**, limitée aux saisies de terrain.

> **Mise à jour 13/12/2026 (D123)** : le mobile ne démarre plus en V1. Le bureau d'abord, avec
> une boîte « Saisies de terrain à vérifier » alimentée par le web ; le mobile s'y branche ensuite
> (`35` §11). Les règles de ce document restent valables et le modèle des saisies les suit dès le début.

## 1. Qui utilise quoi

| Personne | Où | Outil |
|---|---|---|
| Chef de chantier, chef d'équipe, magasinier de chantier | Chantier, sans réseau | **Application mobile** (saisie hors ligne) |
| Sous-traitant | Chantier | **Application mobile**, compte externe limité à son contrat |
| Gérant / propriétaire | Bureau, parfois chantier | **Web** (décisions, visas) ; dans l'application : consultation (carte, rapports), déjà construite |
| DAF, acheteur, comptable, conducteur de travaux | Bureau | **Web** |

Règle : **le mobile capture, le web décide.** Les visas, paiements et validations restent sur le
web (réseau, écran large, traçabilité). Le mobile enregistre des **faits** : ce qui a été fait,
reçu, dépensé, vu, avec photo, heure et position.

## 2. Ce que `hydra_v0` a déjà et ce qui bloque

**À garder** : écrans de rapport, réception de matériaux avec litige, carte, photos et voix,
base locale Isar, file d'envoi, notifications locales (≈ 6 300 lignes).

**Bloquant (lu dans le code)** :

| # | Problème | Où | Effet |
|---|---|---|---|
| M-01 | Pas de connexion : utilisateur fixé à `tl_1` | `models/report.dart:22` | Impossible de savoir qui a saisi |
| M-02 | Accès direct à une table `reports` d'un projet Supabase séparé, clé dans le dépôt public | écrans et `sync_service.dart` | Aucune isolation, aucun droit, données hors HYDRA (audit A-04) |
| M-03 | Rapprochement serveur ↔ téléphone par l'identifiant **auto-incrémenté local** | `sync_service.dart:117`, `:574` | Le rapport n°1 du téléphone A et le n°1 du téléphone B sont pris pour le même : **écrasement entre appareils** |
| M-04 | Chaque téléphone télécharge **tous** les rapports | `sync_service.dart:110` | Fuite entre chantiers et sociétés ; lent |
| M-05 | Identifiant d'appareil = « marque modèle » | `save_report_screen.dart:580` | Deux téléphones identiques sont confondus |
| M-06 | Écrans qui appellent la base eux-mêmes ; fichiers de 600 à 900 lignes | `screens/` | Impossible de changer la source de données sans toucher chaque écran |

Conclusion : **les écrans restent, la couche de données est refaite** sur l'API HYDRA (D108).

## 3. Règles du hors ligne

| ID | Règle |
|---|---|
| OFF-01 | Chaque saisie reçoit **sur le téléphone** un identifiant UUID ; c'est aussi la clé d'idempotence : renvoyer dix fois = une seule ligne au serveur. Jamais d'identifiant auto-incrémenté comme identité |
| OFF-02 | Une saisie de terrain est un **fait en ajout seul** (rapport, quantité, réception, bon, photo). Une correction est une nouvelle saisie qui cite la précédente. Donc **aucun conflit à fusionner** sur les faits |
| OFF-03 | Le serveur fait foi pour les **statuts** (validé, refusé, payé) ; le téléphone fait foi pour **ses propres faits**. Seuls les statuts descendent vers le téléphone |
| OFF-04 | File d'envoi locale : chaque élément est **en attente → envoyé → accepté / refusé (motif)** ; nouvel essai automatique avec délai croissant ; l'état est **toujours visible** à l'écran |
| OFF-05 | Heure : on garde l'heure du téléphone (`captured_at`), l'heure de réception au serveur et **l'écart d'horloge** mesuré à chaque synchronisation ; écart > 10 min → saisie marquée « heure à vérifier » |
| OFF-06 | Position : latitude, longitude, **précision**, heure du relevé, et l'indicateur « position simulée » d'Android. Pas de position → saisie acceptée, marquée « sans position » (jamais bloquée) |
| OFF-07 | Photos : compressées sur le téléphone, envoyées **après** la saisie par lien d'envoi direct (`22` PERF-08), empreinte SHA-256 ; elles entrent dans le registre de documents (`34`) |
| OFF-08 | Connexion : la première connexion demande le réseau ; ensuite l'appareil est **enregistré**, garde un jeton longue durée (30 jours) et s'ouvre par un **code PIN** hors ligne ; un appareil perdu se **révoque** depuis le web |
| OFF-09 | Le téléphone ne télécharge que **son périmètre** : ses projets, son contrat, les articles et lots qui le concernent, ses tâches ; par différence depuis la dernière synchronisation (curseur) |
| OFF-10 | Compte sous-traitant : utilisateur **externe**, portée = son ou ses contrats ; il ne voit que ses saisies et ses attachements. Exige l'étape S0 (RLS réelle) **avant** le premier compte externe |

## 4. « Que le sous-traitant n'oublie pas d'envoyer »

Une application ne fait pas saisir par la technique seule. Trois leviers, du plus faible au plus fort :

1. **Rappel local** à l'heure choisie s'il n'y a pas de rapport du jour (marche sans réseau).
2. **Au bureau** : liste « Rapports manquants » et « Appareils non synchronisés depuis 2 jours »,
   par chantier et par sous-traitant, dans « Mes actions » du conducteur de travaux.
3. **Le levier qui compte** : l'**attachement du sous-traitant est construit à partir de ses
   saisies de quantités** (F-06). Pas de saisie, pas de quantité attachée, pas de paiement. Le
   sous-traitant envoie parce que c'est ainsi qu'il est payé.

## 5. Les flux de terrain de la V1 (reliés au fil des articles)

| Flux | Saisie mobile | Alimente au bureau (`FLOWS.md`) |
|---|---|---|
| F-T1 Rapport journalier | Effectif, engins, travaux du jour, météo, photos, incidents | Journal de chantier ; preuve en cas de litige |
| F-T2 Quantités réalisées | Quantité par **article du contrat** (ou du bordereau) et par zone, photo | F-06 attachement ST ; **réalisé** par article (`35` §3) |
| F-T3 Réception de matériaux | BL photographié, quantités reçues par ligne de BC, litige | F-03 réception ; clé d'imputation héritée du BC |
| F-T4 Bon de caisse | Montant, nature, photo du justificatif | F-08 bon de caisse ; **réalisé** et **payé** |

## 6. Le contrat de synchronisation (serveur)

| Appel | Rôle |
|---|---|
| `POST /api/devices` | Enregistrer l'appareil (UUID généré à l'installation), lier à l'utilisateur |
| `POST /api/sync/push` | Envoyer un lot de saisies `{uuid, type, version, payload, captured_at, device_id, gps}` ; réponse **par élément** : accepté, déjà reçu, refusé (motif) |
| `GET /api/sync/pull?cursor=…` | Recevoir les données de référence du périmètre et les changements de statut depuis le curseur |
| `POST /api/media/upload-url` | Obtenir un lien d'envoi direct pour une photo |
| `DELETE /api/devices/{id}` (web) | Révoquer un appareil |

Chaque type de saisie a un **numéro de version** : un vieux téléphone qui n'a pas été mis à jour
continue d'envoyer, le serveur sait lire les anciennes versions (`MODULE-RULES.md` MOD-09).

## 7. Qui construit quoi

Le serveur et le contrat portent les règles et la sécurité : ils sont faits ici, avec tests. Le
client mobile est un travail bien délimité : GLM peut le faire à partir d'un prompt précis, chaque
branche revue ici (`review-branch`).

| Étape | Qui | Livre | Dépend de |
|---|---|---|---|
| M0 | Claude Code (après le flux d'argent V1, D123) | S0 sécurité (RLS, `hydra_app`) ; API `devices`, `sync/push`, `sync/pull`, `upload-url` ; tests d'idempotence et d'isolation | `36` S0 |
| M1 | GLM (prompt écrit ici) | Couche de données mobile : interface de dépôt, file d'envoi avec UUID, client API ; plus aucun appel Supabase dans les écrans ; migration de la base locale | M0 |
| M2 | GLM | Connexion, enregistrement de l'appareil, PIN hors ligne, révocation | M1 |
| M3 | GLM | Écrans des flux F-T1…T4 sur la nouvelle couche ; découpe des gros écrans | M2 |
| M4 | Claude Code | Web : rapports manquants, appareils, attachement construit depuis les saisies | M0, F-06 |

Choix techniques : **Flutter gardé** ; **Isar gardé pour l'instant**, mais caché derrière une
interface de dépôt pour pouvoir passer à SQLite (drift) plus tard sans toucher les écrans.

## 8. Tests obligatoires (en mode avion)

| Test | Attendu |
|---|---|
| 3 jours sans réseau, 40 saisies, 60 photos, puis réseau | Tout arrive une fois, dans l'ordre, photos comprises |
| Deux téléphones du même modèle saisissent « rapport n°1 » | Deux rapports distincts au serveur (corrige M-03, M-05) |
| Coupure au milieu d'un envoi, puis nouvel envoi | Aucun doublon (OFF-01) |
| Horloge du téléphone avancée de 2 heures | Saisie marquée « heure à vérifier » |
| Sous-traitant A | Ne reçoit rien du contrat du sous-traitant B |
| Appareil révoqué | Plus aucun envoi accepté ; saisies locales gardées pour export |

## 9. Décisions

| # | Décision |
|---|---|
| D109 | ~~Application mobile hors ligne en V1~~ **remplacée par D123** (`35` §11) : limitée aux saisies de terrain (F-T1…T4) ; décisions sur le web |
| D110 | Saisies de terrain = faits en ajout seul avec UUID ; le serveur fait foi pour les statuts |
| D111 | Heure du téléphone + heure serveur + écart ; position avec précision et indicateur de simulation ; jamais bloquant |
| D112 | Comptes sous-traitants externes limités à leur contrat, après S0 |
| D113 | Serveur et contrat par Claude Code ; client mobile par GLM sur prompts précis, revu ici |

## 10. Questions

| # | Français | العربية | English |
|---|---|---|---|
| Q37 | Combien de sous-traitants et d'équipes sur un chantier en même temps ? | قدّاش من مقاول فرعي وفريق يخدمو في نفس الوقت في الحضيرة؟ | How many subcontractors and teams work on one site at the same time? |
| Q38 | Les chefs de chantier et sous-traitants ont-ils un téléphone Android ? Qui le paie ? | رؤساء الحضائر والمقاولين الفرعيين عندهم تلفون أندرويد؟ شكون يخلّصو؟ | Do site managers and subcontractors have Android phones? Who pays for them? |
| Q39 | Le sous-traitant accepterait-il d'être payé seulement sur les quantités qu'il a saisies et qui ont été vérifiées ? | المقاول الفرعي يقبل يتخلّص كان على الكميات اللي دخّلها وتثبّتت؟ | Would a subcontractor accept being paid only on the quantities they entered and that were checked? |

Suite : idées et verdicts pour le mobile (deux modes, médias, voix, carte) dans `38-MOBILE-IDEES-ET-VERDICTS.md`.
