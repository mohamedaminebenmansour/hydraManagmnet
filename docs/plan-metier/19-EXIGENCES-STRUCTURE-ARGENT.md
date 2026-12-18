# 19 — Exigences 2 : la structure dont l'argent a besoin (partie argent seulement)

Version 1.0 — 12/12/2026. Phase B de `17`. **Demande du gérant : ne construire de projet,
groupement, tiers, sous-traitant et stock que la partie qui touche l'argent (créer, lire, modifier,
archiver), puis revenir compléter chaque module plus tard.**

Règle de tri utilisée pour chaque champ : **est-ce que le moteur d'argent (phase C) en a besoin
pour savoir d'où vient l'argent, où il va, pour qui, et à la charge de qui ?** Si non, le champ
attend la phase E.

Toutes les règles du socle s'appliquent (`18` : archivage, audit, droits, grilles, historique).
Les champs sont décrits en termes métier, pas en colonnes SQL.

---

## ST-1 — Sociétés (entités) et leurs comptes

**Pourquoi l'argent en a besoin** : chaque dinar appartient à une société ou à un groupement ;
une société a plusieurs banques et plusieurs caisses (`16` §4).

| Champ | Obligatoire | Remarque |
|---|---|---|
| Nom, forme (société / groupement) | oui | — |
| Matricule fiscal | oui pour une société | validé (`TunisianIds` existe) |
| Interne / externe | oui | interne = tenue dans HYDRA ; externe = partenaire présent seulement comme membre |
| Comptes : banque, RIB, intitulé, devise, date d'ouverture | ≥ 1 banque | RIB validé |
| Caisses bureau : nom, porteur | non | — |

| Id | Exigence | Prio |
|---|---|---|
| EX-ST1.1 | Créer, modifier, archiver une société ; une société archivée garde son historique et ses comptes | MUST |
| EX-ST1.2 | Une société a N comptes bancaires et N caisses ; un compte n'appartient qu'à une société ou un groupement | MUST |
| EX-ST1.3 | Un compte ne s'archive que si son solde calculé est nul (contrôle BLOCK) | MUST |
| EX-ST1.4 | Le solde n'est **jamais** un champ saisi ; seul le solde d'ouverture daté est saisi une fois, à la reprise, marqué « départ écrit, non prouvé » | MUST |

**Plus tard (phase E)** : profil complet, logos et documents légaux (existe en partie), signataires.

## ST-2 — Groupements

**Pourquoi** : qui encaisse, qui paie, comment se partagent recettes et dépenses (`16` §4–5).
Choix retenu : **le groupement est une entité** (G-C).

| Champ | Obligatoire | Remarque |
|---|---|---|
| Nom, référence du marché ou de l'accord | oui | — |
| Forme : conjoint / solidaire | oui | décret 2014-1039, articles à vérifier (`16` Q-G7) |
| Membres (société interne ou tiers partenaire) | ≥ 2 | — |
| Mandataire | oui, un seul | — |
| Parts en %, **datées** (valable du … au …) | oui | Σ = 100 % à toute date |
| Mode : M1 mandataire / M2 compte unique / M3 conjoint par lot | oui | `16` §5.1 |
| Base de partage : HT (défaut) | oui | `16` D39 |
| Comptes bancaires propres (mode M2) | si M2 | — |

| Id | Exigence | Prio |
|---|---|---|
| EX-ST2.1 | Assistant de création en 4 questions : membres, parts, mandataire, mode | MUST |
| EX-ST2.2 | Changer une part = nouvelle période datée ; l'ancienne reste (pas de « supprimer et recréer ») | MUST |
| EX-ST2.3 | Contrôles `GROUP_SHARES_NOT_100` et `GROUP_NO_MANDATAIRE` (BLOCK), `GROUP_SHARE_CHANGE_PAST` dans un mois clôturé (BLOCK) | MUST |
| EX-ST2.4 | Chaque membre a un **compte courant** dans le groupement (créé automatiquement, alimenté en phase C) | MUST |
| EX-ST2.5 | Une société peut être dans plusieurs groupements avec des partenaires différents | MUST |

**Plus tard** : répartition des décomptes par lot, refacturation interne, rapports par membre.

## ST-3 — Tiers

**Pourquoi** : tout paiement va à un tiers ; les noms libres de l'Excel sont la source de
nombreux problèmes (`15` §1.4).

| Champ | Obligatoire | Remarque |
|---|---|---|
| Nom, type (personne / société) | oui | — |
| Rôles (plusieurs) : client, fournisseur, sous-traitant, loueur de matériel, partenaire, associé, ouvrier / tâcheron, porteur de caisse, banque, État, autre | ≥ 1 | — |
| Matricule fiscal ou CIN | selon le type | validé |
| RIB (un ou plusieurs, avec date) | pour payer par virement | changement de RIB = revue « Validé » obligatoire (fraude classique) |
| Alias : autres noms (texte de l'Excel, personne ↔ société) | non | « MO RSE » ↔ Personne X ; Personne Y ↔ Société Z |
| Attestations : situation fiscale, CNSS, avec date d'expiration | pour ST et fournisseurs payés au-delà d'un seuil | `13`, `16` §6.3 |
| Taux de RS applicable (défaut du pack pays, modifiable) | non | — |

| Id | Exigence | Prio |
|---|---|---|
| EX-ST3.1 | Un tiers, plusieurs rôles ; pas de doublon (même matricule = alerte) | MUST |
| EX-ST3.2 | Alias reconnus à la saisie et à l'import (proposer le tiers quand un alias est tapé) | MUST |
| EX-ST3.3 | Changement de RIB : revue obligatoire par un second responsable avant tout virement | MUST |
| EX-ST3.4 | Attestation expirée → avertissement (ou blocage réglable) avant paiement ; tâche de relance | MUST |
| EX-ST3.5 | Chaque tiers a un **relevé de compte** (vide en phase B, alimenté en phase C), imprimable et signable | MUST |

**Plus tard** : évaluation des fournisseurs, catalogues, contacts multiples, conditions commerciales.

## ST-4 — Projets et chantiers

**Pourquoi** : toute écriture de coût ou de recette porte un projet (axe), et éventuellement un
chantier (`16` D37).

| Champ | Obligatoire | Remarque |
|---|---|---|
| Code, nom | oui | — |
| Type : marché public, privé, interne (**« Bureau »** pour les frais généraux) | oui | « Bureau » créé automatiquement |
| Porteur : une société **ou** un groupement | oui | — |
| Client (tiers) | sauf « Bureau » | — |
| Montant du marché HT, TVA (ou « TVA suspendue » + n° d'attestation) | pour un marché | `09` §2 |
| Statut : Étude, En cours, Réception provisoire, Garantie, Clôturé | oui | Clôturé = plus de nouvelle dépense (WARN) |
| Chantiers : nom, lieu (GPS facultatif), responsable | ≥ 0 | un chantier = un projet |

| Id | Exigence | Prio |
|---|---|---|
| EX-ST4.1 | Créer un projet en moins d'une minute ; le reste se complète plus tard | MUST |
| EX-ST4.2 | Un chantier appartient à un seul projet (D05) | MUST |
| EX-ST4.3 | Le porteur d'un projet ne change pas après la première écriture d'argent (BLOCK ; sinon avenant tracé) | MUST |
| EX-ST4.4 | Dépense sur un projet clôturé → avertissement | MUST |
| EX-ST4.5 | Les projets existants (V1–V58) sont repris sans perte | MUST |

**Plus tard** : marché complet (M13 : bordereau, OS, attachements, décomptes), planning, équipe projet détaillée.

## ST-5 — Engagements (dont sous-traitants)

**Pourquoi** : un engagement relie un tiers à un projet pour l'argent : combien on lui doit au
maximum, quelle retenue, sur quels chantiers (`15` §8, blueprint §3.1).

| Champ | Obligatoire | Remarque |
|---|---|---|
| Type : sous-traitance, fourniture, location de matériel, service, prêt | oui | — |
| Tiers, projet, chantiers couverts (un ou plusieurs) | oui | plusieurs ST peuvent travailler sur un même chantier |
| Société ou groupement qui s'engage | oui | — |
| Référence (contrat, accord écrit, oral) | oui | « oral » autorisé mais signalé |
| Montant convenu (peut être vide) | non | si vide : WARN à chaque paiement |
| Taux de retenue de garantie ST : 10 / 5 / 0 % | pour un ST | `09`, données SOC-A |
| RS applicable | oui | défaut du tiers |
| Paiement direct par le client (art. 88) | non | — |
| Statut : actif, suspendu, terminé | oui | — |

| Id | Exigence | Prio |
|---|---|---|
| EX-ST5.1 | Un tiers peut avoir plusieurs engagements, sur plusieurs projets | MUST |
| EX-ST5.2 | Tout paiement à un ST ou à un fournisseur sous engagement est rattaché à l'engagement (phase C) | MUST |
| EX-ST5.3 | Contrôle « payé au-delà du crédit » (paiements > décomptes validés − retenue) : WARN par défaut, BLOCK réglable | MUST |
| EX-ST5.4 | « Payé pour le compte du ST » (ses ouvriers, sa location) imputé au compte du ST, jamais une dépense séparée | MUST |
| EX-ST5.5 | Le relevé du ST (= son compte tiers) montre : crédit (décomptes), retenue, payé, solde | MUST |

**Plus tard (M16 complet)** : attachements ST par article, décomptes ST calculés, comparaison avec les attachements client, avenants ST.

## ST-6 — Catégories de recettes et de dépenses

> **Mise à jour 18/12/2026** : la catégorie devient le segment « nature » d'une clé d'imputation à 4 segments (porteur projet / Siège / partagé · lot-ouvrage-article · nature · ressource) ; chaque société a un porteur permanent « Siège » ; voir `46` §1–2.


**Pourquoi** : remplacer le texte libre « Désignation » par une clé de classement (`15` §4.4,
carte des flux §5).

| Id | Exigence | Prio |
|---|---|---|
| EX-ST6.1 | Arbre de catégories par défaut (Recettes travaux, Matériaux, Matériel et engins, Sous-traitance, Main-d'œuvre chantier, Personnel, Charges sociales et fiscales, Frais de bureau, Honoraires, Véhicules, Assurances, Frais financiers, Soumissions, Investissements, Mouvements internes, Partenaires / associés / prêts), modifiable par le gérant | MUST |
| EX-ST6.2 | Les catégories « Mouvements internes » et « Partenaires / associés / prêts » ne comptent **jamais** dans le coût d'un projet | MUST |
| EX-ST6.3 | Correspondance avec les rubriques et familles du module Contrôle, pour comparer l'historique Excel | MUST |
| EX-ST6.4 | Une catégorie utilisée ne se supprime pas ; elle s'archive ou se fusionne avec historique | MUST |

## ST-7 — Stock : le lien minimal avec l'argent

**Pourquoi** : un achat stocké n'est pas un coût de chantier tant qu'il n'est pas sorti vers ce
chantier (`15` §9).

| Id | Exigence | Prio |
|---|---|---|
| EX-ST7.1 | Toute dépense de matériaux a une **destination** : CHANTIER (coût immédiat) ou MAGASIN (valeur en stock) | MUST |
| EX-ST7.2 | Magasins : dépôt central et magasins de chantier | MUST |
| EX-ST7.3 | Une petite liste d'**articles suivis en quantité** (tuyaux, ciment, fer…) ; les autres achats restent en montant seulement | SHOULD |
| EX-ST7.4 | Sortie de magasin vers un chantier = transfert de la valeur vers le coût du chantier (phase C) | SHOULD |

**Plus tard (M17 complet)** : inventaires, valorisation, besoins calculés, écart théorique / réel, lots (`12` §4).

## ST-8 — Caisses chantier (fiche de caisse)

| Champ | Obligatoire |
|---|---|
| Chantier, porteur (personne), date d'ouverture | oui |
| Fonds fixe (montant), plafond par bon, seuil d'alerte (défaut 20 %) | oui |
| Qui confirme les réceptions de transit | oui |

| Id | Exigence | Prio |
|---|---|---|
| EX-ST8.1 | Changement de porteur = PV de passation avec comptage (le nouveau porteur signe) | MUST |
| EX-ST8.2 | Une caisse ne se ferme qu'après comptage final et décision sur l'écart | MUST |

## ST-9 — Matériel (minimal)

| Id | Exigence | Prio |
|---|---|---|
| EX-ST9.1 | Engins et véhicules : nom, propriété (à nous / loué), loueur (tiers), affectation datée à un chantier | SHOULD |
| EX-ST9.2 | Une location passe par un engagement de type « location » (paiements rattachés) | SHOULD |

**Plus tard (M18)** : heures, carburant, entretien, rapport journalier.

---

## Ce que la phase B livre, vu par l'utilisateur

1. Le gérant crée ses sociétés, leurs banques et caisses, ses groupements (assistant), ses projets et chantiers.
2. La saisie crée les tiers avec leurs rôles et alias, et les engagements des ST et loueurs.
3. Le gérant règle l'arbre des catégories.
4. Tout est visible en grilles, historisé, filtré par rôle ; **aucun argent n'est encore saisi**.

## Critère de fin (porte G1)

La structure réelle de SOC-A est saisie : sociétés et comptes, groupements avec parts, projets et
chantiers, tous les ST et loueurs actifs avec leur engagement, arbre de catégories validé par le
gérant. Le gérant confirme : « c'est bien mon entreprise ».
