# 44 — De la commande au relevé de banque : bon de paiement, chaîne des pièces et validation hybride

> **État au 18/12/2026** : codé en partie (facture → paiement V1.3, RIB V1.5, « Valider le mois » V1.6 ; choix exacts : `39` §9.3, D143, D145, D146). Le reste est pour la version 2.

Version 0.1 du 17/12/2026. Recherche et plan seulement : **rien n'est codé**. Publié le 18/12/2026 à la demande du gérant. Suite de `15` §7 (banque et justification),
`16` §6 (bon de paiement sans papier), `20` §9 (modèles de flux prêts), `43` §3 (valeur légale de
la signature) et, dans le dépôt, `39` §9.3 (ordre V1.0 → V1.4, D137) et `core/FLOWS.md` F-02 à F-08.
Les factures (reçues et émises, El Fatoora, TEJ) sont dans le doc frère `45`.

Statut des informations : chaque règle tunisienne a une source en fin de document. Ce qui n'a pas été
lu dans un texte officiel est marqué **(à vérifier)**. Les valeurs de départ proposées par l'expert
sont marquées **(H)** : elles se règlent par société et sont des **paramètres datés** (D18).

## 0. En bref

1. **Ce que fait le gérant aujourd'hui est juste, il faut seulement le rendre rapide.** Le bon de
   paiement signé avant de payer est un contrôle **a priori** (on empêche l'erreur). Le passage du
   relevé de banque en fin de mois est un contrôle **a posteriori** (on trouve l'erreur). Les grands
   ERP font exactement ces deux choses ; ils ne suppriment ni l'une ni l'autre, ils **trient**.
2. **Hybride = trois couloirs selon le risque**, pas « tout automatique » ni « tout à la main » :
   **vert** (validé par les règles, le gérant le voit dans un résumé et peut revenir dessus),
   **orange** (une validation d'un clic, sur le téléphone), **rouge** (deux personnes, signature
   forte). Le couloir est calculé, jamais choisi par celui qui saisit.
3. **Le relevé de banque reste le juge final.** Un bon validé n'est que « autorisé ». Il devient
   « confirmé » quand une ligne du relevé lui correspond. La validation de fin de mois du gérant
   devient un écran de 10 minutes qui ne montre **que les écarts**.
4. **La signature du bénéficiaire dépend du moyen de paiement.** Elle est indispensable pour les
   espèces et le chèque remis en main ; pour un virement, la banque prouve mieux que la signature.
5. **Un seul dossier par achat** : BC → BL → facture → bon → paiement → ligne de relevé, reliés entre
   eux, visibles d'un coup (comme le « flux de documents » de SAP). C'est le « dossier de suivi » du
   doc `20` (WF-5.4) appliqué à l'argent.
6. **Ne pas viser 100 % automatique.** Même chez les meilleurs, environ la moitié des factures passent
   sans intervention humaine (Ardent Partners 2025 : 32,6 % en moyenne, 49,2 % pour les meilleurs).
   Objectif réaliste pour HYDRA : 40–60 % des bons en vert après six mois **(H)**.

## 1. Le processus réel du gérant (message du 17/12/2026)

```
  Bon de paiement fait ──► signé par toutes les parties ──► le gérant paie ──► fin du mois :
  (par qui ? à la main)    (gérant, bénéficiaire)          (virement, chèque,   le gérant prend le relevé
                                                            espèces)             et valide tous les
                                                                                 paiements du mois
```

Ce que ce processus fait bien, et ce qui coûte :

| Point | Ce qui marche | Ce qui coûte ou casse | Lien avec les problèmes réels (`15`, `39`) |
|---|---|---|---|
| Bon avant paiement | Rien ne sort sans accord | Papier perdu, bon fait après le paiement, bon sans pièce jointe | P-retard de saisie, N4 « ligne seule » |
| Signature du bénéficiaire | Preuve de remise (espèces, chèque) | Inutile pour un virement ; difficile quand le bénéficiaire est loin | — |
| Le gérant paie lui-même | Contrôle total | Le gérant est un goulot ; personne ne vérifie le gérant (`39` §9.1-3) | dérogations du gérant |
| Relevé en fin de mois | La banque fait foi (N1) | Travail long à la main ; les écarts trouvés 30 jours trop tard ; les lignes sans bon (prélèvements, frais, agios) ne sont jamais rattachées | `BANK_UNMATCHED_AT_CLOSE` |

## 2. Comment les autres font (recherche)

### 2.1 Grands ERP

| Logiciel | Facture ↔ commande ↔ réception | Paiement | Banque | Ce qu'on reprend |
|---|---|---|---|---|
| **SAP S/4HANA** | Rapprochement à trois (réception MIGO, facture MIRO) ; **clés de tolérance** prix et quantité ; hors tolérance → facture **bloquée au paiement** | Programme de paiement F110 : **proposition** de paiement (toutes les échéances dues), revue, puis exécution ; **BCM** : les paiements sont groupés en **lots**, chaque lot est approuvé selon une règle de montant (ex. > 10 000 : deux niveaux), par un **groupe de signataires** (un membre suffit par niveau), signature simple (mot de passe) ou numérique | Relevé électronique, règles de rapprochement | Proposition de paiement par lot ; approbation par lot et par montant ; blocage de paiement automatique sur écart |
| **Oracle (EBS / Fusion)** | Tolérances de rapprochement ; écart → **retenue (hold)** sur la facture ; workflow d'approbation de facture | Lots de paiement | Rapprochement automatique par règles | La « retenue » nommée : chaque blocage a un motif lisible |
| **Microsoft Dynamics 365** | Politiques de rapprochement à 2 ou 3 voies ; tolérance **prix unitaire** (par article, fournisseur, groupe) et **total** (en % et en montant plafond, l'un ou l'autre fait échouer) ; écart montré par une icône, la facture peut être enregistrée mais attend l'approbation de l'écart | Workflow d'approbation | Rapprochement bancaire avancé | Tolérance double : % **et** montant plafond |
| **Odoo** | Contrôle de facture « sur quantités reçues » ; modules tiers pour le rapprochement à trois | Paiements groupés | **Modèles de rapprochement** : manuels (boutons) ou **automatiques** (conditions : journal, tiers, montant entre bornes, libellé contient / expression) ; le premier modèle qui correspond s'applique, l'ordre compte | Règles de rapprochement bancaire écrites par l'utilisateur, ordonnées |
| **Sage (100, X3)** | Bon de commande → bon de réception → facture ; import du relevé | — | Import relevé | Habitude des comptables tunisiens (Sage est très répandu) : garder les mêmes mots |

### 2.2 Logiciels du BTP

| Logiciel | Ce qu'il fait | Ce qu'on reprend |
|---|---|---|
| **Procore (Invoicing, Pay)** | La situation du sous-traitant est validée **ligne par ligne** ; un onglet **« Conditions de paiement »** liste ce qui doit être vrai pour payer : contrat signé, assurances et documents conformes (avec dates d'expiration), retenues levées, facture approuvée, avenants signés, renonciations aux privilèges (lien waivers) ; **retenues** sur une facture ou sur **tout un fournisseur** (seuls les administrateurs paiement les lèvent) | Déjà repris dans `16` §6.3 ; on ajoute la **retenue par fournisseur** (ex. attestation CNSS expirée → tous ses bons bloqués) |
| **Oracle Textura** | Paiement des sous-traitants piloté par la conformité (documents, renonciations) avant paiement, lié à l'ERP | La conformité est une **porte**, pas un rappel |
| **Pratique française / tunisienne (Sage Batigest, logiciels locaux)** | Bon de commande, bon de livraison, facture, puis règlement ; le comptable externe fait le lettrage et le rapprochement bancaire chaque mois ou chaque trimestre | Ne pas changer les mots ; donner au comptable un export propre (`39` A1) |

### 2.3 Chiffres utiles

- Coût moyen de traitement d'une facture : 9,40 $ en moyenne, 2,78 $ pour les meilleurs ; durée
  moyenne 9,2 jours ; taux « sans contact » 32,6 % en moyenne, 49,2 % pour les meilleurs ; environ
  14 % de factures en exception (Ardent Partners, 2025).
- Rapprochement bancaire par règles puis aide pour les cas ambigus : 85–95 % des lignes rapprochées
  automatiquement sont annoncées par un intégrateur tunisien ; les banques tunisiennes (BIAT,
  Attijari, Amen, STB, BNA…) donnent des relevés en **MT940, CSV ou PDF** selon la banque
  (source commerciale, chiffres non vérifiés).

**Leçon** : partout, l'automatique traite le cas normal et **range** les exceptions dans une file ;
une personne traite la file. Personne de sérieux ne paie sans personne.

## 3. Le principe hybride pour HYDRA

### 3.1 Trois moments de contrôle

| Moment | Question | Qui | Outil HYDRA |
|---|---|---|---|
| **A priori** (avant de payer) | Doit-on payer, combien, à qui ? | Règles + personnes selon le couloir | Bon de paiement et ses couloirs (§4) |
| **Au moment** (on paie) | Le paiement part-il vers le bon RIB, du bon compte ? | Celui qui exécute (le gérant aujourd'hui) | Ordre de virement / chèque produit par HYDRA, RIB verrouillé (`39` §9.1-1) |
| **A posteriori** (après) | Ce qui est sorti de la banque correspond-il à ce qui était autorisé ? | Règles de rapprochement + gérant en fin de mois | Import du relevé, rapprochement, validation du mois (§6) |

L'idée hybride du gérant tient en une phrase : **les règles font le travail répétitif, les personnes
décident des exceptions, et tout ce que les règles ont validé reste visible et annulable par une
personne pendant un délai**.

### 3.2 Les trois couloirs

Le couloir d'un bon est calculé à partir de critères de risque. Le **pire** critère gagne.

| Critère | Vert si… | Orange si… | Rouge si… |
|---|---|---|---|
| Pièce de base | Facture rapprochée à 3 voies dans la tolérance, ou échéance d'un contrat récurrent au montant prévu, ou décompte ST approuvé | Pièce présente, petit écart dans la tolérance « visée » | Pas de pièce, ou écart hors tolérance |
| Montant | ≤ seuil vert (H : 2 000 TND) | ≤ seuil rouge (H : 20 000 TND, = Q-S2 de `16`) | > seuil rouge |
| Cumul 30 jours même tiers + même chantier (D138) | ≤ seuil vert | ≤ seuil rouge | > seuil rouge |
| Tiers | Connu, déjà payé ≥ 3 fois, attestations valides | Nouveau tiers, ou attestation qui expire dans < 15 jours | Attestation expirée, tiers sous retenue |
| RIB | Même RIB que les paiements précédents | — | **Nouveau RIB ou RIB changé** (toujours rouge, `NEW_RIB`) |
| Moyen | Virement | Chèque | Espèces au-delà du seuil (H : 500 TND) ; espèces ≥ 5 000 TND = interdit par défaut (`CASH_OVER_LEGAL_LIMIT`) |
| Disponible | Suffisant sur la poche choisie | Suffisant mais passe sous le plancher de trésorerie | Insuffisant |
| Doublon possible | Aucun | `DUPLICATE_PAYMENT` WARN | `DUPLICATE_INVOICE` BLOCK |
| Qui a saisi | Un autre que celui qui valide | — | Celui qui saisit est aussi bénéficiaire |

| Couloir | Qui valide | Comment | Signature |
|---|---|---|---|
| **Vert** | Les règles (le « valideur automatique », un utilisateur système nommé et journalisé) | Le bon passe à « Autorisé » tout de suite ; il apparaît dans le **résumé du jour** du gérant ; le gérant peut le **retirer** tant qu'il n'est pas payé ; un **sondage** (H : 5 % des verts, tirés au hasard) est envoyé au gérant pour un vrai contrôle | Cachet système (empreinte + horodatage), pas de signature humaine |
| **Orange** | Une personne : le gérant, ou le responsable financier sous un plafond délégué | Un clic sur le téléphone, avec le dossier de l'achat en un écran ; validation **par lot** possible (§5.2) | Signature simple dans HYDRA (S1 de `16` : code personnel + code SMS) |
| **Rouge** | Deux personnes différentes (ex. responsable financier puis gérant), jamais celui qui a saisi (`SELF_APPROVAL`) | Lecture du dossier obligatoire (le bouton s'active après ouverture des pièces) | S1 pour la première, **certifiée TunTrust (DigiGo)** pour la seconde au-dessus du seuil Q-S2 |

Règles du couloir :

- Le gérant règle les seuils **par société** ; chaque changement de seuil est journalisé et visible
  dans le pack de clôture du mois.
- Le gérant peut **forcer** (passer un bon rouge en orange) avec un motif ; le forçage reste rouge
  dans les tableaux (`39` §9.1-3, dérogations listées pour le comptable).
- **Apprentissage prudent** : un tiers qui a eu 3 bons orange validés sans remarque peut être
  proposé en vert ; c'est une **proposition** au gérant, jamais un changement silencieux.
- Une famille (gérant et associés) n'est pas une banque : au départ, **tout est orange ou rouge**
  (mode « apprentissage », H : trois mois) ; le vert s'ouvre quand le gérant le décide.

### 3.2 bis Lien avec ce qui est déjà codé (D141, V1.2, 18/12/2026)

La V1.2 (PR #87) a déjà posé la même idée pour les opérations bancaires : dans « Règles de la
trésorerie » (D141), le gérant choisit au-dessus d'un montant *Aucun contrôle*, *Vérification
après* (« Vu » par celui qui ferme le mois) ou *Deuxième personne avant*. Les couloirs du bon de
paiement **réutilisent ces trois modes** au lieu d'en inventer d'autres :

| Couloir | Mode D141 réutilisé | Ce qui s'ajoute pour le bon |
|---|---|---|
| Vert | *Vérification après* (le « Vu » arrive dans « Mes actions » de qui ferme le mois) | Critères de risque du §3.2 ; sondage ; retrait avant paiement |
| Orange | Une personne avant (le valideur du flux F7) | Validation par lot |
| Rouge | *Deuxième personne avant* | Signature certifiée au-delà de Q-S2 |

*Aucun contrôle* reste possible pour une très petite société (une seule personne) : tous les bons
sont alors au mieux « vert », et la clôture du mois reste le seul contrôle.

### 3.3 Pourquoi pas « tout automatique »

- Les fraudes réelles dans le BTP changent surtout le **RIB** du bénéficiaire, pas le montant (`39`
  §9.1-1) : seule une personne peut juger un changement de RIB.
- Les règles ne savent pas qu'un fournisseur a mal livré mais que le chef de chantier ne l'a pas dit.
- En Tunisie l'exécution du virement passe par la banque en ligne du gérant (clé ou code de la
  banque) : HYDRA ne peut pas payer seul, et ne doit pas (secret bancaire, sécurité).

### 3.4 Pourquoi pas « tout à la main »

- Le gérant signe aujourd'hui des petits bons répétés (gasoil, loyers, STEG, eau, salaires) dont
  le risque est faible : c'est du temps perdu et cela fatigue l'attention pour les gros bons.
- La revue du relevé « ligne par ligne » sur papier rate les lignes sans bon (frais, agios,
  prélèvements) et trouve les écarts trop tard.

## 4. Le bon de paiement : objet, états, signatures

### 4.1 Ce qu'est le bon (et ce qu'il n'est pas)

Le bon de paiement est une **pièce interne d'autorisation** : il dit « la société accepte de payer
ce montant à ce tiers pour ces pièces ». Il n'est pas exigé par la loi fiscale ; les preuves fiscales
sont la **facture** (électronique quand c'est obligatoire, doc `45`), la **ligne de relevé** et, s'il
y a retenue à la source, le **certificat de retenue** (plateforme TEJ, doc `45` §5). Le bon relie
ces trois preuves. C'est pourquoi il peut être signé électroniquement de façon simple pour l'usage
interne, et de façon certifiée seulement quand il sort de la société ou dépasse un seuil.

### 4.2 Contenu (complète `16` §6.1)

- Numéro sans trou `BP-AAAA-NNNNN` attribué à l'autorisation (pas au brouillon).
- Tiers (choisi dans la liste, jamais en texte libre), RIB verrouillé, moyen, poche de départ.
- Pièces réglées : factures, échéances, décompte ST, avec le **reste dû** avant et après.
- Brut → retenues (RS, RG ST, pénalités, avances à récupérer) → **net à payer** ; montant en lettres
  (règles de `43` §5.4).
- Clé d'imputation héritée (porteur projet ou Siège, lot, article, nature : ART-02 de `35`), jamais ressaisie ; le bon **montre** la ventilation par projet et article (détail et maquette : doc `46` §4).
- Couloir calculé et **liste des critères** qui l'ont fixé (le valideur voit pourquoi c'est rouge).
- QR code vers l'opération (vérifiable par scan), empreinte du PDF figé.

### 4.3 Cycle de vie

> 18/12/2026 : l'état **Confirmé** n'est pas codé. Dans HYDRA, « payé » veut dire « validé », pas « vu à la banque ». Prévu en V1.10
> sous forme de marque « vu en banque » (`docs/modules/cash/QUI-FAIT-FOI.md` §4, point 3).

```mermaid
stateDiagram-v2
  [*] --> Brouillon : créé à la main ou proposé par HYDRA
  Brouillon --> AValider : soumis (couloir calculé)
  AValider --> Autorise : vert (règles) / orange (1 personne) / rouge (2 personnes)
  AValider --> Refuse : motif obligatoire
  Autorise --> Emis : virement ordonné, chèque remis, espèces remises
  Emis --> Confirme : ligne de relevé rapprochée (N1) ou décharge signée (espèces)
  Emis --> Rejete : chèque rejeté, virement retourné
  Autorise --> Retire : le gérant retire un vert avant paiement
  Confirme --> [*]
  Rejete --> Brouillon : nouveau bon lié
```

Règles d'état :

- Le **grand livre** est écrit à l'état **Émis** (argent sorti ou engagé : un chèque émis réduit le
  disponible, `15` §7.1). « Confirmé » ne crée pas d'écriture, il ajoute la preuve N1.
- Annuler un bon émis = **contre-passation** liée, jamais suppression (`31`, D139).
- Un bon resté « Émis » sans ligne de relevé au-delà de N jours (H : virement 5 jours ouvrés,
  chèque 60 jours) devient une tâche « paiement non vu à la banque ».

### 4.4 Qui signe quoi, selon le moyen de paiement

| Moyen | Signature de la société | Signature du bénéficiaire | Preuve de sortie |
|---|---|---|---|
| **Virement** | Selon le couloir (§3.2) | **Aucune** : un avis de virement (PDF du bon) lui est envoyé par e-mail ou SMS | Ligne de relevé (N1) |
| **Chèque** remis en main | Selon le couloir ; le chèque est signé à la main par le signataire bancaire | **Décharge** : « reçu le chèque n° … » signée sur le téléphone ou la tablette | Débit du chèque sur le relevé (N1), suivi `ÉMIS → REMIS → DÉBITÉ` |
| **Espèces** | Selon le couloir | **Obligatoire** sur le téléphone, avec photo de la CIN au-delà de Q-S4 (H : 500 TND) | Décharge signée (N2–N3) ; jamais de N1 possible |
| **Traite / effet** | Selon le couloir | Acceptation de l'effet (papier, scannée) | Débit à l'échéance (N1) |
| **Paiement par le partenaire du groupement** | — | Relevé de partage signé par le partenaire (N2, `16` §5) | Relevé de partage |

Le bénéficiaire qui n'a pas de compte HYDRA signe par un **lien à usage unique** (SMS) qui ouvre le
bon en lecture et un bouton « Je confirme avoir reçu » ; l'horodatage, le numéro de téléphone et
l'empreinte sont gardés. C'est une signature électronique simple : bonne preuve interne, pas une
signature certifiée (§7).

## 5. La chaîne complète, de la commande au relevé

### 5.1 Le dossier de l'achat

```mermaid
flowchart LR
  DA[Demande d'achat<br/>chantier] --> BC[Bon de commande]
  BC --> BL[BL / réception<br/>par ligne]
  BL --> FF[Facture fournisseur<br/>doc 45]
  FF --> EC[Échéance à payer]
  ST[Attachement ou décompte ST] --> EC
  RC[Contrat récurrent<br/>loyer, STEG, leasing] --> EC
  EC --> BP[Bon de paiement]
  BP --> PA[Paiement émis]
  PA --> RB[Ligne de relevé]
  RB --> CM[Clôture du mois]
```

Chaque objet garde un lien vers le précédent et le suivant ; l'écran « Dossier » d'un achat les
montre tous sur une ligne de temps, avec qui a validé quoi et quand (comme le « flux de documents »
de SAP et le « dossier de suivi » WF-5.4 de `20`). Les écarts sont des **étiquettes** sur la chaîne
(« facturé > reçu de 3 % », « payé, pas encore vu en banque »).

### 5.2 Les étapes, avec ce qui peut être automatique

| Étape | Objet | Validation automatique (vert) | Validation humaine (orange / rouge) | Contrôles BLOCK / WARN | Lien |
|---|---|---|---|---|---|
| 1 | Demande d'achat | Article du catalogue, dans le budget de la ligne, cumul 30 jours < seuil | Hors budget, hors catalogue, urgence | Budget dépassé (WARN), cumul 30 j (D138) | `20` modèle 2, FLOWS F-02 |
| 2 | **Bon de commande** | Prix ≤ dernier prix ou prix contrat + tolérance, fournisseur habituel | Nouveau fournisseur, gros montant | Visa cumulé (D135, D138) | F-02 (déjà codé : F7) |
| 3 | **BL / réception** | Quantité reçue = commandée, photo jointe, chef de chantier confirme | Partiel, non conforme, substitué (R50) | Reçu > commandé + tolérance (BLOCK ou visa) | F-03, `33` K2 |
| 4 | **Facture fournisseur** | Rapprochement à 3 voies dans la tolérance (§5.3) ; facture El Fatoora lue sans saisie (doc `45`) | Écart hors tolérance, facture sans BC (services), sans BL | `DUPLICATE_INVOICE` BLOCK ; facturé > reçu × prix + tolérance | F-05, doc `45` |
| 5 | **Échéance** | Créée par la facture (conditions de paiement du tiers) ou par le contrat récurrent | Changement de date ou d'échéancier | — | `15` §12 |
| 6 | **Proposition de paiement** | HYDRA propose chaque semaine (H : lundi) les échéances dues, triées par couloir, dans la limite du disponible et du plancher | Le gérant coche / décoche, change la poche | Disponible, plancher de trésorerie | comme SAP F110 |
| 7 | **Bon de paiement** | Couloir vert | Orange : un clic ; rouge : deux personnes | `16` §6.3 conditions avant paiement | `20` modèle 3, FLOWS F-07 |
| 8 | **Paiement** | — (toujours une personne exécute) | Le gérant exécute dans la banque en ligne, ou remet le chèque | RIB verrouillé, chèque > 30 000 TND (WARN) | `15` §7 |
| 9 | **Relevé de banque** | Rapprochement sûr (§6.2) | Propositions à confirmer, « à expliquer » | `BANK_STATEMENT_GAP` BLOCK de l'import | V1.2, `15` §7 |
| 10 | **Clôture du mois** | Portes automatiques (transit = 0, relevés importés) | Le gérant valide le mois (§6.3) | `BANK_UNMATCHED_AT_CLOSE` BLOCK | `20` modèle 6, F8 |

Validation **par lot** (étape 6–7) : le gérant reçoit le lundi « 23 bons proposés : 15 verts
(4 820 TND), 6 orange (18 300 TND), 2 rouges (61 000 TND) ». Il valide les orange en un geste après
avoir parcouru la liste, puis ouvre les deux rouges un par un. C'est la même idée que les lots
d'approbation de SAP BCM.

### 5.3 Le rapprochement à trois (et à deux) : règles proposées

| Cas | Comparaison | Tolérance de départ (H, réglable par société, par fournisseur, par famille d'articles) |
|---|---|---|
| Achat de fournitures avec BC et BL | Facture ↔ BC (prix) ↔ BL (quantité) **par ligne** | Prix unitaire : ± 1 % **et** ≤ 50 TND par ligne ; quantité : 0 (on paie ce qui est reçu) ; total facture : ≤ 5 TND d'écart d'arrondi |
| Services sans réception physique (location d'engin, transport, étude) | Facture ↔ BC ou contrat ↔ **attestation de service fait** (chef de chantier : jours d'engin, voyages) | Quantité : 0 ; prix : 0 |
| Contrat récurrent (loyer, leasing, STEG, eau, téléphone) | Facture ↔ montant attendu du contrat | ± 10 % pour les consommations, 0 pour loyers et leasing |
| Sous-traitant | Décompte ST ↔ attachement approuvé ↔ contrat ST | Cumul payé ≤ cumul attaché approuvé (`ST_PAID_OVER_CERTIFIED`) |
| Facture sans BC | Pas de rapprochement possible | Toujours **orange** au minimum ; trois factures sans BC du même fournisseur → proposition de créer un contrat ou un BC ouvert |

Deux tolérances (pourcentage **et** montant plafond, comme Dynamics 365) parce qu'un pourcentage
seul laisse passer de gros écarts sur de gros montants.

## 6. Fin du mois : la validation du gérant devient un écran court

### 6.1 Ce qui change

Aujourd'hui : le gérant prend le relevé et pointe chaque paiement à la main.
Demain : HYDRA a **déjà** importé et rapproché le relevé au fil du mois (import hebdomadaire
conseillé, H) ; le gérant ne regarde que ce qui reste.

### 6.2 Règles de rapprochement (complète `15` §7.1)

Ordre d'application, le premier qui marche gagne (comme les modèles d'Odoo). La V1.2 a codé le
cas sûr (règle T8 de `modules/tresorerie.md`, ici R-3) et « Créer l'opération » (R-6) :

| # | Règle | Résultat |
|---|---|---|
| R-1 | Même compte + numéro de chèque du bon = numéro de chèque de la ligne | **Automatique** |
| R-2 | Même compte + même montant au millime + référence du bon (`BP-…`) trouvée dans le libellé | **Automatique** |
| R-3 | Même compte + même montant + date ± 7 jours + un seul bon candidat | **Automatique** |
| R-4 | Plusieurs candidats, ou 1 ligne = N bons (virement groupé), ou N lignes = 1 bon | **Proposé**, une personne confirme |
| R-5 | Règle écrite par le gérant sur le libellé (« FRAIS TENUE COMPTE », « AGIOS », « COMMISSION ») | Écriture de frais **proposée** avec la bonne catégorie ; automatique après 3 confirmations (H) |
| R-6 | Ligne débit sans bon | « **Paiement sans bon** » : tâche au gérant, avec bouton « créer le bon après coup » (marqué en retard, `MISSING_RECEIPT`) |
| R-7 | Ligne crédit | Rapprochée avec les encaissements attendus (décompte client, `39` §9.1-7) |

Le texte du virement ordonné par le gérant devrait contenir le numéro `BP-…` : c'est ce qui rend
R-2 sûre. HYDRA met ce numéro dans l'ordre de virement qu'il prépare (§5.2 étape 8).

### 6.3 L'écran « Valider le mois » (modèle 6 de `20`, version argent)

```
Mois de novembre 2026 — Banque 1, compte courant
  Relevé importé : oui (solde début = fin octobre ✔, solde fin = PDF ✔)
  Lignes : 142   Rapprochées auto : 118   Confirmées par une personne : 17   Restent : 7
  ├─ 3 paiements sans bon (créer le bon / expliquer)
  ├─ 2 bons émis non vus en banque (chèques en circulation, normal)
  ├─ 2 frais bancaires à catégoriser
  Couloir vert du mois : 64 bons, 9 870 TND — sondage : 3 bons à regarder (ouvrir)
  Dérogations du gérant : 2 (motifs listés)
  Écart non expliqué : 0,000 TND  ✔
  [ Valider le mois ]  (signature certifiée du gérant ; le mois est fermé, F8)
```

Le gérant **valide le mois**, pas chaque ligne. Sa signature porte sur le **pack de clôture**
(PDF : relevé, lignes rapprochées, exceptions, dérogations, sondage), remis au comptable externe.
Après validation, toute correction passe par une contre-passation dans le mois ouvert suivant
(D139).

## 7. Signature électronique en Tunisie : ce qu'on peut faire, ce que ça vaut

Repris de `16` §6.2 et `43` §3, avec les prix 2026 vérifiés.

| Niveau | Ce que c'est | Valeur | Coût 2026 | Usage HYDRA |
|---|---|---|---|---|
| **Visuel** (image de signature et cachet sur un PDF) | Une image | **Aucune valeur de signature** ; à protéger comme un secret (`43` §3) | — | Jamais présenté comme une signature |
| **S1 — signature simple HYDRA** | Code personnel + code SMS, horodatage, empreinte du PDF, journal | Signature électronique au sens large : preuve interne, mais valeur probante plus faible devant un juge qu'une signature certifiée (à apprécier par le juge) **(à vérifier avec un avocat)** | Inclus | Couloir orange, décharges des bénéficiaires, validations internes |
| **S2 — DigiGo (TunTrust)** | Certificat de personne sur serveur, code PIN + SMS ; identification par SMS ou appel vidéo avec un agent agréé | Signature électronique **certifiée** (loi 2000-83 ; TunTrust = Agence nationale de certification électronique) | 50 TND HT pour 2 ans (60,500 TTC) | Couloir rouge au-delà de Q-S2, validation du mois, documents envoyés à l'extérieur |
| **ID-Trust (TunTrust)** | Certificat sur clé USB | Certifiée | 350 TND HT pour 2 ans | Seulement si DigiGo ne convient pas (TUNEPS, `43` §2.4) |
| **S3 — cachet électronique Enterprise-ID** | Certificat **de la société** (raison sociale + matricule fiscal), signe automatiquement | Intégrité et origine des documents de la société | 1 150 TND HT / an, 2 215 TND HT / 2 ans | Factures El Fatoora émises, avis de virement, pack de clôture (doc `45`) |

Choix proposé (D-BP4) : S1 partout par défaut ; S2 (DigiGo) pour le gérant dès le départ, parce
qu'il coûte peu et sert aussi à TUNEPS et à El Fatoora ; S3 seulement quand le volume de factures
émises le justifie (sinon signature par facture chez un opérateur agréé, doc `45` §4).

Intégration technique de DigiGo dans HYDRA : **plus tard** (V3). En attendant, le gérant signe le
pack de clôture PDF avec DigiGo **hors de HYDRA** et le dépose ; HYDRA vérifie que la signature
couvre bien l'empreinte du PDF produit.

## 8. Rôles et budget de clics (premières valeurs, H)

| Rôle | Routine | Clics visés |
|---|---|---|
| Gérant | Lundi : valider la proposition de paiement | ≤ 3 clics pour tous les orange ; 1 écran par rouge |
| Gérant | Fin de mois : valider le mois | ≤ 10 minutes s'il reste < 10 exceptions |
| Responsable financier / comptable interne | Chaque jour : file des factures en exception, rapprochements proposés | 1 clic par proposition sûre |
| Chef de chantier | Confirmer une réception (BL) ou un service fait | 2 clics + photo, sur le téléphone (plus tard, phase mobile) |
| Bénéficiaire (sans compte) | Confirmer la réception d'espèces ou d'un chèque | 1 lien SMS, 1 bouton |

## 9. Ce que cela change dans les docs existants

| Doc | Changement proposé (à faire au moment où le gérant autorise de pousser) |
|---|---|
| `16` §6 | Ajouter les couloirs (§3.2) et la table « qui signe selon le moyen » (§4.4) ; Q-S1 à Q-S6 restent valables |
| `20` §9 modèle 3 « Bon de paiement » | Ajouter la condition de couloir et la validation par lot ; nouveau modèle 7 « Proposition de paiement hebdomadaire » |
| `15` §7.1 | Remplacer la liste de règles de rapprochement par R-1 à R-7 (§6.2), ajouter « paiement sans bon » |
| `core/FLOWS.md` F-07 (dépôt) | « 3 visas » devient « visas selon le couloir (0, 1 ou 2 personnes) » ; état « Confirmé » ajouté après « Payé » |
| `modules/tresorerie.md` (dépôt) | Règles de rapprochement et écran « Valider le mois » |
| `39` §9.3 (dépôt) | V1.2 = rapprochement R-1 à R-6 ; V1.3 = bon de paiement avec couloirs (vert fermé au départ) |

Rien de cela ne contredit D137 à D139 ; le couloir vert reste **fermé** en V1 (tout est orange ou
rouge), ce qui garde la V1 simple.

## 10. Ordre de construction proposé (dans l'ordre D137)

| Étape | Contenu | Quand |
|---|---|---|
| V1.2 | **Fait (PR #87, D140, D141)** : import Excel / CSV, rapprochement sûr (= R-3), « Créer l'opération » (≈ R-6), « À expliquer » vieilli, clôture bloquée par les lignes non expliquées. Reste à ajouter : R-1 (n° de chèque), R-2 (n° `BP-…` dans le libellé), R-4 (1:N, découpage d'une ligne), écran « Valider le mois » en une page | V1.2 fait ; le reste en V1.3 / V2 |
| V1.3 | Bon de paiement : états §4.3, signatures selon le moyen §4.4, couloirs orange et rouge seulement (vert fermé), décharge par lien SMS | V1, comme prévu |
| V2.a | Proposition de paiement hebdomadaire et validation par lot ; règles R-5 (frais) | V2 |
| V2.b | Couloir vert ouvert par le gérant, résumé du jour, sondage, retrait avant paiement | V2, après 3 mois de données |
| V2.c | Rapprochement à trois automatique avec tolérances (§5.3) | V2, avec les achats (`33` K2) |
| V3 | DigiGo intégré, fichier de virements groupés pour la banque (format par banque, à vérifier), apprentissage des propositions vert | V3 |

## 11. Décisions proposées

| Id | Décision proposée |
|---|---|
| **D-BP1** | Validation **hybride par couloirs** vert / orange / rouge, calculée par HYDRA ; le gérant règle les seuils par société (paramètres datés) |
| **D-BP2** | Le couloir vert est **fermé** au démarrage ; le gérant l'ouvre quand il le décide (mode apprentissage, H : 3 mois) |
| **D-BP3** | Un bon validé = « Autorisé » ; seule une ligne de relevé (ou une décharge pour les espèces) le rend « Confirmé » |
| **D-BP4** | Signature : S1 par défaut ; DigiGo pour le gérant (rouge et clôture du mois) ; cachet Enterprise-ID seulement si le volume de factures émises le justifie |
| **D-BP5** | Le bénéficiaire signe seulement pour les espèces et les chèques remis en main ; pour un virement il reçoit un avis |
| **D-BP6** | Le gérant valide **le mois** (pack de clôture signé), pas chaque ligne ; il ne voit que les exceptions et un sondage des verts |
| **D-BP7** | Un nouveau RIB ou un RIB changé met **toujours** le bon en rouge, même pour un petit montant |
| **D-BP8** | HYDRA n'exécute jamais un paiement lui-même ; il prépare l'ordre (avec le n° `BP-…` dans le libellé) |

## 12. Questions pour le gérant

| # | Question | Choix proposé |
|---|---|---|
| Q-BP1 | Qui prépare les bons aujourd'hui (vous, un comptable, un secrétaire) ? Et qui exécute le virement dans la banque en ligne ? | noms des rôles |
| Q-BP2 | Seuil vert et seuil rouge ? | ★ 2 000 TND et 20 000 TND |
| Q-BP3 | Accepteriez-vous qu'un petit bon répété (gasoil, STEG, loyer) soit validé par les règles, si vous le voyez dans un résumé et pouvez le retirer avant paiement ? | ★ oui, après 3 mois · non |
| Q-BP4 | Faut-il deux personnes pour les gros bons, ou restez-vous seul valideur (société familiale) ? | ★ deux au-delà de 20 000 TND, vous pouvez valider seul avec un motif (journalisé) |
| Q-BP5 | Combien de lignes compte un relevé mensuel par compte, environ ? Combien de comptes ? | nombre |
| Q-BP6 | Votre banque donne-t-elle le relevé en Excel, CSV, MT940 ou seulement en PDF ? | format par banque |
| Q-BP7 | Mettez-vous un numéro ou une référence dans le libellé de vos virements aujourd'hui ? | oui / non |
| Q-BP8 | Avez-vous déjà un DigiGo ou une clé ID-Trust (pour TUNEPS) ? | oui / non (= Q-S3 de `16`) |
| Q-BP9 | Le jour de la proposition de paiement (vous payez les fournisseurs un jour fixe ?) | ★ lundi · autre |

## Sources

- Processus du gérant : message du 17/12/2026 (fil « bon de paiement, factures et circuit de validation »).
- SAP BCM, approbation des paiements par lots, règles de montant, groupes de signataires :
  [SAP Community — Payment approvals using BCM in S/4HANA](https://blogs.sap.com/t5/enterprise-resource-planning-blogs-by-sap/payment-approvals-configuration-using-bcm-in-sap-s-4hana/ba-p/13473266) ;
  proposition de paiement F110 avec approbation : [SAP Community](https://community.sap.com/t5/enterprise-resource-planning-blog-posts-by-members/workflow-based-approval-of-payment-proposal/ba-p/13367632)
- Rapprochement à trois et tolérances : [Microsoft Learn — Accounts payable invoice matching](https://learn.microsoft.com/en-us/dynamics365/finance/accounts-payable/accounts-payable-invoice-matching) ;
  [Microsoft Learn — Three-way matching policies](https://learn.microsoft.com/en-us/training/modules/accounting-distributions-invoice-validation-dyn365-finance/5-three-match-policies) ;
  [Oracle — Using approval / matching](https://docs.oracle.com/cd/A60725_05/html/comnls/us/ap/pomatc04.htm) ;
  [Ramp — SAP 3-way match](https://ramp.com/blog/sap-3-way-match)
- Odoo, modèles de rapprochement : [Odoo 19 documentation](https://www.odoo.com/documentation/19.0/applications/finance/accounting/bank/reconciliation_models.html)
- Procore, conditions de paiement, retenues, renonciations : [Procore Pay — Invoice Administrator Guide](https://support.procore.com/products/online/procore-pay/tutorials/get-started-with-procore-pay/payor/invoice-administrator-guide)
- Oracle Textura : [Oracle Textura Payment Management](https://www.oracle.com/applications/primavera/products/textura-payment-management/) ;
  [Lien Waiver Management](https://docs.oracle.com/cd/E97085_01/English/workflow_guides/sub_lien_waiver_guide_na/index.html)
- Chiffres AP 2025 : [Apex Analytix — Ardent Partners key AP metrics 2025](https://www.apexanalytix.com/resources/blog/ardent-partners-key-ap-metrics-2025/)
- Relevés des banques tunisiennes, rapprochement automatique (source commerciale) :
  [Kolonell, 2026](https://kolonell.com/fr/blog/automatisation-rapprochement-bancaire-direction-financiere-tunis-prix-2026)
- DigiGo : [idaraty.tn — Obtention de la signature électronique Digigo](https://idaraty.tn/fr/procedures/obtention-de-la-signature-electronique-digigo) ;
  prix DigiGo et ID-Trust 2026 : [efacturetn.com](https://efacturetn.com/fr/blog/facturation-electronique-tunisie-2026-guide-conformite-el-fatoora) (source commerciale)
- Cachet Enterprise-ID, prix : [idaraty.tn — Cachet électronique Enterprise-ID](https://idaraty.tn/fr/procedures/cachet-electronique-enterprise-id-tuntrust)
- Loi 2000-83 et valeur de l'écrit électronique : voir sources de `43` et `16` ([loi 2000-83, CMF](https://www.cmf.tn/sites/default/files/pdfs/reglementation/textes-reference/loi_2000-83_090800_fr.pdf) ;
  [DLA Piper Africa](https://dlapiperafrica.com/en/tunisia/insights/2020/electronic-signature-covid19.html))
