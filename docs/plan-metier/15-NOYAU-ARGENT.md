# 15 — Le noyau argent : caisse, banque, cautions, sous-traitants, stock

> **État au 18/12/2026** : contexte. L'argent V1 est codé (voir `docs/modules/cash/README.md`) ; les décisions de `39` §9.3 gagnent sur ce document.

Version 0.1 — 12/12/2026. Auteur : Claude (fil « Prevent cash and caisse problems »).
Statut : **brouillon à relire par le gérant**. Rien n'est codé, rien n'est poussé sur git.
Complète `10-PLAN-PAR-MODULE.md` (M15, M16, M17), `04-REGLES-TRANSVERSES.md` (BR-X),
`09-TUNISIE-REGLES.md` et `14-INTEGRATION-MODULES.md` (événements). En cas de conflit, ce
document propose, et `07` décide.

---

## 0. En bref

1. **Sources.** On a lu l'application FIN-A (versions 4 à 42) et ses données réelles, sans rien modifier :
   le classeur « Caisse des projets » (44 feuilles), plusieurs milliers de lignes de relevés bancaires et les rapports d'enquête.
   On a ainsi relevé **31 problèmes réels** (P01–P31, §1). Presque tous viennent de la **structure** du classeur :
   des soldes saisis à la main, un même dinar écrit dans deux feuilles, des transferts écrits d'un seul côté,
   des noms en texte libre, des mois jamais clôturés. La malhonnêteté ou la négligence n'expliquent qu'une petite part.
2. **Le modèle.** HYDRA tient l'argent **comme une banque**. Chaque poche (compte bancaire, caisse,
   transit, caution bloquée) et chaque tiers (sous-traitant, fournisseur, client, associé, porteur de
   caisse, ouvrier) est un **compte** avec un relevé. Chaque opération est un **virement entre comptes**,
   équilibré et jamais modifié. On corrige par contre-passation.
3. **Ce qui compte dans la valeur du projet.** Seules les écritures sur un compte de **coût** (imputé
   projet × article) entrent dans le coût. Un transfert, une caution, un prêt, un apport d'associé ou
   une avance à un porteur ne touche jamais un compte de coût. **Il est donc impossible** qu'ils gonflent le
   coût ou le chiffre d'affaires, et leur mouvement reste visible dans le relevé.
4. **Les contrôles.** Chaque problème a sa parade (§10). Elle prend l'une de quatre formes :
   - **IMPOSSIBLE** : la structure empêche l'erreur ;
   - **BLOCK** : l'opération est refusée ; seule une personne autorisée peut forcer, avec un motif ;
   - **WARN** : un avertissement, avec un motif journalisé ;
   - **RAPPROCHEMENT** : l'erreur sort au rapprochement bancaire ou au comptage de caisse.
5. **Le minimum réel pour R2** (§13) : comptes et grand livre, transit, caisse à fonds fixe avec
   comptage, import des relevés et rapprochement, cautions, comptes tiers (sous-traitant, porteur, associé)
   et clôture du mois. On y ajoute un lien minimal vers le stock et les décomptes ST, pour que le coût
   d'un projet soit juste dès le départ.

---

## 1. Ce que FIN-A montre : les problèmes réels

Données : classeur « Caisse des projets » (versions de novembre et décembre 2026), relevés Banque 1 SOC-A,
Banque 1 SOC-B et banque P1 (janvier 2025 → 11/12/2026), constats écrits par l'application (LISEZ-MOI v5–v41,
exports « À régler » et « Contrôle banques » du 11/12/2026).
**Les noms des personnes et des sous-traitants sont volontairement anonymisés ici.**

### 1.1 Structure du classeur

| # | Problème | Preuve dans les données |
|---|---|---|
| P01 | **Un classeur, 44 feuilles, une logique par feuille.** Caisse Central, caisse espèces, 4 caisses chantier, environ 25 fiches ST et MO, 4 feuilles partenaires, des traites, une « Caisse à échéance », des tableaux de bord. Les colonnes ne sont pas les mêmes d'une feuille à l'autre. | Les feuilles chantier n'ont ni « Destination » ni « Bon / Facture » : 100 % de leurs lignes sont sans projet ni pièce. |
| P02 | **Soldes saisis ou recopiés.** La colonne Solde « casse » : solde écrit ≠ solde précédent + crédit − débit. | Contrôle « rupture de la colonne Solde » de FIN-A v22. |
| P03 | **Valeurs en texte libre.** Le mode de paiement a 20 orthographes : « Espèce / Espéce / Espéces / espéce », « Virement / virement », « CHQ / cheque / chéque »… | 1 794 lignes sans mode ; 2 592 lignes sans compte (sur les 6 feuilles de caisse). |
| P04 | **Même tiers écrit de plusieurs façons.** Un sous-traitant a plusieurs fiches, des alias, et un même nom de société dans la banque. | 36 alias de personnes déjà nécessaires dans SOC-A ; feuilles « ST X 1 », « S.T X projet 1 », « S.T X projet 2 ». |
| P05 | **Dates fausses.** Lignes sans date, année 2029, jour et mois inversés, 19 dates futures dans une caisse chantier. | Contrôles H9, « Pistes de dates » (v19). |
| P06 | **Feuille gonflée.** caisse espèces a une plage utilisée de **1 045 913 lignes** pour environ 2 200 lignes réelles. | Lecture du fichier. Lenteur et risque de corruption. |
| P07 | **Historique réécrit.** Entre deux versions de l'Excel, des lignes de fiches ST disparaissent, ou sont ajoutées dans des mois passés, et des montants changent dans des mois « clos ». | Export « Passation » : des lignes disparues (quelques dizaines de milliers de TND) ; une grosse ligne ajoutée sans date. |

### 1.2 Banque ↔ livre

| # | Problème | Preuve |
|---|---|---|
| P08 | **Mouvements bancaires jamais écrits** (retraits par carte, virements à des porteurs). | Environ 280 mouvements (plus de 1 M TND) absents de l'Excel ; plus de 100 000 TND sortis vers les espèces et écrits nulle part. |
| P09 | **Lignes « banque » qu'aucun relevé ne montre.** | Environ 540 lignes (plus de 1 M TND) ; par exemple, un « Encaissement projet » de plusieurs dizaines de milliers de TND n'existe pas dans la banque. |
| P10 | **Un virement écrit en plusieurs lignes**, le total étant noté en remarque (« Virement Tot … »). Ou plusieurs projets payés par un seul virement. | 138 groupes « notés en remarque », dont 37 incomplets ; 18 virements multi-projets (près de 1 M TND). |
| P11 | **Retraits DAB mal écrits.** Frais du distributeur cachés dans le montant ; 9 retraits d'un jour écrits en une ligne ; date du relevé décalée de 1 à 3 jours. | FIN-A v11. |
| P12 | **Chèques mal écrits.** Notre propre chèque écrit comme une entrée ; un chèque d'un chéquier écrit sur un autre compte ; un chèque compté deux fois (à l'émission puis à l'encaissement). | FIN-A v12 (séries de chéquiers par compte). |
| P13 | **Virements entre nos comptes pris pour des dépenses ou des espèces.** | Un virement de plusieurs dizaines de milliers de TND entre deux de nos comptes. |
| P14 | **Montant brut écrit, montant net payé** (retenue à la source), ou écart de quelques dinars. | Méthode 8 de SOC-A (écart ≤ 3 %). |

### 1.3 Espèces et caisses

| # | Problème | Preuve |
|---|---|---|
| P15 | **Le « trou » des espèces.** Ce qui devrait rester n'est pas en caisse. | De l'ordre de 150 000 TND, à peu près moitié « livres », moitié « banque vers espèces non écrite », plus un petit reste divers. |
| P16 | **Entrées d'espèces sans aucune preuve** (« encaissement projet », « remboursement de prêt », « bénéfice partenaire »). Elles gonflent le livre. | Plusieurs centaines de milliers de TND, dont des remboursements de prêt en espèces sans trace. |
| P17 | **Transferts entre caisses écrits d'un seul côté**, en morceaux, ou vers la mauvaise caisse. | 59 côtés seuls ; des envois inversés entre deux chantiers. |
| P18 | **Caisse négative** (dépensé avant d'avoir reçu). | La caisse espèces plusieurs fois, et une caisse chantier une vingtaine de fois (jusqu'à quelques milliers de TND négatifs). Une partie est **normale** : le chef avance de sa poche. |
| P19 | **La colonne « Compte » sur une dépense en espèces fait croire que l'argent vient de cette banque.** | La caisse espèces a « dépensé » environ dix fois plus « depuis » un compte bancaire que ce qui en est réellement entré. En réalité, cette colonne dit **qui porte la charge**, pas d'où vient l'argent. |
| P20 | **Pas de comptage, pas de PV, pas de fonds fixe**, et pas de clôture. Rien ne prouve le solde réel. | Tables `cash_count` et `period_lock` vides dans SOC-A. |

### 1.4 Justification et tiers

| # | Problème | Preuve |
|---|---|---|
| P21 | **Dépenses sans pièce.** | 45,1 % ont une référence de facture ; 24,7 % seulement un bon interne ; **30,2 % rien** (plusieurs millions de TND). |
| P22 | **Sous-traitant payé plus que ses travaux.** | 3 ST payés de plusieurs dizaines de milliers de TND au-delà de « travaux + TVA », hors retenue de garantie. |
| P23 | **Paiements faits au nom d'un ST mais absents de sa fiche**, et lignes de fiches qu'aucun payeur ne montre. | Plusieurs centaines de milliers de TND payés en leur nom mais absents des fiches ; une part importante retrouvée nulle part. |
| P24 | **Paiement pour le compte d'un ST** (ses ouvriers, une location d'engin) écrit au nom de quelqu'un d'autre. | Ventilation ✂ de FIN-A v31. |
| P25 | **Prêts et opérations blanches (OB)** écrits comme dépense ou recette. | Prêts écrits comme dépense et retours écrits comme recette (près de 200 000 TND au total). Un même bénéficiaire : de nombreux paiements de la banque et aucun retour en banque. |
| P26 | **Argent de l'associé du groupement** (SOC-B) mélangé aux recettes, ou payé directement chez lui sans confirmation. | Plusieurs millions de TND payés directement par l'associé, à faire confirmer ligne par ligne ; des virements d'apport non écrits. |
| P27 | **Même dépense écrite dans deux caisses** (partenaire et Caisse Central) ; doublons possibles. | Contrôle H3 : une cinquantaine de lignes. |

### 1.5 Cautions et trésorerie

| # | Problème | Preuve |
|---|---|---|
| P28 | **Les cautions sont écrites comme des dépenses (Débit), puis comme des recettes quand elles reviennent.** Le coût et le chiffre d'affaires sont gonflés tous les deux, et la destination est souvent « SOC-A » au lieu du marché. | 50 lignes « caution » dans les caisses. Exemple : deux cautions de quelque 12 000 TND chacune, sorties en dépense puis revenues en recette six semaines plus tard. |
| P29 | **Caution mélangée avec une vraie dépense** dans une même ligne. | « Location maison (1 mois + caution) » : le loyer est un coût, la caution est une créance. |
| P30 | **Caution qui ne fait que transiter** (reçue pour un partenaire puis reversée), ou dont la forme change (chèque certifié annulé, puis caution payée en espèces le même mois). | Une grosse caution provisoire entrée puis reversée deux jours plus tard ; un chèque certifié annulé, puis une « caution de retenue de garantie » du même montant payée par la caisse espèces. |
| P31 | **Pas de vue de trésorerie fiable.** La trésorerie mélange le disponible, le bloqué et le non prouvé ; les traites et les chèques émis non débités sont suivis à part (« TRAITES », « Caisse à échéance »). | La trésorerie affichée comptait environ un quart d'espèces qui n'existent que « dans les livres », et ne couvrait qu'environ six semaines de dépenses. |

**Leçon de SOC-A, à garder telle quelle :** « la banque est la vérité » ; « l'application ne devine
jamais » ; une correction est une opération inverse ; les décisions sont journalisées ; un blocage
progressif avec une sortie immédiate (la pièce) est mieux respecté qu'un blocage brutal ; un
« nouveau départ » à une date fixée évite de bloquer tout le monde à cause du passé.

---

## 2. Comment cela marche en Tunisie (recherche)

| Sujet | Règle ou pratique | Effet sur HYDRA | Source |
|---|---|---|---|
| Paiement en espèces ≥ 5 000 TND | Amende de 20 % du montant payé en espèces (minimum 2 000 TND), réintroduite par la LF 2023. **À confirmer avec l'expert-comptable** : avant la LF 2023, charges non déductibles et TVA non récupérable au-delà du seuil (20 000 TND en 2014, 5 000 TND depuis 2016) ; selon la recherche du 17/12/2026 (`39` §9), depuis la LF 2023 la charge et la TVA sont de nouveau déductibles **en échange** de l'amende. HYDRA n'écrit donc jamais « déductible ou non » en dur. Le vendeur doit déclarer l'identité du payeur, sinon amende de 8 %. La LF 2026 (art. 54) abroge seulement l'art. 45 de la LF 2019 (immobilier, fonds de commerce, véhicules). | Contrôle `CASH_OVER_LEGAL_LIMIT` (§10) ; détection du fractionnement. Le seuil est un **paramètre daté** (D18). | [Business News 04/02/2026](https://businessnews.com.tn/2026/02/04/transactions-en-especes-en-tunisie-ce-que-change-reellement-la-nouvelle-reglementation-fiscale/1386603/), [La Presse 13/04/2025](https://www.lapresse.tn/2025/04/13/tribune-paiement-en-argent-liquide-entre-sanctions-fiscales-et-limites-structurelles/) (tribune) |
| Chèques (loi 2024-41, en vigueur le 02/02/2025) | Chèques barrés dès la délivrance, au plus 30 000 TND par feuille, chéquier valable 6 mois, QR code, vérification et réservation de la provision sur la plateforme BCT. Plus de sanction pénale pour un chèque sans provision ≤ 5 000 TND. Depuis, plus d'espèces et plus de traites. | Instrument « chèque » avec série du chéquier, plafond et date de validité ; « chèque reçu » à vérifier ; les traites deviennent un instrument suivi. | [WMC 23/01/2025](https://www.webmanagercenter.com/2025/01/23/539093/plafond-des-cheques-verification-electronique-les-principales-mesures-de-la-nouvelle-loi-tunisienne/) |
| Retenue à la source sur les paiements | Achats de biens et services > 1 000 TND TTC : 1,5 % (1 % ou 0,5 % selon le taux d'IS du bénéficiaire) ; honoraires : 10 % (3 % pour une société ou une personne au réel) ; loyers : 10 %. Déclaration et paiement mensuels, le 28 (le 20 en télédéclaration). | Un paiement à un tiers = brut − RS = net. La RS devient une **dette envers l'État** (compte tiers « RS à reverser »), échéance le 28 ou le 20. Le taux appliqué par les clients publics reste à confirmer (Q15). | [PwC Tax Summaries](https://taxsummaries.pwc.com/Tunisia/Corporate/Withholding-taxes) |
| Délais de paiement publics | Vérification 8 j, mandatement 30 j, comptable 15 j (décret 2014-1039). Dans les faits, les retards poussent les entreprises à se retirer des appels d'offres, et la banque les classe en « client douteux ». | La prévision de trésorerie apprend le délai réel par client (M24). Les décomptes déposés ne sont pas du disponible. | `09-TUNISIE-REGLES.md` ; [Tunisie Numérique, rapport de contrôle des dépenses publiques](https://www.tunisienumerique.com/marches-publics-le-changement-des-regles-regissant-les-transactions-par-cheques-en-2025-a-accentue-la-reticence-des-entreprises-rapport/) |
| Cautions de marché | Provisoire 0,5–1,5 %, définitive ≤ 3 %, RG ≤ 10 %, RG + cautionnement ≤ 15 %, remplaçables par une caution personnelle et solidaire, restitution datée. | Trois formes à distinguer (§5). Chaque caution est liée à un AO ou à un marché. | `09-TUNISIE-REGLES.md` |
| Facture | Facture électronique El Fatoora (TTN) pour les services depuis le 01/01/2026. Une charge est déductible si elle est engagée dans l'intérêt de l'exploitation et justifiée (art. 12 du Code IRPP-IS). | Niveaux de preuve (§7) ; fournisseur avec matricule fiscal. | `09` ; [Tunisie Numérique](https://www.tunisienumerique.com/charges-deductibles-la-faille-qui-expose-lentreprise-tunisienne-au-redressement-fiscal/) |
| Caisse | Pratique des régies d'avances : un acte d'ouverture fixe un fonds, un plafond par opération et un délai de pièces ; le porteur est responsable ; PV de caisse avec billetage et n° de la dernière pièce. | Caisse à fonds fixe (§6). | Rapport SOC-A « Recherche — rôles, caisses, vue du gérant » |

**Non vérifié dans un texte officiel (JORT) :** les numéros d'articles exacts de la non-déductibilité
au-delà de 5 000 TND et l'état de l'amende de 20 % après la LF 2026 (sources : presse et tribune), la
durée légale de conservation des pièces de caisse, et les comptes du système comptable des entreprises
(SCE) à utiliser pour le transit, les écarts et les dépôts. **À faire confirmer par le comptable (Q24).**

---

## 3. Ce que font les autres

| Source | Idée reprise |
|---|---|
| Grands livres de banque et de fintech ([TigerBeetle, transferts en deux temps](https://docs.tigerbeetle.com/coding/two-phase-transfers/) ; [Modern Treasury, types de soldes](https://moderntreasury.com/journal/how-to-think-about-ledger-balances)) | Comptes + transferts équilibrés ; écritures jamais modifiées ; **transfert en attente** qu'on confirme (en totalité ou en partie), qu'on annule, ou qui expire ; trois soldes : **comptabilisé**, **en attente**, **disponible** (le plus prudent, celui qui sert à autoriser une sortie). |
| ERP de construction (Vista, Sage, Procore : voir `13`) | Coût par projet et par code de coût ; retenue suivie à part ; paiement ST plafonné au certifié ; prévision de trésorerie. |
| Pratique de trésorerie du BTP ([Corpay](https://www.corpay.com/resources/blog/construction-cash-flow)) | Prévision à **13 semaines** par projet, mise à jour chaque semaine, consolidée chaque mois ; viser une erreur de prévision ≤ 10 % (la plupart des entreprises font 20 à 30 %) ; suivre le délai client (DSO). |
| Régies d'avances, procédures de caisse des ONG | Fonds fixe, réapprovisionnement = pièces ± écart approuvé, comptage surprise, deux signatures. |
| FIN-A | Niveaux de preuve N1–N4, rappel → dernier rappel → blocage des ST sans pièce, rapprochement 1:N, ventilation d'un virement, chemin « où va cet argent ? ». |

---

## 4. Le modèle : un grand livre comme une banque

### 4.1 Les comptes

Tout ce qui peut avoir un solde est un **compte**. Chaque compte a un numéro HYDRA stable (par exemple
`CA-CH-PROJET 1`, `TI-ST-0042`) et un relevé que l'on peut imprimer et faire signer.

| Classe | Exemples | Le solde veut dire | Dans la trésorerie ? | Dans le coût du projet ? |
|---|---|---|---|---|
| **ARGENT** | compte bancaire, caisse bureau, caisse chantier | argent réel | oui (disponible) | non |
| **TRANSIT** | « en route vers caisse X », « retrait DAB à affecter » | argent sorti, pas encore arrivé | oui, mais signalé | non |
| **BLOQUÉ** | caution en espèces, montant bloqué, chèque certifié, dépôt de garantie d'une location | argent à nous, indisponible | **non** (affiché à part) | non |
| **TIERS** | client, fournisseur, sous-traitant, associé, porteur de caisse, ouvrier, État (RS, CNSS, TVA), prêt à une personne | ce qu'on doit ou ce qu'on nous doit | non | non |
| **COÛT** | projet × article (ou × catégorie) : matériaux, ST, MO, engins, carburant, frais financiers… | ce que le projet a consommé | non | **oui, et c'est le seul** |
| **PRODUIT** | projet × décompte | ce que le projet a gagné | non | oui (côté recettes) |
| **STOCK** | magasin × article | valeur en stock | non | **pas encore**, seulement à la sortie vers un chantier |
| **HORS BILAN** | garanties bancaires émises, traites reçues à l'escompte | engagement, pas d'argent | non (affiché comme risque) | non |

Un compte TIERS de type « porteur » est la clé des caisses chantier : quand un chef paie de sa poche,
**la caisse ne devient pas négative**. C'est le compte du chef qui devient créditeur : la société lui
doit l'argent (FIN-A v31 l'avait vu).

### 4.2 L'opération

- Une **opération** (n° `OP-AAAA-NNNNN`) = un fait métier, avec ses **écritures** (au moins 2), dont la
  somme est nulle au millime (`BR-X-12`, montants entiers en millimes).
- Le type d'opération décide quels comptes sont permis (§4.4). L'écran ne propose que ces comptes.
- Statuts : `BROUILLON` → `SOUMIS` → `VALIDÉ` (comptabilisé) ; ou `EN_ATTENTE` pour un transfert en
  deux temps (transit, chèque émis non débité, retrait DAB à affecter), qui sera **confirmé**,
  **confirmé en partie** (le reste devient un écart à décider), **annulé** ou **en retard**.
- Une opération validée n'est jamais modifiée. On la corrige par une **contre-passation** liée
  (« annule OP-… »), suivie de la bonne opération (D03).
- Chaque opération a une **date de pièce**, une **date de valeur**, une **date de saisie**, un auteur
  et un validateur (maker ≠ checker, `BR-X-07`).

### 4.3 Les trois soldes de chaque compte

- **Comptabilisé** = Σ écritures validées.
- **En attente** = comptabilisé ± les opérations en attente.
- **Disponible** = comptabilisé − les sorties en attente − les réservations (chèques émis non débités,
  traites à échéance dans N jours). C'est **le seul solde qui autorise une sortie** (`NEGATIVE_CASH_BOX`).

Pour une caisse, on ajoute le **compté** (dernier PV) et l'**écart** = compté − comptabilisé à la date
du PV. Un solde n'est jamais saisi (D02). Il est recalculé, et chaque rapport affiche le nombre de
lignes, Σ entrées, Σ sorties, le solde d'ouverture et le solde de clôture.

### 4.4 Le catalogue des opérations (minimum)

| Code | Opération | Écritures (de → vers) | Coût projet ? |
|---|---|---|---|
| ENC_CLIENT | Encaissement d'un décompte | Client → Banque ; la RS et les retenues → comptes tiers / bloqué | non (le produit naît au décompte) |
| PAY_FOURN | Paiement fournisseur | Banque/Caisse → Fournisseur ; RS → État | non (le coût naît à la facture ou au bon) |
| FACT_FOURN | Facture ou bon reçu | Fournisseur → **Coût** (projet × article) ou → **Stock** | **oui** si coût direct |
| PAY_ST | Paiement sous-traitant | Banque/Caisse → ST | non (le coût naît au décompte ST) |
| DEC_ST | Décompte ST validé | ST → **Coût** ; RG ST retenue | **oui** |
| PAY_POUR_COMPTE | Paiement pour le compte d'un ST (ses ouvriers, une location) | Caisse/Banque → bénéficiaire, **imputé au compte du ST** | non (c'est un paiement au ST) |
| DEP_CAISSE | Bon de caisse | Caisse → **Coût** (ou Porteur → Coût si payé de sa poche) | **oui** |
| ALIM | Alimentation d'une caisse | Banque/Caisse → **Transit** → Caisse (deux temps) | non |
| RETRAIT | Retrait DAB ou guichet | Banque → Transit DAB → Caisse ; frais → Coût « frais bancaires » | frais seulement |
| VERSEMENT | Espèces → banque | Caisse → Transit → Banque | non |
| VIR_INTERNE | Banque → banque | Banque A → Banque B | non |
| CAU_DEPOT / CAU_RETOUR | Caution en espèces, montant bloqué, chèque certifié | Banque/Caisse → **Bloqué** (caution n° …) → retour | non |
| CAU_FRAIS | Commission ou frais de caution bancaire | Banque → **Coût** « frais financiers » du marché | **oui** |
| GAR_EMISE / GAR_MAINLEVEE | Garantie bancaire (sans argent) | Hors bilan seulement | non |
| PRET / PRET_RETOUR | Prêt ou OB à une personne | Banque/Caisse → Tiers « prêt » → retour | non |
| APPORT / RETRAIT_ASSOCIE | Argent de l'associé du groupement | Associé ↔ Banque, ou Associé → Coût (s'il paie lui-même) | seulement la dépense qu'il paie |
| AVANCE_PORTEUR | Avance à justifier | Caisse → Porteur → (bons) Coût / retour | à la justification |
| ECART_CAISSE | Écart de comptage décidé | Caisse ↔ Coût « écarts » ou ↔ Porteur | selon la décision du gérant |
| FRAIS_BANQUE | Frais, agios | Banque → Coût « frais bancaires » (projet Bureau ou marché) | oui |
| REVERS_ETAT | Paiement de la RS, de la CNSS ou de la TVA | Banque → État | non (le coût est né à la paie ou à la facture) |

Ce catalogue remplace le texte libre « Désignation » comme **clé de classement**. La désignation reste,
mais comme commentaire. Il prolonge M15-4 (« mouvements A–G ») sans le contredire.

### 4.5 Pourquoi ce modèle règle d'un coup les pires problèmes

- Un transfert est **une** opération à deux pattes. Il ne peut pas être écrit d'un seul côté ni compté
  deux fois (P13, P17).
- La fiche d'un ST n'est plus une feuille : c'est **le relevé de son compte tiers**. Un paiement à son
  nom y apparaît forcément (P23, P24).
- Une caution ou un prêt ne touche jamais un compte de coût (P25, P28).
- Le solde est calculé, jamais saisi (P02).
- Le relevé de chaque compte tiers peut être signé par le tiers (preuve N2 de SOC-A).

---

## 5. Les cautions : un mouvement d'argent, jamais une valeur de projet

### 5.1 Trois formes, trois traitements

| Forme | Exemple SOC-A | Argent qui bouge ? | Traitement HYDRA |
|---|---|---|---|
| **A. Garantie bancaire** (la banque s'engage) | « Frais caution bancaire » 500–1 000 TND | non, sauf la commission | Instrument hors bilan : banque, n°, marché, type (provisoire, définitive, avance, RG), montant, date d'effet, date de mainlevée prévue. La **commission** est un coût du marché (CAU_FRAIS). |
| **B. Caution en argent** (espèces versées au comptable public, montant bloqué, chèque certifié) | « Blocage montant caution définitive » ; « Caution provisoire versée au compte de l'agent comptable » | **oui** | CAU_DEPOT : Banque/Caisse → compte **BLOQUÉ** « Caution n° … » lié au marché ou à l'AO. Le retour (CAU_RETOUR) solde ce compte. Le solde bloqué est affiché dans la trésorerie comme **indisponible**. |
| **C. Dépôt de garantie hors marché** (location de la maison du chantier, compteur…) | « Location maison (1 mois + caution) » | oui | L'opération est **découpée** : le loyer va au coût du chantier, le dépôt va au compte BLOQUÉ « dépôt location ». Le dépôt est restitué ou passé en coût, sur décision, à la fin du bail. |

La **retenue de garantie** que le client garde sur nos décomptes n'est pas une caution que nous versons.
C'est une **créance** sur le client (compte tiers client, sous-compte RG), libérable à une date calculée
(`09`, art. 111). Quand elle est remplacée par une caution (art. 112), elle devient une garantie de forme A.

### 5.2 Cycle de vie d'une caution

`DEMANDÉE` → `ÉMISE` (ou `VERSÉE`, pour la forme B) → `EN COURS` → `MAINLEVÉE DEMANDÉE` →
`RESTITUÉE` (ou `SAISIE` par le client, ou `PASSÉE EN COÛT`).
La date de mainlevée prévue est calculée depuis le marché : AO perdu → restitution de la provisoire ;
réception → définitive (art. 108) ; réception définitive + 4 mois → RG (art. 111).

### 5.3 Cas réels traités

| Cas réel | Avec HYDRA |
|---|---|
| Deux cautions de quelque 12 000 TND sorties, revenues six semaines plus tard | CAU_DEPOT, puis CAU_RETOUR sur le même compte « Caution CRDA … ». Effet sur le coût et sur les recettes : 0. Durée de blocage visible. |
| Caution provisoire reçue, puis reversée à un partenaire | Ce n'est pas notre caution : l'argent passe par le compte tiers du partenaire (reçu pour lui, reversé à lui). Solde 0, et la trace reste. |
| Chèque certifié annulé, puis même montant payé en espèces | Une caution = un dossier. Changer de forme passe par une opération « remplacement de forme » liée au même dossier, et la forme B en espèces au-delà du seuil légal est contrôlée. |
| Destination « SOC-A » au lieu du marché | Une caution en argent doit avoir un AO ou un marché (`CAUTION_NO_CONTRACT`). |

### 5.4 Contrôles des cautions

| Clé | Règle | Niveau |
|---|---|---|
| `CAUTION_AS_COST` | Une caution ou un dépôt ne peut pas être imputé à un compte de coût. | IMPOSSIBLE |
| `CAUTION_NO_CONTRACT` | Une caution (forme A ou B) sans AO ni marché. | BLOCK (le gérant peut forcer : AO pas encore créé) |
| `CAUTION_WORD_IN_EXPENSE` | Le mot « caution », « cautionnement » ou « dépôt » apparaît dans un bon ou une dépense : on propose de découper. | WARN |
| `CAUTION_OVERDUE` | Date de mainlevée prévue dépassée de 30 jours, caution toujours en cours. | WARN + tâche de relance (M08) |
| `CAUTION_RATE_CHECK` | Montant hors des taux du marché (provisoire 0,5–1,5 %, définitive ≤ 3 %, RG + cautionnement ≤ 15 %). | WARN |
| `CAUTION_CASH_OVER_LIMIT` | Caution de forme B payée en espèces au-delà du seuil légal. | WARN fort (motif obligatoire) |
| `CAUTION_RETURN_MISMATCH` | Retour ≠ montant versé : l'écart doit être nommé (frais, saisie partielle). | BLOCK tant que l'écart n'est pas nommé |

---

## 6. La caisse : fonds fixe, transit, comptage

### 6.1 La fiche de caisse (acte d'ouverture)

Porteur unique, suppléant, projet ou chantier, **fonds fixe**, plafond par opération, catégories
permises, délai de remise des pièces (par exemple 7 jours) et fréquence de comptage (par exemple
hebdomadaire). Une caisse sans porteur ne peut rien recevoir.

### 6.2 Le cycle de la caisse

1. **Alimentation en deux temps** (ALIM) : l'envoyeur crée l'opération ; l'argent est en **transit** ;
   le porteur confirme la réception (avec son code ou une photo de la décharge). Un écart à l'arrivée crée
   un écart à décider. Le rapprochement bancaire confirme les retraits.
2. **Dépenses** : bon de caisse avec photo, montant, catégorie, projet × article. Quantité obligatoire
   pour les articles suivis (tubes, ciment, gasoil… voir §9).
3. **Paiement de sa poche** : le porteur saisit une dépense « payée par moi ». Son compte tiers devient
   créditeur. **La caisse ne devient jamais négative.**
4. **Réapprovisionnement** = Σ bons justifiés ± écart approuvé, pour revenir au fonds fixe.
5. **Comptage** (PV) : billetage, comptage à l'aveugle (le porteur ne voit pas le solde attendu), n° de
   la dernière pièce, photo, témoin. Écart au-delà de la tolérance (par exemple 1 TND) → décision du gérant :
   coût « écarts de caisse », charge au porteur, ou pièce oubliée.
6. **Clôture** : le PV verrouille les lignes jusqu'à la dernière pièce.

### 6.3 Contrôles de la caisse

| Clé | Règle | Niveau |
|---|---|---|
| `NEGATIVE_CASH_BOX` | Le solde disponible de la caisse deviendrait négatif. | BLOCK (proposer « payé par le porteur ») |
| `CASH_IN_NO_ORIGIN` | Entrée d'espèces sans origine : il faut un transfert, un encaissement client avec reçu, ou un retour de prêt d'une personne nommée. | BLOCK |
| `TRANSIT_LATE` | Transit non confirmé après 48 h. | WARN, puis BLOCK des nouvelles alimentations de cette caisse après 7 jours |
| `TRANSIT_SELF_CONFIRM` | Celui qui a retiré l'argent confirme seul l'arrivée. | WARN (le rapprochement bancaire fait foi) |
| `BOX_NOT_COUNTED` | Pas de PV depuis 14 jours. | WARN à 7 jours ; BLOCK de toute nouvelle alimentation à 14 jours (déjà prévu dans FIN-A v8) |
| `BOX_ABOVE_FUND` | Solde au-dessus du fonds fixe. | WARN |
| `RECEIPT_LATE` | Bons attendus non remis après le délai de la fiche. | WARN, puis BLOCK du réapprovisionnement |
| `CASH_OVER_LEGAL_LIMIT` | Paiement en espèces ≥ 5 000 TND HT à un même tiers (paramètre daté). | WARN fort (motif obligatoire ; le coût est marqué « non déductible ») |
| `CASH_SPLIT` | Même bénéficiaire, 1 à 3 jours, somme ≥ seuil légal ou ≥ plafond de la caisse. | WARN |
| `CASH_PAYMENT_LIMIT` | Opération au-dessus du plafond de la caisse. | BLOCK (le gérant peut forcer) |
| `ROUND_AMOUNTS` | Part anormale de montants ronds chez un porteur (rapport mensuel). | Information |
| `LOCKED_PERIOD` | Écriture datée dans un mois clôturé. | BLOCK (`BR-X-16`) |

---

## 7. La banque et la justification

### 7.1 La banque fait foi

> **Mise à jour 18/12/2026** : règles de rapprochement ordonnées R-1 à R-7 (n° de chèque, n° `BP-…` dans le libellé, cas sûr, 1:N proposé, frais, « paiement sans bon », encaissements) et écran « Valider le mois » qui ne montre que les écarts : voir `44` §6. La V1.2 (D140) a codé le cas sûr et « Créer l'opération ».


- **Import du relevé** (Excel, CSV ou PDF converti), avec trois validations avant d'accepter le fichier :
  solde de départ = solde de fin du relevé précédent ; totaux = ceux du PDF ; pas de doublon de ligne.
  Deux relevés qui se chevauchent sont dédoublonnés (méthode SOC-A).
- **Rapprochement** : automatique seulement dans les cas sûrs (même compte, même montant, ± 7 jours, ou
  même n° de chèque). Le reste est proposé (1:N, N:1, N:N, net = brut − RS, frais DAB ≤ 5 TND) puis
  confirmé par une personne.
- Toute ligne de relevé non rapprochée devient une tâche « à identifier ». **Le mois ne se clôture pas
  tant que l'écart non expliqué ≠ 0,000.**
- Une ligne de relevé peut être **ventilée** entre plusieurs bénéficiaires, ST ou projets (✂ de SOC-A).
- **Chèques et effets** : un seul objet par instrument : `ÉMIS → REMIS → DÉBITÉ / REJETÉ / ANNULÉ`.
  La série du chéquier est rattachée au compte. Le chèque émis réduit le **disponible** dès l'émission.

### 7.2 Niveaux de preuve (repris de SOC-A)

| Niveau | Sens | Effet |
|---|---|---|
| N1 | Prouvé par la banque (ligne de relevé rapprochée) | le plus fort |
| N2 | Relevé de compte signé par le tiers (ST, associé, porteur) | fort |
| N3 | Pièce jointe et confirmée (facture, situation, attachement, reçu signé) | normal |
| N4 | Ligne seule, sans pièce | **à justifier** : compte dans le tableau des justifications |

Une facture d'un fournisseur au-delà d'un seuil exige un **tiers connu** (matricule fiscal, RIB). Une
pièce n'est liée qu'une fois, sauf partage déclaré (« pièce partagée » entre plusieurs lignes, avec le
reste à répartir).

### 7.3 Contrôles banque et justification

| Clé | Règle | Niveau |
|---|---|---|
| `BANK_STATEMENT_GAP` | Relevé manquant, ou solde d'ouverture ≠ solde de fin précédent. | BLOCK de l'import |
| `BANK_UNMATCHED_AT_CLOSE` | Lignes non rapprochées à la clôture. | BLOCK de la clôture |
| `CHEQUE_WRONG_ACCOUNT` | N° de chèque d'une série d'un autre compte. | BLOCK |
| `CHEQUE_OVER_SHEET_LIMIT` | Chèque > 30 000 TND, ou chéquier périmé (paramètres datés, loi 2024-41). | WARN |
| `GROSS_NET_MISMATCH` | Net + RS ≠ brut au millime. | BLOCK |
| `MISSING_RECEIPT` | Dépense sans pièce après N jours. | WARN, puis BLOCK progressif pour un ST (7 / 15 / 30 jours, sortie immédiate en joignant la pièce, forçage par le gérant avec motif) |
| `DUPLICATE_INVOICE` | Même tiers + même n° de facture nettoyé (« INV-100 » = « inv100 »). | BLOCK |
| `DUPLICATE_PAYMENT` | Même tiers + même montant à 30 jours, ou même montant + même date dans deux caisses. | WARN (« pas un doublon » est mémorisé : loyers, salaires, gasoil) |
| `NEW_RIB` | Premier paiement vers un nouveau RIB ; changement de RIB d'un tiers. | WARN ; changement validé par le gérant |
| `THIRD_PARTY_FREE_TEXT` | Bénéficiaire en texte libre. | IMPOSSIBLE (choisi dans la liste des tiers, M11) |

---

## 8. Sous-traitants : le compte ST relie travaux et argent

Minimum avant le module M16 complet :

- **Compte tiers ST par contrat** (et non par feuille). Crédit = décomptes ST validés (travaux HT + TVA −
  RG − avance remboursée). Débit = paiements, paiements pour compte, avances, compensations.
- **Reste à payer** = crédit − débit. **RG ST** = sous-compte, libérable à la date du contrat.
- Le relevé du compte ST est signable (N2). Il remplace la fiche Excel du ST.

| Clé | Règle | Niveau |
|---|---|---|
| `ST_PAID_OVER_CERTIFIED` | Payé > certifié + avance autorisée au contrat. | WARN si l'écart est couvert par la RG ; BLOCK au-delà (le gérant peut forcer, motif obligatoire) |
| `ST_NO_CONTRACT` | Paiement à un ST sans contrat ni bon de commande sur ce projet. | BLOCK |
| `ST_PAYMENT_UNALLOCATED` | Ligne de banque dont le libellé nomme un ST, non imputée à son compte. | RAPPROCHEMENT (tâche) |
| `ST_BLOCKED_DOCS` | Pièces manquantes depuis plus de 30 jours. | BLOCK (règle FIN-A v4) |
| `ST_PAST_EDIT` | Changement du décompte ST dans un mois clôturé. | IMPOSSIBLE (contre-passation datée du mois ouvert) |

---

## 9. Stock : le lien minimal avec l'argent

Le stock complet arrive en R4 (D01). Pour que le coût d'un projet soit juste dès R2 :

- Chaque achat de matériau choisit sa **destination** : `CHANTIER` (coût direct du projet) ou
  `MAGASIN` (compte STOCK, sans coût). En R2, presque tout est `CHANTIER` ; le choix existe pour ne
  pas devoir refaire les données plus tard.
- **Articles suivis** (liste réglable, au départ : tubes PEHD et fonte, pièces spéciales, ciment, gasoil,
  location d'engins) : **quantité et unité obligatoires** sur le bon ou la facture. Le prix unitaire peut
  alors être comparé entre projets (vue du gérant de FIN-A v8).
- Une sortie de magasin vers un chantier (R4) transforme le STOCK en COÛT, au coût moyen (Q12).
- Le BL (M14) rapproche la quantité reçue de la quantité facturée (rapprochement à trois voies en R4).

| Clé | Règle | Niveau |
|---|---|---|
| `TRACKED_ITEM_NO_QTY` | Article suivi sans quantité. | WARN (BLOCK en R4) |
| `UNIT_PRICE_OUTLIER` | Prix unitaire > k × la médiane des 90 derniers jours pour cet article. | WARN |
| `INVOICE_QTY_OVER_BL` | Quantité facturée > quantité reçue (R4). | WARN |

---

## 10. Catalogue : chaque problème a sa parade

| Problème | Parade principale | Clé(s) | Niveau |
|---|---|---|---|
| P01 Feuilles multiples | Un seul grand livre ; feuilles = vues | — | IMPOSSIBLE |
| P02 Soldes saisis | Solde calculé | — | IMPOSSIBLE |
| P03 Texte libre | Listes (mode, compte, catégorie, tiers) | `THIRD_PARTY_FREE_TEXT` | IMPOSSIBLE |
| P04 Tiers en double | Tiers unique (matricule fiscal, CIN, RIB) ; fusion avec journal | `DUPLICATE_THIRD_PARTY` | BLOCK |
| P05 Dates fausses | Date typée ; future refusée ; plus de 60 jours avant la date de saisie → motif | `FUTURE_DATE`, `BACKDATED_ENTRY` | BLOCK / WARN |
| P06 Fichier gonflé | Base de données | — | IMPOSSIBLE |
| P07 Historique réécrit | Journal en ajout seul, clôture, revue Vu / Validé | `LOCKED_PERIOD`, `MouvementModifie` | BLOCK |
| P08 Banque non écrite | Import du relevé ; tâche « à identifier » | `BANK_UNMATCHED_AT_CLOSE` | RAPPROCHEMENT + BLOCK de la clôture |
| P09 Ligne banque sans relevé | Même règle, dans l'autre sens | idem | RAPPROCHEMENT |
| P10 Virement en N lignes | Une opération, N imputations | — | IMPOSSIBLE |
| P11 Retraits DAB | Opération RETRAIT : transit + frais séparés ; date réelle lue dans le libellé | — | IMPOSSIBLE + RAPPROCHEMENT |
| P12 Chèques | Instrument chèque, série par compte | `CHEQUE_WRONG_ACCOUNT` | BLOCK |
| P13 Virement interne pris pour une dépense | VIR_INTERNE | — | IMPOSSIBLE |
| P14 Brut et net | Règlement brut / RS / net | `GROSS_NET_MISMATCH` | BLOCK |
| P15 Trou des espèces | Fonds fixe + transit + comptage + conservation globale | invariant I3 | RAPPROCHEMENT |
| P16 Entrées sans preuve | Origine obligatoire | `CASH_IN_NO_ORIGIN` | BLOCK |
| P17 Transfert d'un seul côté | Transfert à deux pattes, en deux temps | `TRANSIT_LATE` | IMPOSSIBLE + WARN |
| P18 Caisse négative | Disponible ≥ 0 ; « payé par le porteur » | `NEGATIVE_CASH_BOX` | BLOCK |
| P19 « Compte » sur une dépense en espèces | Deux champs distincts : **payé depuis** (poche) et **à la charge de** (entité ou associé) | — | IMPOSSIBLE |
| P20 Ni comptage ni clôture | PV et clôture du mois | `BOX_NOT_COUNTED` | WARN → BLOCK |
| P21 Sans pièce | Niveaux de preuve, relances, blocage progressif | `MISSING_RECEIPT` | WARN → BLOCK |
| P22 ST payé plus que ses travaux | Compte ST | `ST_PAID_OVER_CERTIFIED` | WARN / BLOCK |
| P23 Paiement hors fiche | La fiche est le relevé du compte | — | IMPOSSIBLE |
| P24 Paiement pour compte | PAY_POUR_COMPTE | — | IMPOSSIBLE |
| P25 Prêts et OB | Tiers « prêt » ; registre par personne ; retour en espèces avec reçu signé | `CASH_IN_NO_ORIGIN`, `LOAN_OVERDUE` | BLOCK / WARN |
| P26 Associé | Compte courant associé ; apports en nature confirmés par relevé signé | `PARTNER_UNCONFIRMED` | WARN |
| P27 Doublons | Règles de doublon | `DUPLICATE_*` | BLOCK / WARN |
| P28 Caution comptée comme coût ou recette | Compte BLOQUÉ / hors bilan | `CAUTION_AS_COST` | IMPOSSIBLE |
| P29 Caution mélangée à un loyer | Découpage proposé | `CAUTION_WORD_IN_EXPENSE` | WARN |
| P30 Caution qui transite ou change de forme | Dossier caution + compte tiers du partenaire | `CAUTION_RETURN_MISMATCH` | BLOCK |
| P31 Trésorerie floue | Trois soldes ; bloqué à part ; engagements ; prévision à 13 semaines | `CASH_FORECAST_BELOW_FLOOR` | WARN |

**Niveaux par défaut** (D04) : WARN partout, sauf les BLOCK listés, qui protègent l'**existence**
de l'argent (caisse négative, entrée sans origine, mois clôturé, brut ≠ net, doublon de facture, chèque
d'un autre compte). Tout forçage d'un BLOCK : personne autorisée, motif, journal, tuile « Exceptions »
du gérant. **Nouveau départ** : les contrôles progressifs (pièces, relances) ne comptent qu'à partir de
la date de mise en service.

---

## 11. Invariants vérifiés à chaque enregistrement et chaque nuit

| # | Invariant | Si faux |
|---|---|---|
| I1 | Chaque opération : Σ écritures = 0 au millime | refus de l'enregistrement |
| I2 | Solde de clôture du mois n−1 = solde d'ouverture du mois n, pour chaque compte | alerte au contrôleur |
| I3 | Conservation des espèces : Σ caisses + Σ transit = alimentations − dépenses justifiées ± écarts approuvés | alerte |
| I4 | Caisse : compté + bons non remboursés = fonds fixe (au PV) | écart à décider |
| I5 | ST : payé ≤ certifié + avance autorisée | `ST_PAID_OVER_CERTIFIED` |
| I6 | Banque : solde HYDRA du compte = solde du relevé à la date du relevé, ou écarts tous nommés | blocage de la clôture |
| I7 | Coût du projet = Σ comptes de coût du projet, et rien d'autre (aucune écriture de classe ARGENT, BLOQUÉ, TIERS ou TRANSIT) | refus |

---

## 12. Trésorerie et prévision (lien avec M24)

**Position du jour**, par entité, par banque et par projet :

| Ligne | Calcul |
|---|---|
| Disponible banques | Σ disponible des comptes bancaires (date du dernier relevé affichée) |
| Disponible espèces | Σ caisses (dernier PV et âge affichés) |
| En transit | Σ transit (avec l'âge) |
| **Trésorerie disponible** | somme des trois lignes ci-dessus |
| Bloqué (à part) | cautions en argent, dépôts |
| Engagements | chèques émis non débités, traites à échéance, RS / CNSS / TVA à reverser, ST à payer (reste dû), factures fournisseurs échues |
| À recevoir | décomptes déposés, avec date prévue = date de dépôt + délai réel appris par client (et non le délai légal) |
| Hors bilan | garanties bancaires en cours (risque, pas de l'argent) |

**Prévision à 13 semaines** : mise à jour chaque lundi ; semaine par semaine, solde prévu = disponible
+ à recevoir − engagements − dépenses récurrentes (salaires, CNSS le 28, loyers). On mesure ensuite
l'erreur de prévision semaine après semaine. Contrôle `CASH_FORECAST_BELOW_FLOOR` : solde prévu sous
le plancher fixé par le gérant (WARN + notification). Le simulateur complet reste en M24 (`12`).

---

## 13. Le minimum réel pour R2

| # | Brique | Étape `10` | Priorité |
|---|---|---|---|
| A1 | Comptes (6 classes), opérations équilibrées, statuts, contre-passation, trois soldes | M15-1, M15-2 | MUST |
| A2 | Catalogue des opérations §4.4, avec écrans « + Opération » guidés (un type → comptes permis) | M15-4 | MUST |
| A3 | Transferts en deux temps (transit, retrait DAB, versement) | M15-3 | MUST |
| A4 | Caisse à fonds fixe, bons, « payé par le porteur », PV de comptage | M15-5 | MUST |
| A5 | Import des relevés, rapprochement, ventilation, chèques | M15-7, M15-8 | MUST |
| A6 | Comptes tiers : ST (minimal §8), porteur, associé, prêt, État (RS) ; relevé signable | M15-6, M15-9 | MUST |
| A7 | Cautions : trois formes, dossier, cycle de vie, compte BLOQUÉ | M15-8 | MUST |
| A8 | Contrôles §10 (clés, niveaux, forçage, tuile Exceptions) et invariants §11 | M15-2, `04` | MUST |
| A9 | Clôture du mois (liste de 11 étapes, verrouillage) | M15-10 | MUST |
| A10 | Reprise : import du classeur Excel **avec rapport d'anomalies, sans correction silencieuse** ; soldes d'ouverture « départ écrit, non prouvé » | M15-11 | MUST |
| A11 | Position de trésorerie du jour + prévision à 13 semaines simple | M15-12, M24-1 | SHOULD |
| A12 | Destination CHANTIER / MAGASIN, quantités des articles suivis | M17 (pré-R4) | SHOULD |
| A13 | Prix unitaire comparé entre projets ; détection des montants ronds | M20 | LATER |

Ordre interne conseillé : A1 → A2 → A3 → A4 → A5 → A6 → A7 → A8 → A9 → A10, avec A11 dès que A5
tourne. Les briques A1–A3 passent avant tout le reste : elles **rendent impossibles** les erreurs qui
créent de l'argent à partir de rien.

**Événements** (compléter `14` §4) : `CautionVersee`, `CautionRestituee`, `CautionEnRetard`,
`TransitConfirme`, `CaisseComptee`, `EcartCaisseDecide`, `ReleveImporte`, `LigneBancaireAIdentifier`,
`PaiementSTAuDela`, `ControleForce`.

---

## 14. Reprise de l'existant SOC-A

1. Lire le classeur sans le modifier, et **lister** les anomalies avant tout chargement : textes en
   nombres, dates en texte, soldes qui cassent, lignes sans date, doublons, colonnes « Compte » sur des
   espèces.
2. Charger les relevés Banque 1 comme vérité (déjà validés au millime par SOC-A pour 2025).
3. Créer les soldes d'ouverture par compte à une date choisie : banques = solde du relevé ; caisses =
   **premier comptage réel** (et non le solde du livre) ; l'écart est montré comme « passé non prouvé ».
4. Reprendre les décisions déjà prises dans SOC-A (regroupements, liens, alias, décisions de prêt) quand
   elles sont confirmées par une personne. Les identifiants de lignes restent ceux de `convert.py`
   (règle du module Contrôle).

---

## 15. Décisions proposées et questions

| # | Proposition | Recommandation |
|---|---|---|
| D29 | Grand livre type banque : tout solde est un compte, toute opération est un transfert équilibré, le coût du projet = comptes de coût seulement | Oui |
| D30 | Cautions : trois formes (garantie hors bilan / argent bloqué / dépôt hors marché), jamais un coût, toujours liées à un AO ou à un marché | Oui |
| D31 | Caisse chantier : « payé par le porteur » au lieu d'une caisse négative | Oui |
| D32 | Les fiches ST, associé, porteur et prêt = relevés de comptes tiers signables | Oui |
| D33 | Deux champs distincts : « payé depuis » et « à la charge de » | Oui |
| D34 | BLOCK seulement pour ce qui protège l'existence de l'argent ; WARN pour le reste ; blocage progressif des pièces avec nouveau départ | Oui |
| D35 | Destination CHANTIER / MAGASIN dès R2 | Oui (léger) |

| # | Question | Bloque |
|---|---|---|
| Q23 | Quel fonds fixe et quel porteur pour chaque caisse chantier ? Qui peut confirmer une réception de transit ? | A4 |
| Q24 | Le comptable peut-il confirmer : non-déductibilité ≥ 5 000 TND en espèces, comptes SCE pour le transit, les écarts et les dépôts, durée de conservation des pièces ? | §2 |
| Q25 | Les cautions de forme B (blocage, chèque certifié) sont-elles fréquentes, ou presque tout passe-t-il par des garanties bancaires Banque 1 ? | A7 |
| Q26 | Seuil de plancher de trésorerie et jour de mise à jour de la prévision ? | A11 |
| Q27 | Liste des articles suivis en quantité dès R2 ? | A12 |
| Q28 | Date de « nouveau départ » pour les contrôles de pièces ? | A8 |

---

## 16. Sources

- Application FIN-A (LISEZ-MOI v4–v41 ; rapports « Recherche — rôles, caisses, vue du gérant »,
  « Finance operations and money flow UX », « Recherche — BI et regroupements » ; exports du 11/12/2026),
  dossier local du gérant, lu en lecture seule. **Données confidentielles, jamais copiées dans un dépôt.**
- [Business News, 04/02/2026 — transactions en espèces après la LF 2026](https://businessnews.com.tn/2026/02/04/transactions-en-especes-en-tunisie-ce-que-change-reellement-la-nouvelle-reglementation-fiscale/1386603/)
- [La Presse, 13/04/2025 — paiement en liquide et sanctions fiscales (tribune)](https://www.lapresse.tn/2025/04/13/tribune-paiement-en-argent-liquide-entre-sanctions-fiscales-et-limites-structurelles/)
- [WebManagerCenter, 23/01/2025 — loi 2024-41 sur les chèques](https://www.webmanagercenter.com/2025/01/23/539093/plafond-des-cheques-verification-electronique-les-principales-mesures-de-la-nouvelle-loi-tunisienne/)
- [PwC Tax Summaries — Tunisie, retenues à la source](https://taxsummaries.pwc.com/Tunisia/Corporate/Withholding-taxes)
- [Tunisie Numérique — charges déductibles, art. 12 et 14 du Code IRPP-IS](https://www.tunisienumerique.com/charges-deductibles-la-faille-qui-expose-lentreprise-tunisienne-au-redressement-fiscal/)
- [Tunisie Numérique — marchés publics, chèques et retards de paiement](https://www.tunisienumerique.com/marches-publics-le-changement-des-regles-regissant-les-transactions-par-cheques-en-2025-a-accentue-la-reticence-des-entreprises-rapport/)
- [TigerBeetle — transferts en deux temps](https://docs.tigerbeetle.com/coding/two-phase-transfers/)
- [Modern Treasury — types de soldes d'un grand livre](https://moderntreasury.com/journal/how-to-think-about-ledger-balances)
- [Corpay — trésorerie des entreprises de construction](https://www.corpay.com/resources/blog/construction-cash-flow)
- Documents du projet : `04`, `07`, `09`, `10`, `12`, `13`, `14`.
