# 20 — Exigences 3 : le workflow

Version 1.0 — 12/12/2026. Phase A' de `17`. Idées détaillées dans `11` §4–§5 (workflow et chaîne
porte par porte type Coficab), `13` (Procore Workflows) et `14` §6 (flux W1–W8).

**But** : un seul moteur qui organise le travail du bureau et du chantier, en séquence le plus
souvent, en parallèle quand il le faut, relié aux notifications et aux tâches, **flexible pour le
gérant mais simple à utiliser**.

**Point de départ** : le moteur d'approbation actuel (modèles, étapes ANY / ALL, délais, règles
par chantier, remplaçants, absences) est bon. On **l'étend**, on ne le refait pas.

---

## 1. Vocabulaire

| Mot | Sens |
|---|---|
| Modèle de flux | Le dessin réutilisable (ex. « Bon de paiement »), versionné |
| Instance | Un flux en cours sur un enregistrement précis (le bon de paiement n° BP-2026-0042) |
| Sujet | L'enregistrement concerné (`RecordRef`) : document, mouvement, projet, ticket… |
| Étape | Un bloc du flux (voir §3) |
| Porte | Une étape avec conditions d'entrée et contrôles de sortie (chaîne type Coficab) |
| Dossier de suivi | Ce que chaque étape ajoute (résultats de contrôle, pièces, signatures), qui suit le sujet |

## 2. Exigences générales

| Id | Exigence | Prio | Acceptation |
|---|---|---|---|
| WF-1.1 | Le sujet d'un flux est **n'importe quel enregistrement** (`RecordRef`) ; le projet est facultatif | MUST | Un flux tourne sur un bon de paiement « Bureau » sans projet |
| WF-1.2 | Chaque type de sujet fournit un **gestionnaire** (ce qu'on peut lire du sujet pour les conditions, ce qui se passe à la fin) ; plus aucun « if » par module dans le moteur | MUST | Ajouter un type de sujet = une classe |
| WF-1.3 | Un sujet a au plus **une instance active par modèle** | MUST | — |
| WF-1.4 | Toute action du flux (assignation, réponse, dérogation, relance) est dans l'historique du sujet | MUST | — |

## 3. Types d'étapes

| Id | Type | Ce qu'il fait | Prio |
|---|---|---|---|
| WF-2.1 | **Réponse** | Un responsable choisit une réponse parmi une liste (Valider, Refuser, Renvoyer, Question…), avec délai et statut du sujet | MUST |
| WF-2.2 | **Condition** | « Si montant > 20 000 alors étape A sinon étape B » ; conditions choisies dans des listes, combinables ET / OU | MUST |
| WF-2.3 | **Parallèle / Jonction** | Ouvre plusieurs branches en même temps ; la jonction attend **toutes** les branches, **une seule** ou **N sur M** | MUST |
| WF-2.4 | **Porte** | Conditions d'entrée (pièces présentes, contrôles passés, ressources disponibles) ; contrôles de sortie manuels (case, valeur, photo, signature) ou automatiques (règle) ; mode BLOCK ou WARN ; dérogation motivée | MUST |
| WF-2.5 | **Action automatique** | Créer une tâche, un document dérivé, changer un statut, envoyer une notification | MUST |
| WF-2.6 | **Attente** | Attendre un événement (ex. « BL reçu ») ou une date (ex. J+8 après dépôt du décompte) | SHOULD |
| WF-2.7 | **Sous-flux** | Lancer un autre modèle et attendre sa fin | LATER |
| WF-2.8 | **Fin réussie / Fin non réussie** | Termine l'instance et fixe le statut final du sujet | MUST |

Règle : **séquence par défaut** ; le parallèle est un choix explicite. On ne peut pas sauter une
étape ni une porte (sauf dérogation tracée par une personne autorisée).

## 4. Responsables, délais, relances

| Id | Exigence | Prio |
|---|---|---|
| WF-4.1 | Responsable d'une étape : une personne, un **rôle**, un **département**, ou un **rôle sur le projet** du sujet (« chef de ce projet ») | MUST |
| WF-4.2 | Étape à plusieurs responsables : **un seul suffit** (ANY) ou **tous** (ALL) — existe déjà | MUST |
| WF-4.3 | Remplaçant automatique si le responsable est absent ou inactif — existe déjà | MUST |
| WF-4.4 | Le créateur du sujet ne valide pas sa propre étape (contrôle `SELF_APPROVAL`) | MUST |
| WF-4.5 | Délai par étape (jours ouvrés, jours fériés du pack pays) ; rappel avant échéance ; alerte de retard ; **escalade** au responsable supérieur après N jours | MUST |
| WF-4.6 | Délégation temporaire décidée par la personne elle-même (congé) | SHOULD |

## 5. Portes et dossier de suivi (chaîne type Coficab)

| Id | Exigence | Prio |
|---|---|---|
| WF-5.1 | Une porte liste ses **conditions d'entrée** ; tant qu'elles ne sont pas remplies, l'étape est visible mais grisée avec la liste de ce qui manque | MUST |
| WF-5.2 | Contrôles de sortie : **manuels** (liste à cocher, valeur saisie avec bornes, photo, signature), **automatiques** (règle calculée, ex. quantité ≤ bordereau, attestation valide, disponible suffisant), ou **les deux** | MUST |
| WF-5.3 | Chaque contrôle a un mode BLOCK ou WARN réglable par le gérant (mêmes règles que `18` S6) | MUST |
| WF-5.4 | Le **dossier de suivi** du sujet accumule, poste après poste, les résultats, pièces, photos et signatures ; il s'imprime en PDF | MUST |
| WF-5.5 | Bibliothèque de contrôles réutilisables (« photo obligatoire », « attestation fiscale valide », « montant ≤ engagement »…) | MUST |

## 6. Déclencheurs, notifications, tâches

| Id | Exigence | Prio |
|---|---|---|
| WF-6.1 | Un modèle se déclenche **à la main**, **par un événement** (ProjetCree, DocumentSoumis, DecompteDepose…) avec conditions, ou **à date** (routine mensuelle) | MUST |
| WF-6.2 | Chaque étape assignée crée un élément dans « Mes actions » ; chaque retard notifie | MUST |
| WF-6.3 | Une étape peut créer des **tâches** (catégorie, responsable, échéance) et attendre qu'elles soient terminées | MUST |
| WF-6.4 | Une étape peut être faite depuis le **chantier** (plus tard sur téléphone) : le modèle marque l'étape « terrain » | SHOULD |

## 7. Construire un flux (le gérant, sans développeur)

| Id | Exigence | Prio |
|---|---|---|
| WF-7.1 | Éditeur visuel simple : blocs Étape, Condition, Parallèle, Porte, Fin, posés de gauche à droite ; pas de langage de programmation | MUST |
| WF-7.2 | Partir d'un **modèle prêt** (§9) et le modifier ; le constructeur actuel Quoi / Quand / Qui / Aperçu reste pour les règles d'approbation simples | MUST |
| WF-7.3 | **Aperçu / simulation** : « avec un bon de 35 000 TND sur le Projet 1, qui recevra quoi ? » avant de publier | MUST |
| WF-7.4 | Un modèle publié est **versionné** ; les instances en cours gardent leur version ; les nouvelles prennent la dernière | MUST |
| WF-7.5 | Activer / désactiver un modèle par projet (opt-out, existe déjà) | MUST |
| WF-7.6 | Seuls les rôles autorisés modifient les modèles ; chaque publication est historisée avec la différence | MUST |

## 8. Voir où en est le travail

| Id | Exigence | Prio |
|---|---|---|
| WF-8.1 | Sur la fiche du sujet : le flux dessiné, étapes faites (vert), en cours (bleu), bloquées (rouge), à venir (gris) | MUST |
| WF-8.2 | Tableau de bord : instances en retard, par étape, par responsable, durée moyenne par étape (où ça bloque) | SHOULD |
| WF-8.3 | Annuler une instance (motif) ; la relancer depuis une étape (personne autorisée) | MUST |

## 9. Les six modèles prêts livrés avec HYDRA

> **Mise à jour 18/12/2026** : le modèle 3 « Bon de paiement » prend le couloir calculé (0, 1 ou 2 personnes) et la validation par lot ; un modèle 7 « Proposition de paiement hebdomadaire » est proposé ; le modèle 6 « Clôture du mois » devient l'écran « Valider le mois » : voir `44` §5–6.


| # | Modèle | Déclencheur | Forme | Lien |
|---|---|---|---|---|
| 1 | **Démarrage de projet** | ProjetCree | Parallèle : administratif (caution, assurances, OS) · finance (budget, avance, comptes) · technique (bordereau, plans) · achats / ST (engagements) → jonction « tout fini » → statut « En cours » | `11` §4.2, `14` W1 |
| 2 | **Demande d'achat → BC** | Demande soumise | Contrôles en parallèle (budget, stock) → condition montant → validation → BC numéroté | `14` W2 |
| 3 | **Bon de paiement** | Bon soumis | Porte « conditions avant paiement » (pièces, attestations, RIB revu, reste dû, disponible) → validation selon montant → exécution → mouvement | `16` §6.3 |
| 4 | **Relevé de caisse chantier** | Relevé soumis | Porte (photo par bon, plafond espèces) → contrôle → validation → réapprovisionnement en transit → confirmation par le porteur (décharge) | `14` W3, `15` §6 |
| 5 | **Paiement sous-traitant** | Décompte ST soumis (phase E) / demande de paiement ST (phase C) | Porte (attestations, crédit non dépassé, pas d'annotation erreur ouverte) → chef de projet → gérant au-delà du seuil → bon de paiement | `14` W5 |
| 6 | **Clôture du mois** | Date (J-3 de fin de mois) | Portes en séquence : transit = 0 · à identifier justifiés · caisses comptées · revues d'argent faites · relevés saisis → clôture par le gérant | `14` W7 |

## 10. Exigences non fonctionnelles

| Id | Exigence | Prio |
|---|---|---|
| WF-10.1 | Une réponse d'étape et ses effets se font dans **une transaction** ; les réactions des autres modules passent par événements (`14` §3) | MUST |
| WF-10.2 | Les tâches planifiées (relances, escalades, routines) tournent une seule fois même avec plusieurs serveurs | MUST |
| WF-10.3 | Tests : chaque type d'étape, chaque modèle prêt de bout en bout, versionnement, remplaçants, délais avec jours fériés | MUST |
| WF-10.4 | Le moteur ne connaît aucun module métier : il dépend seulement des gestionnaires de sujet et de la bibliothèque de contrôles | MUST |

## Critère de fin de la phase A'

Le gérant duplique le modèle « Bon de paiement », ajoute une condition « > 20 000 TND → gérant »,
le simule, le publie ; un bon de 35 000 TND passe la porte (une attestation expirée déclenche un
WARN avec motif), arrive chez le gérant avec notification, est validé ; tout apparaît dans
l'historique et le dossier de suivi. Le modèle « Démarrage de projet » ouvre ses 4 branches en
parallèle et passe le projet « En cours » quand les 4 sont finies.
