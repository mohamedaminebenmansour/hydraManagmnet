# 18 — Exigences 1 : le socle du système

Version 1.0 — 12/12/2026. Phase A de `17`. Chaque exigence a un identifiant (`EX-S…`), une priorité
(MUST / SHOULD / LATER) et un critère d'acceptation vérifiable. Le détail des idées est dans
`11-SOCLE-PLATEFORME.md` et `14-INTEGRATION-MODULES.md` ; ici on fixe **ce qui doit être vrai**.

Rappel : « sécurité » veut dire ici **sécurité des données par rôle** (qui voit et fait quoi),
pas la sécurité du site web face à Internet.

---

## S1 — Isolation des entreprises

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S1.1 | Les données d'une entreprise cliente ne sont jamais visibles par une autre, garanti par la base (RLS), pas seulement par le code | MUST | La suite d'isolation : l'entreprise B lit / modifie / supprime 0 ligne de A sur **toutes** les tables métier ; une nouvelle table sans politique fait échouer le test |
| EX-S1.2 | L'application se connecte avec un rôle sans privilège de contournement (`hydra_app`) | MUST | Production sur `hydra_app`, `/api/health` vert |
| EX-S1.3 | Les tâches système (migrations, démarrage, tâches de nuit) utilisent un accès séparé, sur liste autorisée | MUST | Liste dans `docs/core/DB-ROLES.md` ; test qui échoue si un autre code l'utilise |

## S2 — Organisation et accès par rôle

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S2.1 | L'organisation se décrit : entreprise → sociétés et groupements → départements → projets → chantiers | MUST | Écran Organisation ; les listes peuvent être filtrées à chaque niveau |
| EX-S2.2 | Un droit = **rôle × portée** (entreprise, société, département, projet, chantier), avec dates de début et de fin | MUST | Un chef de chantier affecté à Projet 1 ne voit aucune ligne d'un autre chantier, dans aucune liste ni aucun export |
| EX-S2.3 | Chaque module distingue au moins **Lire, Saisir, Valider, Administrer** ; l'argent ajoute **Comptabiliser** | MUST | Matrice testée par rôle |
| EX-S2.4 | Champs sensibles masqués par rôle (prix d'achat, marge, salaires, RIB) | SHOULD | Le champ n'est ni affiché ni renvoyé par l'API pour un rôle non autorisé |
| EX-S2.5 | Écran « Qui voit quoi » (rôle × module × portée), modifiable par le gérant, historisé | MUST | Chaque changement apparaît dans l'historique avec motif |
| EX-S2.6 | « Voir comme… » : le gérant voit l'application comme un autre rôle, en lecture seule, tracé | SHOULD | Entrée d'audit à chaque utilisation ; aucune écriture possible dans ce mode |
| EX-S2.7 | Séparation des tâches : personne ne valide sa propre saisie (contrôle réglable) ; paires de rôles incompatibles signalées | MUST | Contrôles `SELF_APPROVAL` et `INCOMPATIBLE_ROLES` actifs en WARN |
| EX-S2.8 | Comptes de démonstration par rôle pour tester facilement | SHOULD | Pack démo (existe) étendu aux nouveaux rôles |

## S3 — Traçabilité : audit, historique, revue façon GitHub

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S3.1 | Toute modification d'un enregistrement métier écrit un événement d'audit en ajout seul : qui, quand, champs avant → après, motif, identifiant de requête | MUST | Table protégée contre modification et suppression ; test par module |
| EX-S3.2 | Chaque enregistrement a **un seul historique** : changements (avec différences), validations, commentaires, fichiers, annotations, tâches | MUST | Onglet « Historique » sur toute fiche, page par page, du plus récent au plus ancien |
| EX-S3.3 | **Comparer** deux révisions d'un enregistrement : champs changés surlignés, lignes ajoutées / supprimées, effet sur le total | MUST | Écran « Comparer » sur mouvements, factures, bons, décomptes |
| EX-S3.4 | **Revue des changements d'argent** : au-dessus d'un seuil réglable, une modification d'un montant, d'une imputation, d'un tiers ou d'une date crée un élément de revue pour un responsable : **Vu / Validé / Refusé (motif) / Question** | MUST | Tant que non revue, la ligne porte un point orange partout ; la clôture du mois avertit ou bloque selon le contrôle `REVUE_CHANGEMENT_ARGENT` |
| EX-S3.5 | Les motifs sont obligatoires pour refuser, annuler, archiver, forcer un contrôle | MUST | L'API refuse sans motif |

## S4 — Rien n'est supprimé

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S4.1 | Les données métier sont **archivées**, jamais supprimées ; les listes les masquent par défaut ; un interrupteur « Afficher les archivés » | MUST | Plus aucun `delete` métier dans le code, sauf la liste technique documentée |
| EX-S4.2 | Les droits et liens sont **révoqués** (date de fin), pas supprimés ; re-donner un droit crée une nouvelle ligne | MUST | Historique des droits complet |
| EX-S4.3 | L'argent validé se corrige par **contre-passation** liée, jamais par modification | MUST | (Phase C) aucune mise à jour possible d'une écriture validée |

## S5 — Fichiers, versions, comparaison, annotations

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S5.1 | Un fichier peut être lié à **n'importe quel** enregistrement (un seul mécanisme) | MUST | Onglet « Pièces » sur toute fiche |
| EX-S5.2 | Chaque fichier a des **versions** ; on garde toutes les versions | MUST | Liste des versions avec auteur et date |
| EX-S5.3 | Annotations sur PDF et image : cercle, rectangle, flèche, épingle ; couleurs à sens fixe (rouge erreur, orange question, vert OK, bleu info) | MUST | Les annotations restent attachées à la version annotée |
| EX-S5.4 | Chaque annotation ouvre une **discussion** (réponses, mentions, pièce jointe) avec statut Ouvert / Résolu, et peut devenir un ticket ou une tâche | MUST | Liste des annotations filtrable ; notification aux personnes mentionnées |
| EX-S5.5 | Les annotations ouvertes avertissent (ou bloquent) la validation du document | SHOULD | Contrôle `ANNOTATIONS_OUVERTES`, WARN par défaut |
| EX-S5.6 | Comparer deux versions d'un fichier côte à côte (défilement synchronisé) et en superposition pour plans et scans | SHOULD | Disponible pour PDF et images |
| EX-S5.7 | Photo obligatoire selon des règles (ex. bon de caisse > 100 TND) | MUST | Contrôle réglable |

## S6 — Paramètres et contrôles réglables

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S6.1 | Paramètres typés, avec portée (entreprise, société, projet) et **date d'effet** | MUST | Un changement valable demain ne change rien aujourd'hui |
| EX-S6.2 | Contrôles nommés avec mode **OFF / INFO / WARN / BLOCK**, paramètres et date d'effet ; aucun message d'alerte codé en dur | MUST | Écran « Règles et contrôles » du gérant |
| EX-S6.3 | Forcer un BLOCK demande une permission et un motif ; tout déclenchement est listé dans « Exceptions » | MUST | Tuile « Exceptions » du gérant |
| EX-S6.4 | **Pack pays** daté : taux (TVA, RS, CNSS), plafond espèces, délais légaux, jours fériés, devise | MUST | Pack Tunisie chargé par défaut ; un autre pays = un autre pack, sans code |
| EX-S6.5 | Date de « nouveau départ » : avant elle, les contrôles de pièces ne s'appliquent pas à l'historique repris | MUST | Aucune alerte sur les lignes reprises antérieures |

## S7 — Tâches et tickets

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S7.1 | Une tâche : titre, catégorie (liste réglable), responsable, demandeur, échéance, priorité, projet facultatif (« Bureau »), lien vers tout enregistrement | MUST | Création en moins de 15 secondes depuis n'importe quelle fiche |
| EX-S7.2 | Statuts : À faire → En cours → **À valider** → Terminé (ou Annulé) | MUST | Le demandeur reçoit l'élément « À valider » |
| EX-S7.3 | Vues : liste type Excel, tableau en colonnes, Mes tâches, Mon équipe | MUST | — |
| EX-S7.4 | Les tickets existants (signalements) se lient à tout enregistrement ; tickets automatiques sans doublon (clé de dédoublonnage), fermés automatiquement quand la cause disparaît | MUST | Un bon sans photo crée un ticket ; la photo ajoutée le ferme |

## S8 — Notifications et « Mes actions »

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S8.1 | Une seule boîte « Mes actions » par personne : à valider, à revoir, tâches, mentions, retards, échéances | MUST | Tuiles triées : en retard, aujourd'hui, cette semaine ; chaque tuile = nombre + âge du plus ancien |
| EX-S8.2 | Toute tâche quotidienne d'un rôle est à **1 clic** de l'accueil | MUST | Vérifié rôle par rôle (`docs/core/ROLES-ROUTINES.md`) |
| EX-S8.3 | Résumé quotidien par courriel, réglable par personne | SHOULD | — |
| EX-S8.4 | Les notifications viennent d'événements, jamais d'appels directs entre modules | MUST | Revue de code (`14` §3) |

## S9 — Grilles, import, export, numérotation

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S9.1 | Toute liste : filtres type Excel, pagination, **total des lignes filtrées**, somme de la sélection, « Exporter Excel », vues enregistrées | MUST | Un composant de grille commun |
| EX-S9.2 | Coller depuis Excel pour la saisie en masse, avec validation ligne par ligne avant enregistrement | SHOULD | — |
| EX-S9.3 | Import Excel générique : aperçu, avertissements par ligne, annulation de l'import | MUST | — |
| EX-S9.4 | Numérotation par série, par société et par année, **sans trou**, attribuée à la validation | MUST | Test de concurrence : 100 validations simultanées, aucun trou, aucun doublon |
| EX-S9.5 | Impression PDF avec numéro, QR code de vérification | SHOULD | — |

## S10 — Expérience et adoption (voir `17` §2.2)

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S10.1 | Chaque action = icône + mot français ; même icône = même sens partout | MUST | Fichier unique d'icônes |
| EX-S10.2 | Fiche dans un panneau latéral : Détail · Pièces · Validation · Tâches · Historique | MUST | — |
| EX-S10.3 | Valeurs par défaut intelligentes (dernier projet, dernière catégorie) ; `Entrée` enregistre | MUST | — |
| EX-S10.4 | Messages en trois parties : quoi, pourquoi, que faire ; ton neutre (« bouclier, pas espion ») | MUST | Relecture des textes |
| EX-S10.5 | Aide intégrée par écran (texte court + vidéo de 2 minutes) | SHOULD | — |

## S11 — Extensibilité (pour ajouter des fonctions plus tard)

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| EX-S11.1 | Modules étanches (paquet `internal`), dépendances vers le bas seulement, pas de cycle | MUST | Test de frontières dans la CI |
| EX-S11.2 | Tout type d'enregistrement s'enregistre dans `RecordTypeRegistry` et reçoit gratuitement historique, pièces, tâches, annotations, workflow | MUST | Ajouter un type = une classe + un enregistrement |
| EX-S11.3 | Événements entre modules fiables (enregistrés dans la transaction, rejoués si échec) | MUST | Test : un auditeur qui échoue est rejoué |
| EX-S11.4 | Chaque écriture porte une **clé d'idempotence** (préparation mobile) | SHOULD | Rejouer la même commande ne crée rien de plus |

---

## Critère de fin de la phase A

Un utilisateur de chaque rôle se connecte, ne voit que sa portée, crée une tâche liée à un
enregistrement, annote une pièce et pose une question ; le responsable reçoit la notification,
répond, voit la différence d'une modification et la marque « Validé » ; le gérant voit tout dans
l'historique et dans « Exceptions » ; la suite d'isolation et le test de frontières sont verts.
