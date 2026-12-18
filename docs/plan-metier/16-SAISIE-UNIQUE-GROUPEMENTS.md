# 16 — Une seule saisie, des bons signés, des groupements : les choix par module

> **État au 18/12/2026** : contexte. L'argent V1 est codé (voir `docs/modules/cash/README.md`) ; les décisions de `39` §9.3 gagnent sur ce document.

Version 0.1 — 12/12/2026. Auteur : Claude (fil « Prevent cash and caisse problems »).
Statut : **brouillon à relire par le gérant**. Rien n'est codé, rien n'est poussé sur git.
Fait suite à `15-NOYAU-ARGENT.md` (grand livre type banque). Il ne recopie pas SOC-A : c'est un
modèle neuf, pensé pour la Tunisie et prêt pour l'Afrique.

**Comment lire ce document :**
- §1 : ce que vous avez demandé, en une page.
- §2 : ce que font les autres logiciels.
- §3 à §12 : pour chaque module, **2 à 4 choix** issus de la recherche, avec une recommandation.
- §13 : **toutes les questions**, avec des réponses à cocher.

---

## 1. Ce que vous voulez (votre message du 12/12/2026)

| # | Votre demande | Réponse proposée |
|---|---|---|
| V1 | **Une seule source de vérité** : on saisit une fois, et la ligne va partout (banque de la société, caisse du projet, compte du sous-traitant…). | Moteur d'écritures : une opération écrit tous ses effets dans la même transaction (§3). |
| V2 | **Pas de papier ni d'Excel** pour le bon de paiement : HYDRA le crée, et on le signe électroniquement. | Bon de paiement généré, numéroté, avec QR code, signé dans l'application, avec signature certifiée TunTrust en option (§6). |
| V3 | **Pas de saisie en retard** (dans l'Excel, une dépense arrive parfois 2 jours après, ou plus). | Saisie à la source (bureau ou téléphone), relevés importés, contrôle du retard (§3.4). |
| V4 | **Comme une banque** : rien ne se modifie, on annule ou on contre-passe. | Déjà dans `15` §4.2 ; ici, appliqué aux bons et aux documents (§3.3, §6). |
| V5 | **Groupements** de 2 ou 3 sociétés, contrats, partage de l'argent, HT ou TTC. | Le groupement est une entité, avec trois modes de fonctionnement et des parts datées (§4, §5). |
| V6 | **Plusieurs comptes bancaires, plusieurs projets en même temps**, certains en groupement avec des partenaires différents. | Multi-sociétés, multi-banques, multi-projets dans un même espace (§4). |
| V7 | **Très facile** pour la finance, la comptabilité et la trésorerie. | Écrans « je veux faire… », zéro compte comptable à choisir, un seul bouton par geste (§11). |
| V8 | **Pour la Tunisie, et plus tard pour l'Afrique.** | Paramètres par pays : taxes, retenues, plan comptable SCE ou SYSCOHADA, devises, mobile money (§12). |

---

## 2. Ce que font les autres (recherche)

| Logiciel | Ce qu'il fait de bien | Ce qu'on reprend | Ce qui manque pour nous |
|---|---|---|---|
| **Viewpoint Vista / Spectrum** (ERP construction, États-Unis) | Facture fournisseur et paiement passés une fois, puis répartis automatiquement entre grand livre, coût du projet et trésorerie ; retenue par contrat | La saisie unique par sous-registre (fournisseur, ST, projet) | Rien sur la caisse chantier en espèces, les retenues tunisiennes ou les groupements à parts datées |
| **Sage Intacct Construction** | Multi-entités dans un même compte. Pour une coentreprise, Sage **recommande un compte séparé** et décrit aussi comment la faire tourner dans le compte principal ([guide Sage](https://help.sagecm.intacct.com/Content/Modules/ImplementationGuidelines/JV/Implementation_JV.htm)) | Groupement = entité séparée, avec son propre grand livre, dans le même espace HYDRA | Lourd pour une PME ; pas de partage automatique entre membres |
| **Procore Pay** | Le ST dépose sa facture ; une liste de conditions (attestations, renonciation) doit être complète avant tout paiement ; le ST voit ce qui manque ([Procore](https://www.procore.com/blog/procore-pay-introducing-a-modern-approach-to-construction-payments)) | « Conditions avant paiement » : attestation fiscale, CNSS, décompte signé, pièces | Paiement ACH américain ; aucun lien avec les espèces |
| **Sage Batigest, Onaya** (BTP France, Maroc, Afrique de l'Ouest) | Devis → situations → facturation ; trésorerie par chantier ; versions pour l'Afrique (SYSCOHADA) | Facturation de situation HT, TVA, retenue ; le « chantier » comme axe de tout | Caisse chantier faible ; peu de contrôles ; groupements à la main |
| **Odoo** (multi-sociétés, modules caisse) | Multi-sociétés natif, écritures inter-sociétés automatiques, journaux de caisse, avances aux employés | Écriture inter-sociétés générée par une seule opération | Pas de métier marché public tunisien ; trop générique pour les gens du chantier |
| **Banques et fintech** (TigerBeetle, Modern Treasury) | Transferts équilibrés, jamais modifiés, en attente puis confirmés, trois soldes | Déjà repris dans `15` | — |
| **Pratique des groupements** (sociétés en participation, groupements momentanés : [FNTP](https://www.fntp.fr/outils/contratheque/societe-en-participation)) | Gérant ou mandataire, comité, mise en commun du personnel et du matériel, résultat partagé selon les parts | Rôles du groupement et partage du résultat | — |

**Conclusion de la recherche.** Aucun logiciel ne réunit à la fois :
1. la saisie unique du type Vista ;
2. les conditions avant paiement du type Procore ;
3. le multi-sociétés du type Odoo ;
4. la caisse chantier en espèces ;
5. les retenues tunisiennes ;
6. les groupements à parts datées.

C'est la place de HYDRA.

---

## 3. M15 : le moteur « une saisie, tous les effets »

### 3.1 L'idée

L'utilisateur ne choisit jamais un compte comptable. Il choisit **un geste** (« payer un sous-traitant »),
puis remplit **qui, combien, depuis où, pour quel projet**. Le moteur écrit tous les effets **dans la même
transaction** : soit tout est écrit, soit rien ne l'est.

### 3.2 Exemple : vous payez un sous-traitant par virement

> Payer le ST « A » : 10 000,000 TND brut, depuis Banque 1 SOC-A, Projet 1 (groupement SOC-A 60 % /
> partenaire 40 %), retenue à la source de 1,5 %.

| Où ça s'écrit (automatiquement) | Effet |
|---|---|
| Compte Banque 1 SOC-A (relevé de la banque) | −9 850,000 (net), « en attente du relevé » jusqu'au rapprochement |
| Compte du ST « A » (son relevé) | +10 000,000 payé ; reste à lui payer recalculé |
| État, RS à reverser (échéance le 28 ou le 20) | +150,000 dû |
| Vue argent du Projet 1 | −10 000,000 sorti pour le projet |
| Groupement Projet 1 (selon le mode, §5) | Mode « mandataire » : la part du partenaire (4 000) passe sur son compte courant |
| Bon de paiement BP-2026-00123 | Créé, avec QR code, et envoyé pour signature (§6) |
| Ligne attendue au relevé | Rapprochement automatique quand le relevé arrive (même compte, même montant, ± 7 jours) |
| Tâche « pièces » | Si le décompte ST signé manque, rappel automatique (`MISSING_RECEIPT`) |

Personne n'écrit une deuxième fois : ni « dans la feuille du ST », ni « dans la caisse », ni « dans
l'Excel ». Chaque vue lit **la même opération**.

### 3.3 La « caisse du projet » et la « caisse du sous-traitant »

Vous parlez de « caisse du projet » et de « caisse du sous-traitant ». Ce sont trois choses différentes,
et le choix compte :

| Choix | Ce que c'est | Pour | Contre |
|---|---|---|---|
| **A. Le projet est un axe** (recommandé) | Chaque écriture porte un projet. La « caisse du projet » est une **vue calculée** : entrées − sorties du projet. | Simple, rien n'est écrit deux fois, aucun transfert à faire. | Le projet n'a pas de solde d'argent à lui (c'est normal : l'argent est en banque ou en caisse). |
| **B. Le projet a des sous-comptes dédiés** | Une partie de l'argent de la banque est **réservée** au projet (comme un sous-compte bancaire). | Utile pour un groupement à fonds séparés ou un financement par un bailleur. | Il faut des transferts internes ; plus de travail. |
| **C. Le projet a de vraies poches** | Une caisse chantier en espèces et, si besoin, un compte bancaire propre au projet ou au groupement. | C'est la réalité pour les caisses chantier et pour les groupements à compte unique. | Seulement là où l'argent existe vraiment à part. |

**Recommandation : A partout, plus C** pour les caisses chantier et les groupements à compte unique.
B seulement sur demande (bailleur, groupement qui l'exige). Le « compte du sous-traitant » est un
**compte tiers** (voir `15` §4.1) : il montre ce qu'on lui doit et ce qu'on lui a payé. Ce n'est pas une
caisse, sauf si le ST tient lui-même une caisse chantier pour nous. Dans ce cas, c'est une poche avec
lui comme porteur.

### 3.4 Pas de saisie en retard

| Mécanisme | Effet |
|---|---|
| Saisie à la source | Le chef de chantier saisit son bon de caisse **sur le téléphone**, avec une photo, au moment de la dépense (R6 ; en attendant, saisie sur ordinateur par le porteur). |
| Relevés importés | La banque arrive seule ; toute ligne non saisie devient une tâche « à identifier » (`15` §7). |
| Trois dates | Date de l'opération, date de saisie, date de valeur. L'écart entre saisie et opération est mesuré par personne. |
| `LATE_ENTRY` | Saisie plus de 48 h après l'opération : WARN avec motif ; au-delà de 7 jours : validation du responsable financier. |
| `BACKDATED_INTO_CLOSED` | Date dans un mois clôturé : BLOCK (on contre-passe dans le mois ouvert). |
| Tableau « retards de saisie » | Par personne et par caisse, chaque semaine. |

### 3.5 Choix pour le moteur

| Choix | Description | Recommandation |
|---|---|---|
| M15-A | Écritures directes en partie double, visibles par la comptabilité | Non : trop technique pour les utilisateurs |
| **M15-B** | **Gestes métier** (≈ 20 types, `15` §4.4) qui génèrent les écritures selon des **règles paramétrées** | **Oui** : facile pour la finance, juste pour le comptable |
| M15-C | Saisie libre, puis un comptable « impute » plus tard | Non : c'est exactement le problème de l'Excel |

---

## 4. M10 : sociétés, banques, projets, groupements

### 4.1 Le modèle

```
Espace HYDRA (votre abonnement)
 ├─ Société SOC-A (matricule fiscal, comptes Banque 1 SOC-A, Banque 1 …, caisses)
 ├─ Société partenaire B (si elle utilise HYDRA, ou juste en fiche tiers)
 ├─ Groupement « Projet 1 » = SOC-A 60 % + B 40 % (parts datées) → Projet 1
 ├─ Groupement « Projet 2 » = SOC-A 34 % + B 33 % + C 33 % → projet Projet 2
 └─ Projets propres de SOC-A (100 %)
```

- Une société a **N comptes bancaires** et **N caisses**.
- Un projet appartient à **une société** ou à **un groupement**.
- Un groupement réunit **2 sociétés ou plus**. Leurs parts sont **datées** (un avenant peut les changer).
  Il a un **mandataire** et un **mode de fonctionnement** (§5).
- Une même société peut être dans plusieurs groupements, avec des partenaires différents.

### 4.2 Choix pour représenter un groupement

| Choix | Description | Pour | Contre | Qui fait ça |
|---|---|---|---|---|
| G-A | Le groupement n'existe pas : seule la part de SOC-A est saisie | Simple | Faux dès que SOC-A paie pour le groupement (c'est le cas des millions de TND payés directement par le partenaire, vus dans SOC-A) | Petits logiciels |
| G-B | Le groupement est un **projet partagé** avec des parts ; SOC-A saisit tout, et le partenaire a un compte courant | Rapide, proche de la pratique actuelle | Mélange l'argent du groupement et celui de SOC-A | Pratique tunisienne courante |
| **G-C** | **Le groupement est une entité** dans HYDRA (comme une société) : ses comptes, ses projets, ses comptes courants membres ; HYDRA calcule la part de chacun | Juste, transparent, rapports par membre | Un peu plus de paramétrage au début | Sage Intacct (entité séparée), sociétés en participation |

**Recommandation : G-C**, avec un assistant de création en 4 questions (membres, parts, mandataire,
mode). Il absorbe G-B : un groupement « à la main du mandataire » est simplement le mode M1 (§5).

---

## 5. Groupements : faire circuler l'argent

### 5.1 Trois modes (choix par groupement)

| Mode | Qui encaisse le client | Qui paie les dépenses | Ce que HYDRA écrit | Convient à |
|---|---|---|---|---|
| **M1 Mandataire** | Le mandataire, sur son compte | Surtout le mandataire, et parfois un membre directement | Tout dans la comptabilité du groupement ; le compte courant de chaque membre suit ce qu'il a apporté ou reçu | Groupement solidaire géré par une société (cas SOC-A et son partenaire) |
| **M2 Compte unique** | Un compte bancaire **au nom du groupement** | Ce compte, alimenté par des **appels de fonds** | Appels de fonds → apports ; distributions → retraits ; poche propre au groupement | Groupements importants, bailleurs, banques qui l'exigent |
| **M3 Conjoint (par lot)** | Le client paie chaque membre pour son lot | Chaque membre paie son lot | Chez nous, seulement notre lot, plus un suivi de coordination des autres lots | Groupement conjoint, lots séparés |

Le décret 2014-1039 organise les groupements (forme conjointe ou solidaire, mandataire). **Les articles
exacts et les règles de paiement au groupement restent à vérifier dans le texte** (Q-G7) avant d'écrire
les règles métier.

### 5.2 Comment se partage l'argent

| Élément | Règle par défaut (modifiable par groupement) |
|---|---|
| Recettes (décomptes) | Par part datée à la date du décompte, ou par lot (mode M3), ou par avancement réel de chaque membre (choix) |
| Dépenses communes | Par part datée à la date de la dépense |
| Dépenses propres d'un membre (son matériel, ses ouvriers) | 100 % au membre, refacturées au groupement si l'accord le prévoit |
| Base de calcul | **HT**. La TVA suit celui qui facture (§7). Les retenues (RG, RS) suivent la part de recette. |
| Résultat | Recettes HT − coûts HT, partagé selon les parts ; distribution seulement si le solde du groupement le permet (`GROUP_DISTRIB_OVER_CASH`, BLOCK) |
| Apport en nature (le partenaire paie un fournisseur lui-même) | Saisi par le membre ou par le mandataire, puis **confirmé par le membre** (relevé du compte courant signé) |

### 5.3 Une seule saisie dans un groupement

> SOC-A paie 50 000 TND de tubes pour le groupement Projet 1 (mode M1).

Le moteur écrit :
- la banque SOC-A −50 000 ;
- le coût du Projet 1 +50 000 HT/TTC, selon la facture ;
- le compte courant de SOC-A dans le groupement +50 000 (SOC-A a avancé) ;
- la part du partenaire, 40 % = 20 000, visible comme « dû par le partenaire » dans le relevé du groupement.

Le partenaire voit son relevé, s'il a un accès en lecture, ou le reçoit en PDF signé.

### 5.4 Contrôles des groupements

| Clé | Règle | Niveau |
|---|---|---|
| `GROUP_SHARES_NOT_100` | Σ des parts ≠ 100 % à une date | BLOCK |
| `GROUP_NO_MANDATAIRE` | Groupement sans mandataire | BLOCK |
| `GROUP_COST_NO_SPLIT` | Dépense d'un projet de groupement sans clé de partage | IMPOSSIBLE (clé par défaut = parts) |
| `GROUP_PARTNER_UNCONFIRMED` | Apport en nature non confirmé par le membre depuis 30 jours | WARN |
| `GROUP_DISTRIB_OVER_CASH` | Distribution > trésorerie disponible du groupement | BLOCK |
| `GROUP_SHARE_CHANGE_PAST` | Changement de part daté dans un mois clôturé | BLOCK (date d'effet future, ou avenant) |
| `GROUP_INTERCO_UNBALANCED` | Σ des comptes courants membres ≠ solde du groupement | Invariant nocturne |

---

## 6. M14 : le bon de paiement sans papier

> **Mise à jour 18/12/2026** : validation hybride en couloirs vert / orange / rouge (réutilise les modes D141), qui signe selon le moyen de paiement (le bénéficiaire seulement pour espèces et chèque remis), états Autorisé → Émis → Confirmé par la banque : voir `44` §3–4. Ventilation projet / article affichée sur le bon : `46` §4. Prix 2026 : DigiGo 50 TND HT / 2 ans, cachet Enterprise-ID 1 150 TND HT / an (`44` §7).


### 6.1 Ce que HYDRA produit

Chaque sortie d'argent (virement, chèque, espèces, traite) produit un **bon de paiement** :
- numéro sans trou (`BP-AAAA-NNNNN`) attribué à la validation ;
- QR code qui renvoie à l'opération (vérifiable par scan) ;
- tableau brut → retenues → net, montant en lettres ;
- pièces liées (décompte, facture, attachement) ;
- circuit de validation (préparé par → vérifié par → approuvé par, selon le montant).

Pour un paiement en espèces, le bénéficiaire **signe la réception** sur le téléphone ou la tablette, avec
une photo de sa CIN si le montant dépasse un seuil. Le bon signé est figé en PDF, avec son empreinte
(hash) gardée. Pour l'annuler, on crée un **bon d'annulation** lié ; rien ne s'efface.

### 6.2 Choix de signature

| Choix | Valeur | Coût | Recommandation |
|---|---|---|---|
| S1 Signature dans HYDRA (code personnel + code SMS ou e-mail, horodatage, empreinte du PDF, journal) | Preuve interne solide ; signature électronique au sens large | Inclus | **Par défaut** pour tous les bons internes |
| S2 Signature certifiée TunTrust **DigiGo** (certificat sur serveur, validation par code envoyé au téléphone) | Signature électronique certifiée (loi 2000-83) ; fournisseurs agréés : NGSign, Shadoc.io, Discovery E-Sign | ≈ 50 TND HT pour 2 ans + paquets de codes ([Noqta, 2026](https://noqta.tn/en/blog/certificat-numerique-tunisie-tuntrust-ance-2026)) | Pour les **gros montants** et les documents envoyés à l'extérieur (relevé ST signé, PV de groupement) |
| S3 Cachet électronique de société (**Seal**) | Signature automatique au nom de la société (par exemple pour El Fatoora) | Sur devis | Plus tard, avec la facture électronique |
| S4 Papier imprimé, signé, scanné | Habitude actuelle | Temps, pertes | Seulement en secours (bon imprimé avec QR, scan rattaché) |

La loi 2000-83 donne à l'écrit électronique signé la valeur d'un écrit, sauf pour les actes qui doivent
être authentiques ; TunTrust est le seul prestataire accrédité ([DLA Piper](https://dlapiperafrica.com/en/tunisia/insights/2020/electronic-signature-covid19.html), [Noqta](https://noqta.tn/en/blog/certificat-numerique-tunisie-tuntrust-ance-2026)).

**Recommandation : S1 par défaut, S2 au-dessus d'un seuil (Q-S2), S3 en R3** avec El Fatoora.

### 6.3 Conditions avant paiement (repris de Procore, adapté à la Tunisie)

Le bouton « Payer » reste gris tant que la liste n'est pas complète. Le gérant peut forcer, avec un motif.

| Condition | Pour qui |
|---|---|
| Décompte, facture ou attachement validé | ST, fournisseur |
| Attestation fiscale et attestation CNSS valides (date d'expiration) | ST, fournisseur au-dessus d'un seuil |
| RIB vérifié (changement de RIB validé par le gérant) | virements |
| Montant ≤ reste dû (`ST_PAID_OVER_CERTIFIED`) | ST |
| Disponible suffisant sur la poche choisie | tous |
| Paiement en espèces sous le seuil légal (`CASH_OVER_LEGAL_LIMIT`) | espèces |

---

## 7. M13 : HT, TTC, retenues : du décompte à l'argent reçu

### 7.1 Ce que le client public vous verse vraiment

| Ligne | Calcul (exemple : décompte 100 000 HT, TVA 19 %) |
|---|---|
| Travaux HT | 100 000,000 |
| TVA (19 %, ou suspendue sur financement extérieur, `09`) | 19 000,000 |
| **TTC** | **119 000,000** |
| − Retenue de garantie (≤ 10 %, base à confirmer : HT ou TTC, Q-H2) | − 10 000,000 (si sur HT) |
| − Remboursement de l'avance (selon le marché) | − x |
| − Pénalités éventuelles | − y |
| − **Retenue à la source sur la TVA, 25 %** (État, collectivités, entreprises publiques, montants ≥ 1 000 TND) | − 4 750,000 |
| − Retenue à la source sur le montant (1 % / 1,5 % / 0,5 % selon votre taux d'IS) | − 1 190,000 (1 % du TTC, à confirmer) |
| **Net encaissé** | **103 060,000** − x − y |

Sources : RS sur la TVA 25 % et RS sur les achats ([Finco 2026](https://finco.tn/blog/retenue-a-la-source-tunisie-2026), [PwC](https://taxsummaries.pwc.com/Tunisia/Corporate/Withholding-taxes)) ;
taux de TVA 19 / 13 / 7 % ([PwC](https://taxsummaries.pwc.com/Tunisia/Corporate/Other-taxes)).
**À faire confirmer par votre comptable (Q-H1 à Q-H5).**

Pour HYDRA, chaque retenue est **une créance**, pas une perte :
- la RS sur la TVA et la RS sur l'IS sont des **crédits d'impôt** de SOC-A envers l'État (compte tiers État) ;
- la RG est une **créance sur le client**, libérable à une date ;
- l'avance remboursée diminue une dette.

Le décompte crée donc une échéance « net attendu », et l'encaissement solde tout d'un coup (§3).
Le coût et la marge du projet se calculent **en HT** ; la trésorerie se calcule **en net encaissé**.

### 7.2 Choix pour HT et TTC

| Choix | Description | Recommandation |
|---|---|---|
| H-A | Tout en TTC (comme l'Excel) | Non : la marge est fausse, et la TVA récupérable est mélangée au coût |
| **H-B** | **Coût et marge en HT ; trésorerie en net ; la TVA et les retenues sur des comptes tiers** | **Oui** |
| H-C | Saisie HT ou TTC au choix de l'utilisateur ; HYDRA recalcule l'autre | Oui, comme aide à la saisie dans H-B (un bon de caisse est souvent connu en TTC) |

Cas particulier : un fournisseur non assujetti, ou un achat sans facture (bon de caisse). TVA = 0
récupérable, et le coût est égal au TTC payé. La ligne est marquée « non déductible » si les règles
fiscales le demandent.

---

## 8. M16 : sous-traitants

| Choix | Description | Pour | Contre | Recommandation |
|---|---|---|---|---|
| ST-A | Payer à la demande, sans contrat dans HYDRA | Rapide | C'est ce qui a produit des ST payés au-delà de leurs travaux | Non |
| **ST-B** | **Contrat ou bon de commande ST → décomptes ST → paiements plafonnés au reste dû**, avance autorisée paramétrée, RG ST | Juste, simple | Il faut saisir le contrat | **Oui** |
| ST-C | ST-B + portail ST : le ST dépose son décompte et voit ses paiements et ses pièces manquantes (comme Procore) | Moins d'appels, preuve N2 automatique | Les ST doivent avoir un accès | Oui en R6, avec le mobile (`hydra_v0` prévoit déjà le rôle ST) |

Paiement **pour le compte** d'un ST (ses ouvriers, sa location d'engin, son gasoil) : un geste dédié,
imputé à son compte, avec son accord (signature S1 du ST sur le bon, ou acceptation dans son relevé).

---

## 9. M17 : le lien du stock avec l'argent

| Choix | Description | Recommandation |
|---|---|---|
| SK-A | Pas de stock : tout achat est un coût direct du chantier | Seulement en R2, pour démarrer |
| **SK-B** | Destination CHANTIER / MAGASIN à l'achat ; sortie de magasin = coût du chantier au coût moyen | **Oui, dès que le premier magasin existe** (R4) ; le champ est prévu dès R2 (`15` §9) |
| SK-C | Stock « type MES » relié au planning (réservation par tâche) | R5 (`12`) |

Une facture de matériaux se rapproche du **BC** (prix) et du **BL** (quantité reçue, photo).
Une facture sans BL au-delà d'un seuil donne un WARN.

---

## 10. M24 : trésorerie multi-sociétés et multi-projets

| Choix | Description | Recommandation |
|---|---|---|
| T-A | Solde des banques seulement | Non |
| **T-B** | **Position du jour** (disponible, bloqué, transit, engagements, à recevoir) **+ prévision à 13 semaines**, par société, groupement et projet, puis consolidée | **Oui, en R2–R3** (`15` §12) |
| T-C | T-B + scénarios « et si » et délais clients appris | R5 (`12`) |

Règle des groupements : la trésorerie consolidée affiche **la part de SOC-A** dans chaque groupement
(ou 100 % avec la mention « dont part des partenaires »), au choix (Q-T2).

---

## 11. Rendre la finance très facile (ergonomie)

1. **Un écran « Je veux… »** : payer un ST, payer un fournisseur, alimenter une caisse, encaisser un
   décompte, verser une caution, rembourser un porteur… Huit boutons couvrent environ 90 % des gestes.
2. **Zéro compte comptable visible.** Le comptable voit ses comptes dans l'export ; l'utilisateur ne voit
   que des noms.
3. **Avant d'enregistrer** : une phrase claire (« Payer 10 000,000 TND brut au ST A depuis Banque 1 SOC-A,
   Projet 1 ; net viré 9 850,000 ; RS 150,000 à reverser le 20/01 »), plus les soldes **après**.
4. **Contrôles lisibles** : rouge = bloqué (avec la sortie possible), orange = à lire, gris = information.
5. **Le relevé de chaque compte** : banque, caisse, ST, partenaire, porteur, État. On clique sur une ligne,
   et on voit l'opération, ses pièces et le bon signé.
6. **Clavier et listes** : validation en série des cas propres, correction ligne par ligne des cas à problème.
7. **Export comptable** (choix Q-C1) : écritures au format attendu par votre comptable, journal par
   journal, sans ressaisie.

---

## 12. Prêt pour l'Afrique : un « pack pays »

Tout ce qui dépend du pays est un **paramètre daté**, regroupé par pays :

| Élément | Tunisie (défaut) | Exemple Afrique de l'Ouest / Centrale |
|---|---|---|
| Plan comptable de l'export | SCE tunisien | SYSCOHADA (17 pays OHADA) |
| TVA | 19 / 13 / 7 % ; suspension sur financement extérieur | Taux du pays |
| Retenues | RS TVA 25 % (clients publics), RS 1 / 1,5 / 0,5 %, honoraires 3 / 10 %, loyers 10 % | Précompte, retenues du pays |
| Garanties de marché | Décret 2014-1039 | Code des marchés du pays |
| Devise | TND, 3 décimales | XOF / XAF (0 décimale), autres |
| Moyens de paiement | Virement, chèque (loi 2024-41), traite, espèces, DAB | En plus : **mobile money** (Orange Money, Wave, M-Pesa) = une poche avec relevé importé |
| Facture électronique | El Fatoora (TTN) | Selon le pays |
| Signature certifiée | TunTrust | Prestataire du pays |

**Recommandation :** R0–R5 uniquement pour la Tunisie, mais **le code lit tout dans le pack pays** dès R0.
Aucun taux n'est codé en dur (D18). Un deuxième pays = un nouveau pack, sans changer le code.

---

## 13. Toutes les questions (après la recherche)

Répondez par la lettre, ou en une phrase. ★ = notre recommandation.
Les questions bloquantes pour R2 sont en **gras**.

### 13.1 Sociétés, banques, groupements (M10)

| # | Question | Choix |
|---|---|---|
| **Q-G1** | Combien de sociétés gérez-vous dans HYDRA (SOC-A seule, ou aussi d'autres sociétés à vous) ? | a) 1 · b) 2–3 · c) plus |
| **Q-G2** | Combien de comptes bancaires par société, et dans quelles banques ? | liste |
| **Q-G3** | Comment représenter un groupement ? | a) part de SOC-A seulement · b) projet partagé · c) ★ entité groupement |
| **Q-G4** | Pour chaque groupement actuel : membres, parts, mandataire, et mode M1 / M2 / M3 ? | tableau |
| Q-G5 | Les parts peuvent-elles changer pendant le marché (avenant) ? | a) jamais · b) ★ oui, avec une date d'effet |
| Q-G6 | Le partage se fait-il par parts, par lots, ou par avancement réel de chacun ? | a) ★ parts · b) lots · c) avancement · d) selon le groupement |
| Q-G7 | Avez-vous une convention de groupement type (PDF) ? Elle nous permettrait de vérifier les règles de paiement du décret 2014-1039. | fichier |
| Q-G8 | Les partenaires doivent-ils voir leur relevé dans HYDRA (accès en lecture), ou le recevoir en PDF signé ? | a) accès · b) ★ PDF signé · c) les deux |
| Q-G9 | Un partenaire qui paie lui-même un fournisseur : qui saisit ? | a) ★ le mandataire, puis confirmation du partenaire · b) le partenaire lui-même |
| Q-G10 | Faut-il des appels de fonds et des distributions formels (mode M2) ? | oui / non / parfois |

### 13.2 Saisie unique et vues (M15)

| # | Question | Choix |
|---|---|---|
| **Q-U1** | « Caisse du projet » : vue calculée, sous-compte réservé, ou vraie poche ? | a) ★ vue + vraies caisses chantier · b) sous-comptes · c) poche par projet |
| **Q-U2** | Qui peut saisir un paiement, et qui le valide (montants seuils) ? | tableau rôle × seuil |
| Q-U3 | Délai maximal accepté entre l'opération et la saisie avant alerte ? | a) ★ 48 h · b) 24 h · c) 7 jours |
| Q-U4 | Les relevés bancaires : import de fichier, ou lecture du PDF ? Une API bancaire existe-t-elle chez votre banque ? | liste par banque |
| Q-U5 | Garde-t-on la colonne « à la charge de » (SOC-A, partenaire, associé) sur les dépenses ? | a) ★ oui, champ distinct de « payé depuis » · b) non |

### 13.3 Bons de paiement et signature (M14)

| # | Question | Choix |
|---|---|---|
| **Q-S1** | Qui signe un bon de paiement aujourd'hui (préparé, vérifié, approuvé) ? | noms des rôles |
| **Q-S2** | Montant au-dessus duquel la signature certifiée TunTrust (DigiGo) est exigée ? | a) aucun · b) ★ 20 000 TND · c) autre |
| Q-S3 | Avez-vous déjà un certificat TunTrust (ID-Trust, DigiGo, Seal) ? | oui / non |
| Q-S4 | Paiement en espèces : signature du bénéficiaire sur le téléphone + photo de la CIN au-dessus de quel montant ? | a) ★ 500 TND · b) toujours · c) autre |
| Q-S5 | Conditions avant paiement : attestation fiscale et attestation CNSS exigées pour quels tiers et au-dessus de quel montant ? | seuil |
| Q-S6 | Faut-il encore imprimer les bons (archive papier), ou seulement le PDF signé ? | a) ★ PDF seulement · b) impression aussi |

### 13.4 HT, TTC, retenues (M13)

| # | Question | Choix |
|---|---|---|
| **Q-H1** | Vos clients publics retiennent-ils bien 25 % de la TVA et 1 % ou 1,5 % sur le montant ? Sur le TTC ? | confirmer avec un décompte réel |
| **Q-H2** | La retenue de garantie est-elle calculée sur le HT ou sur le TTC ? | HT / TTC / selon le marché |
| Q-H3 | Combien de vos marchés sont à TVA suspendue (financement extérieur) ? | nombre |
| Q-H4 | Quel est votre taux d'IS (pour savoir si la RS est de 1 % ou 1,5 %) ? | 15 % / 20 % / autre |
| Q-H5 | Récupérez-vous les crédits de RS, ou s'accumulent-ils ? (cela change la trésorerie) | réponse libre |
| Q-H6 | Dans un groupement, qui facture le client : le mandataire seul, ou chaque membre pour sa part ? | a) mandataire · b) chaque membre · c) selon le marché |

### 13.5 Sous-traitants et stock (M16, M17)

| # | Question | Choix |
|---|---|---|
| Q-ST1 | Faites-vous un contrat ou un bon de commande écrit pour chaque ST ? | toujours / parfois / jamais |
| Q-ST2 | Avance maximale autorisée à un ST avant son premier décompte ? | % du contrat |
| Q-ST3 | Taux de RG ST, et durée ? | % et mois |
| Q-ST4 | Le portail ST (dépôt de décompte, suivi des paiements) vous intéresse-t-il pour R6 ? | oui / non |
| Q-SK1 | Avez-vous un magasin central, ou tout est-il acheté pour un chantier ? | magasin / chantier / les deux |

### 13.6 Trésorerie, comptabilité, pays (M24, M20)

| # | Question | Choix |
|---|---|---|
| Q-T1 | Plancher de trésorerie en dessous duquel vous voulez une alerte ? | montant |
| Q-T2 | La trésorerie consolidée montre-t-elle la part de SOC-A dans chaque groupement, ou 100 % ? | a) ★ part de SOC-A, avec le détail · b) 100 % |
| **Q-C1** | Quel logiciel ou format utilise votre comptable externe ? | nom ou fichier exemple |
| Q-C2 | Clôture : chaque mois, ou chaque semaine pour les caisses ? | a) ★ caisses chaque semaine, tout chaque mois |
| Q-P1 | L'Afrique : quel pays en premier, et quand ? | pays, année |
| Q-P2 | Avez-vous déjà des paiements par mobile money, ou des chantiers hors de Tunisie ? | oui / non |

Ces questions complètent Q01–Q28 du fichier `07`. Une fois vos réponses reçues, elles deviennent des
règles BR-xx dans les fiches module.

---

## 14. Décisions proposées

| # | Proposition | Recommandation |
|---|---|---|
| D36 | Gestes métier → écritures générées par des règles ; aucun compte comptable visible pour l'utilisateur | Oui (§3.5) |
| D37 | Projet = axe sur toutes les écritures ; vraies poches seulement là où l'argent est à part (caisse chantier, compte de groupement) | Oui (§3.3) |
| D38 | Groupement = entité, avec parts datées, mandataire et mode M1 / M2 / M3 | Oui (§4–5) |
| D39 | Coût et marge en HT ; trésorerie en net encaissé ; TVA, RS et RG sur des comptes tiers | Oui (§7) |
| D40 | Bon de paiement généré, numéroté, avec QR code, signé dans HYDRA ; TunTrust DigiGo au-dessus d'un seuil ; annulation par bon lié | Oui (§6) |
| D41 | Conditions avant paiement (pièces, attestations, RIB, reste dû, disponible) | Oui (§6.3) |
| D42 | Pack pays daté (taxes, retenues, plan comptable, devise, moyens de paiement) dès R0 | Oui (§12) |

---

## 15. Sources

- [Sage Intacct Construction — coentreprise : compte séparé ou compte principal](https://help.sagecm.intacct.com/Content/Modules/ImplementationGuidelines/JV/Implementation_JV.htm)
- [Procore Pay — conditions avant paiement](https://www.procore.com/blog/procore-pay-introducing-a-modern-approach-to-construction-payments)
- [FNTP — société en participation dans le BTP](https://www.fntp.fr/outils/contratheque/societe-en-participation)
- [Finco — retenues à la source en Tunisie, 2026 (dont la RS de 25 % sur la TVA)](https://finco.tn/blog/retenue-a-la-source-tunisie-2026)
- [PwC — Tunisie, retenues à la source](https://taxsummaries.pwc.com/Tunisia/Corporate/Withholding-taxes) et [taux de TVA](https://taxsummaries.pwc.com/Tunisia/Corporate/Other-taxes)
- [DLA Piper Africa — signature électronique en Tunisie, loi 2000-83](https://dlapiperafrica.com/en/tunisia/insights/2020/electronic-signature-covid19.html)
- [Noqta — certificats TunTrust 2026 (ID-Trust, DigiGo, Seal), coûts, applications agréées](https://noqta.tn/en/blog/certificat-numerique-tunisie-tuntrust-ance-2026)
- [KPMG Tunisie — circulaire fiscale de février 2026 (facture électronique étendue aux services)](https://assets.kpmg.com/content/dam/kpmgsites/tn/pdf/circulaires-fiscales/Circulaire%20fiscale%20f%C3%A9vrier%202026%20final.pdf.coredownload.inline.pdf)
- Documents du projet : `09`, `13`, `14`, `15`.
