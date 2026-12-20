# 45 — Les factures, reçues et émises : automatiser, El Fatoora, TEJ, et un module à part

> **État au 18/12/2026** : non codé, version 2. Ne pas commencer sans une tâche dans `TASKS.md`.

Version 0.1 du 17/12/2026. Recherche et plan seulement : **rien n'est codé**. Publié le 18/12/2026.
Doc frère de `44` (chaîne commande → relevé, validation hybride). S'appuie sur `09` (facture
électronique), `15` §7 (justification, doublons), `16` §6.2 (cachet S3), `35` ART-02 (clé
d'imputation), `33` K2 (réception par ligne) et, dans le dépôt, `core/FLOWS.md` F-05 et `39` §9.2.

Statut des informations : les sources sont en fin de document. Beaucoup de pages sur El Fatoora
sont **commerciales** (vendeurs de logiciels) et se contredisent sur les dates et les articles :
tout ce qui n'a pas été lu dans un texte officiel est marqué **(à vérifier)** et devient une
question pour le comptable (A7). Les valeurs de départ d'expert sont marquées **(H)**.

## 0. En bref

1. **Deux flux très différents.** Les factures **reçues** (fournisseurs, sous-traitants, STEG,
   loyers…) sont nombreuses et désordonnées : il faut les **capter** sans saisie et les **rapprocher**
   (BC, BL, contrat). Les factures **émises** sont peu nombreuses pour une entreprise de travaux
   publics (surtout des décomptes au client public, plus des refacturations au partenaire de
   groupement, à un sous-traitant, des locations d'engins) : il faut les **produire** depuis ce qui
   existe déjà et les rendre **conformes** (El Fatoora).
2. **La loi pousse vers l'automatique.** La facture électronique (format XML **TEIF**, signée,
   déposée sur **El Fatoora / TTN**, référence unique et QR code) est obligatoire pour les grandes
   entreprises et pour les fournisseurs de l'État depuis 2016, et pour **tous les prestataires de
   services assujettis à la TVA** depuis le 01/01/2026 (LF 2026). Les certificats de **retenue à la
   source** passent obligatoirement par la plateforme **TEJ** pour tous depuis le 01/01/2026.
   Une facture reçue en XML El Fatoora se lit **sans saisie** ; un certificat RS se produit **sans
   saisie** à partir du bon de paiement.
3. **Oui, un module à part** (proposé **M25 « Factures et passerelle fiscale »**) : une **boîte de
   réception** des pièces, les **factures émises**, et une **passerelle Tunisie** (El Fatoora, TEJ)
   isolée dans le « pack pays » (`16` §12), pour pouvoir brancher un autre pays plus tard. Le
   **rapprochement** de la facture fournisseur reste dans le module achats (`purchase`, FLOWS F-05)
   parce qu'il a besoin du BC et du BL.
4. **Ordre** : rien de cela n'entre en V1 (D137 reste vrai). V2 : boîte de réception + lecture XML
   El Fatoora + export TEJ. V3 : factures émises via TTN (dépôt direct ou par un opérateur agréé).

## 1. Ce qui se passe aujourd'hui (message du gérant, 17/12/2026)

« Des factures arrivent à la société, et parfois on fait des factures. » Ce que les docs déjà écrits
montrent (`15`, `32`, `33`, `39`) :

| Fait | Conséquence |
|---|---|
| Les factures arrivent par papier, photo WhatsApp, e-mail PDF, et parfois très tard | Dépenses « sans pièce » (N4), `MISSING_RECEIPT` |
| La même facture est parfois saisie deux fois, avec un numéro écrit différemment | `DUPLICATE_INVOICE` (« INV-100 » = « inv100 ») |
| Factures payées par le partenaire du groupement pour la société (`32` R27) | Doivent arriver dans le relevé de partage, pas dans les achats directs |
| Commandes « rectif » / « MAJ », réceptions partielles, substitutions (`33` R50) | La facture ne correspond pas au premier BC : il faut la **dernière version** du BC et la réception par ligne |
| Factures émises : décomptes au client public, refacturations | Produites à la main dans Word / Excel, montants recopiés |

## 2. Le cadre tunisien (recherche)

### 2.1 Facture électronique (El Fatoora)

| Point | Ce qu'on sait | Statut |
|---|---|---|
| Base | LF 2016 : la facture électronique a la valeur de la facture papier ; **TTN** (Tunisie TradeNet) est l'opérateur ; décret 2016-1066 du 15/08/2016 : format **TEIF**, signature électronique, archivage 10 ans | Sources secondaires concordantes |
| Qui depuis 2016 | Grandes entreprises (DGE), **entreprises qui facturent l'État, les établissements publics et les collectivités locales** ; 2019 : médicaments et carburants (B2B, hors détail) | Concordant (Business News, VATabout) |
| LF 2026 (art. 53 selon la presse) | Extension à **tous les prestataires de services assujettis à la TVA** au 01/01/2026 ; forfaitaires et auto-entrepreneurs pas encore | Article à vérifier dans le JORT |
| Marchandises B2B hors secteurs réglementés | Pas encore obligatoire selon les sources | (à vérifier) |
| **Travaux de BTP** | **Aucune source ne tranche** : la société facture surtout l'État (déjà dans le champ de 2016 ?) et ses travaux sont-ils des « services » au sens de la LF 2026 ? | **Question Q-FA1 au comptable** |
| Format | XML **TEIF** (version 1.8.x citée), signature **XAdES**, avec un certificat TunTrust (clé, DigiGo ou cachet **Seal / Enterprise-ID**) | Concordant |
| Circuit | 1 créer le TEIF → 2 signer → 3 déposer sur El Fatoora (web, EDI/SMTP, SOAP ou SFTP) → 4 TTN vérifie signature, signataire et données, garde la facture, donne une **référence unique**, appose son cachet et signe → 5 le PDF porte la référence TTN et un **QR code** → 6 envoi au client | NGSign, efacturetn (commerciaux) |
| Coûts | Adhésion gratuite ; 10 TND / mois par compte ; à partir de 0,190 TND par facture (par bloc de 50 Ko) ; signature par un opérateur agréé ≈ 0,444 TND par facture | Commercial (efacturetn), à confirmer |
| Sanctions | Facture papier au lieu d'électronique : 100–500 TND par facture (plafond annuel cité : 50 000 TND) ; mentions non conformes : montants plus élevés ; risque de **refus de la déduction** de la charge et de la TVA pour l'acheteur | Presse et commerciaux, à vérifier |
| Réception par l'acheteur | Aucune source ne décrit une remise par TTN à l'acheteur ; en pratique le vendeur envoie le **PDF avec QR et référence TTN**, et souvent le **XML** | (à vérifier) → Q-FA3 |

Ce qui compte pour HYDRA, même si les dates bougent :

- Pour les factures **reçues** d'un prestataire de services ou d'une grande entreprise, une version
  XML signée existe **toujours** : HYDRA doit savoir la lire, et vérifier la référence TTN.
- Pour l'acheteur, une facture qui devait être électronique et ne l'est pas peut faire perdre la
  **déduction de la TVA** : HYDRA doit le signaler à la réception (WARN `EINVOICE_EXPECTED`).
- Pour les factures **émises**, HYDRA doit pouvoir produire le TEIF, même si le dépôt sur TTN se fait
  d'abord à la main sur le portail.

### 2.2 Retenue à la source : la plateforme TEJ

| Point | Ce qu'on sait |
|---|---|
| Quoi | TEJ est la plateforme du ministère des Finances pour **produire les certificats de retenue à la source** (et les archiver) |
| Qui | 01/06/2024 grandes et moyennes entreprises et professionnels du chiffre ; 01/01/2025 entreprises au régime réel ; **01/01/2026 : tous les contribuables** |
| Comment | Saisie dans la plateforme **ou dépôt d'un fichier XML** selon un cahier des charges du ministère |
| Délai | Certificat remis au plus tard à la fin du mois qui suit le paiement (sauf exceptions) |
| Sanction | Certificat fait hors TEJ : amende de 30 % de la retenue, minimum 50 TND par certificat |
| Bénéficiaire | Voit ses certificats dans son espace TEJ |

Lien direct avec le bon de paiement (`44`) : chaque bon avec retenue contient déjà le tiers, son
matricule fiscal, le brut, le taux et la retenue. Le fichier XML TEJ du mois peut sortir **sans
aucune saisie**. Cela ne contredit pas `39` §9.2 (« pas de RS en V1 ») : c'est un **export** en V2,
le calcul de la retenue restant un paramètre daté validé par le comptable.

## 3. Ce que font les autres

| Logiciel | Factures reçues | Factures émises |
|---|---|---|
| **SAP** | Capture (OCR / e-facture entrante), rapprochement à trois avec tolérances, blocage de paiement sur écart | Facturation depuis la commande client ; connecteurs e-facture par pays (« Document and Reporting Compliance ») |
| **Oracle / Dynamics 365** | Import automatique, politiques de rapprochement, files d'exceptions | E-facture par pays via des extensions |
| **Odoo** | Numérisation des factures (OCR), import e-facture, contrôle sur quantités reçues | Localisation par pays, e-facture par module |
| **Sage (Maghreb)** | Bon de commande → réception → facture ; offre Tunisie pour la facture électronique | Facture conforme TTN annoncée par Sage Maroc / Tunisie |
| **Procore** | Factures de sous-traitants **ligne par ligne** contre le contrat (schedule of values), conditions de paiement, retenues | « Owner invoices » produites depuis l'avancement |
| **Opérateurs tunisiens agréés (NGSign, etc.)** | — | Reçoivent des données JSON / XML, produisent le TEIF, signent (clé, DigiGo ou Seal), déposent sur TTN, récupèrent la référence, mettent le QR sur le PDF, l'envoient |

Leçon : les grands ERP gardent **une seule** chaîne d'achat et branchent **par pays** un connecteur
de facture électronique. C'est exactement le « pack pays » de `16` §12.

## 4. Le module proposé : M25 « Factures et passerelle fiscale »

### 4.1 Pourquoi un module à part

| Raison | Explication |
|---|---|
| Le pays change, pas la chaîne | El Fatoora et TEJ sont tunisiens ; le Maroc, la Côte d'Ivoire, l'Algérie ont d'autres plateformes. Les isoler permet d'ajouter un pays sans toucher aux achats |
| La boîte de réception sert à tout | Une même photo ou un même e-mail peut être une facture, un BL, une attestation CNSS, un relevé ST : un seul endroit pour **recevoir puis classer** (registre des documents de `34`) |
| Les factures émises viennent de partout | Décompte (marché), relevé de partage (groupement), refacturation ST, location d'engin : le module émet, les autres fournissent les lignes |
| Le risque légal est concentré | Numérotation sans trou, mentions obligatoires, archivage 10 ans, signature : un seul module à tester sévèrement |

Ce que M25 **ne fait pas** : il ne rapproche pas la facture avec le BC et le BL (c'est `purchase`,
FLOWS F-05) ; il ne calcule pas le décompte (c'est `market`, F-09) ; il ne fait pas la comptabilité
(export au comptable, `39` A1).

### 4.2 Les trois parties

```mermaid
flowchart TB
  subgraph M25[M25 Factures et passerelle fiscale]
    IN[25-A Boîte de réception<br/>e-mail, photo, PDF, XML TEIF]
    OUT[25-B Factures émises<br/>numérotation, PDF, TEIF]
    GW[25-C Passerelle Tunisie<br/>El Fatoora, TEJ, vérif. QR]
  end
  IN -->|facture classée| PUR[purchase : rapprochement F-05]
  IN -->|décompte ST| SUB[subcontract : F-06]
  IN -->|attestation| TIERS[tiers : dates d'expiration]
  MKT[market : décompte F-09] --> OUT
  GRP[groupement : relevé de partage] --> OUT
  OUT --> GW
  PAY[money : bons avec RS doc 44] --> GW
  GW -->|référence TTN, statut| OUT
```

### 4.3 25-A Boîte de réception (factures reçues)

| # | Fonction | Automatique | Humain |
|---|---|---|---|
| A1 | Une adresse e-mail par société (ex. `factures@…`) + dépôt par photo (téléphone) + glisser-déposer | Chaque pièce reçue entre dans le registre (`34`) avec son empreinte ; doublon de fichier refusé | — |
| A2 | **XML TEIF** joint ou déposé | Lecture complète **sans saisie** : fournisseur (matricule fiscal), numéro, date, lignes, HT, TVA, TTC, référence TTN ; vérification de la signature et de la référence (QR) **(technique à vérifier, Q-FA3)** | — |
| A3 | PDF ou photo sans XML | ~~Lecture assistée (OCR) en V3~~ **Mis de côté par D160 (20/12/2026) : pas d'OCR ni d'IA.** L'image est jointe ; HYDRA pré-remplit depuis la commande, le BL et les habitudes du fournisseur (D156 b), la personne tape numéro, date et total du papier | La personne confirme en 1 écran, côte à côte avec l'image |
| A4 | Rattacher | Proposition : fournisseur → ses BC ouverts → BL reçus non facturés ; ou contrat récurrent ; ou décompte ST | Choix si plusieurs candidats |
| A5 | Contrôles à l'entrée | `DUPLICATE_INVOICE` (BLOCK), tiers inconnu ou matricule absent (BLOCK au-delà d'un seuil, `15` §7.2), `EINVOICE_EXPECTED` (WARN : ce fournisseur aurait dû envoyer une e-facture), TVA incohérente (WARN) | Forçage avec motif |
| A6 | Passage au rapprochement (la facture hérite la clé d'imputation du BC ou du contrat, sinon une règle la propose : doc `46` §2.3) | La facture devient un **objet d'achat** (F-05) : rapprochement à trois, couloir (doc `44` §5.3) | File d'exceptions |
| A7 | Relance | Pièce attendue (BL reçu sans facture depuis N jours, H : 30) → message au fournisseur et tâche à l'acheteur | — |

Taux visé : en V2, toute facture XML passe sans saisie ; une facture papier demande 1 écran de
confirmation (≤ 30 secondes, H).

### 4.4 25-B Factures émises

| # | Source | Ce que HYDRA produit | Automatique / humain |
|---|---|---|---|
| B1 | Décompte client validé (`market`, F-09) | Facture ou « décompte valant facture » au client public, avec retenues (RG, avance, RS, RS TVA 25 %), net attendu | Brouillon automatique ; **validation humaine toujours** (c'est le chiffre d'affaires) |
| B2 | Relevé de partage du groupement (`16` §5, `32` R27) | Facture de la part de la société au partenaire titulaire, ou refacturation des dépenses payées pour lui | Brouillon automatique à la validation du relevé |
| B3 | Fournitures données à un ST, pénalités | Facture de refacturation, ou mieux : **retenue** sur le décompte ST (moins de papier) | Choix par contrat ST |
| B4 | Location d'engin, prestation à un tiers | Facture depuis un contrat de location (jours × prix) | Brouillon depuis les jours pointés |
| B5 | Avoir | Toujours lié à une facture émise, jamais une facture négative libre | Humain |

Règles :

- Numérotation **sans trou** par société et par année, attribuée à la validation (`04`).
- Une facture validée ne se modifie jamais : erreur = **avoir** + nouvelle facture.
- Mentions obligatoires vérifiées avant validation (matricule fiscal des deux parties, TVA par taux,
  montant en lettres, droit de timbre) **(liste exacte à confirmer avec le comptable, Q-FA4)**.
- Chaque facture émise a ses trois formes : **données** (HYDRA), **TEIF signé** (XML), **PDF** avec
  référence TTN et QR quand elle a été déposée.

### 4.5 25-C Passerelle Tunisie (pack pays)

| Niveau | Comment | Quand |
|---|---|---|
| **P0 — export** | HYDRA produit le XML TEIF et le fichier XML TEJ ; le gérant (ou le comptable) les dépose à la main sur les portails El Fatoora et TEJ, puis colle la référence TTN dans HYDRA | V2 (TEJ) / V3 (TEIF) |
| **P1 — par un opérateur agréé** | HYDRA envoie les données à un opérateur (ex. NGSign) qui produit, signe (DigiGo ou Seal), dépose, récupère la référence et le QR, et renvoie le PDF ; coût par facture | V3, si le volume reste faible |
| **P2 — dépôt direct TTN** | Compte EDI chez TTN, signature par le **cachet Enterprise-ID** de la société (1 150 TND HT / an), dépôt et suivi automatiques | Seulement si le volume le justifie (Q-FA2) |

La passerelle est une **interface** (`einvoice.CountryGateway`) avec une implémentation tunisienne ;
le reste de HYDRA ne connaît pas TTN (patron « point d'extension » de `14`).

## 5. Rapprochement et validation des factures reçues (résumé, détail dans `44` §5)

| Type de facture reçue | Rapprochée avec | Vert possible si… |
|---|---|---|
| Fournitures | BC (dernière version) + BL par ligne | Prix et quantités dans la tolérance |
| Service / location | BC ou contrat + attestation de service fait | Jours ou voyages confirmés = facturés |
| Récurrente (loyer, STEG, eau, télécom, leasing) | Contrat récurrent | Montant dans la fourchette du contrat |
| Sous-traitant | Attachement approuvé + contrat ST | Cumul facturé ≤ cumul attaché |
| Payée par le partenaire du groupement | Relevé de partage | Jamais vert : validée avec le relevé |
| Sans BC ni contrat | Rien | Jamais vert (orange minimum) |

## 6. Ce que cela change dans les docs existants

| Doc | Changement proposé (au moment où le gérant autorise de pousser) |
|---|---|
| `03` carte des modules | Ajouter **M25 Factures et passerelle fiscale** ; M14 « Documents commerciaux » garde BC / BL / bons |
| `09` facture électronique | Mettre à jour : services au 01/01/2026, TEJ obligatoire pour tous au 01/01/2026, sanctions TEJ (30 %, min. 50 TND), coûts 2026, question des travaux |
| `16` §6.2 S3 | Prix du cachet Enterprise-ID (1 150 TND HT / an) ; choix P0 / P1 / P2 |
| `core/FLOWS.md` F-05 (dépôt) | Entrée par la boîte de réception ; contrôle `EINVOICE_EXPECTED` |
| `39` §9.2 (dépôt) | Préciser : pas de calcul RS en V1, mais export TEJ en V2 depuis les bons |

## 7. Décisions proposées

| Id | Décision proposée |
|---|---|
| **D-FA1** | Créer le module **M25 Factures et passerelle fiscale** (boîte de réception, factures émises, passerelle pays) ; le rapprochement reste dans `purchase` |
| **D-FA2** | Une facture XML TEIF reçue est lue **sans saisie** ; une facture papier passe par un écran de confirmation, jamais validée par la lecture automatique seule |
| **D-FA3** | Une facture émise est toujours validée par une personne ; elle naît en brouillon depuis le décompte, le relevé de partage ou le contrat |
| **D-FA4** | Passerelle par niveaux : P0 export (V2 TEJ, V3 TEIF), P1 opérateur agréé, P2 dépôt direct seulement si le volume le justifie |
| **D-FA5** | El Fatoora et TEJ sont derrière une interface du pack pays ; aucun autre module ne connaît TTN |
| **D-FA6** | Toutes les dates, taux, seuils et sanctions sont des **paramètres datés** confirmés par le comptable (D18) |

## 8. Questions

| # | Pour | Question | Choix proposé |
|---|---|---|---|
| Q-FA1 | Comptable | Vos décomptes et factures à l'État (office de l'eau, ministère, administrations régionales…) doivent-ils passer par El Fatoora aujourd'hui ? Les travaux sont-ils des « services » au sens de la LF 2026 ? | oui / non, depuis quand |
| Q-FA2 | Gérant | Combien de factures émettez-vous par mois ? Combien en recevez-vous ? | nombres |
| Q-FA3 | Gérant | Vos fournisseurs vous envoient-ils déjà des factures avec QR code et référence TTN, et le fichier XML ? | oui / non, lesquels |
| Q-FA4 | Comptable | Liste des mentions obligatoires de vos factures et de vos décomptes (droit de timbre, TVA suspendue `09`) | liste |
| Q-FA5 | Comptable | Qui produit aujourd'hui les certificats de retenue à la source sur TEJ, et à partir de quoi ? | rôle, fichier |
| Q-FA6 | Gérant | Les factures arrivent comment, surtout ? (papier, WhatsApp, e-mail) | ordre |
| Q-FA7 | Gérant | Une adresse e-mail dédiée aux factures (par société) vous convient-elle ? | ★ oui |

## Sources

- Cadre El Fatoora (LF 2016, décret 2016-1066, LF 2026, TEIF, coûts, sanctions — sources commerciales) :
  [efacturetn.com, guide 2026](https://efacturetn.com/fr/blog/facturation-electronique-tunisie-2026-guide-conformite-el-fatoora) ;
  [VATabout, Tunisia mandate](https://vatabout.com/tunisia-mandate) ;
  [Business News, 06/01/2026](https://businessnews.com.tn/2026/01/06/facture-electronique-en-tunisie-cadre-legal-entreprises-concernees-sanctions-et-enjeux-de-transparence/1381540/) ;
  [Business News, 30/12/2025](https://businessnews.com.tn/2025/12/30/facture-electronique-ce-qui-va-reellement-changer-a-partir-du-1er-janvier-2026/1380856/)
- Circuit TEIF → signature → TTN → référence et QR : [NGSign, workflows et intégration](https://www.ng-sign.com/facture-electronique-en-tunisie-workflows-et-integration-avec-ngsign/)
- TEJ : [La Presse, 26/11/2025](https://www.lapresse.tn/2025/11/26/la-plateforme-fiscale-tej-obligatoire-pour-toutes-les-entreprises-des-2026/) ;
  [idaraty.tn — certificats de retenue à la source via TEJ](https://idaraty.tn/fr/procedures/elaboration-certificats-retenue-a-la-source-plateforme-tej) ;
  [Webmanagercenter, mode d'emploi 2026](https://www.webmanagercenter.com/2026/01/25/560572/plateforme-tej-tunisie-mode-demploi-guide-pratique-2026/)
- Cachet Enterprise-ID : [idaraty.tn](https://idaraty.tn/fr/procedures/cachet-electronique-enterprise-id-tuntrust)
- Sage et la facture électronique en Tunisie : [Sage Maroc / Tunisie](https://www.sage.com/fr-ma/blog/la-tunisie-renforce-son-systeme-de-facturation-electronique/)
- ERP et rapprochement : voir sources de `44`.
