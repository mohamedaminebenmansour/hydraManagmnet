# 49 — Une seule chaîne : commande, stock, sous-traitant, décompte, banque, caisse

Version 0.1 du 20/12/2026. Étude, **rien n'est codé ici**. Décision : D152 (`39` §9.3), approuvée par le gérant le 20/12/2026.
Base : le dossier réel PRJ-B (déjà étudié dans `32`, anonymisé), 170 bons pour paiement, les fichiers de suivi, et une recherche.
Les vrais montants restent hors du dépôt. Ce document **relie** `10` (M13, M16), `27` (contrat ST, stock), `44` (achat → banque) et
`46` (imputation) ; il ne les répète pas. Le numéro 48 est celui d'une revue extérieure gardée hors du dépôt.

## 0. En bref

1. **Le bon pour paiement n'est pas le vrai problème : c'est la fin d'une chaîne qui n'a pas de début.** Dans PRJ-B, presque tout
   existe (commande, BL, pointage, métré, bon), mais dans des fichiers qui ne se parlent pas.
2. **L'objet qui manque est le compte du sous-traitant.** Le sable et les engins payés à sa place ont une valeur égale à **40 %** du décompte
   de ST-1 et **21 %** de celui de ST-2. Aucune ligne de leurs décomptes ne les montre.
3. **Le même objet, retourné, est le compte avec le titulaire** (SOC-B encaisse, SOC-A a sa part). Le fichier réel affiche `#REF!` pendant
   onze mois : personne ne pouvait lire le solde.
4. **Une facture se valide contre une preuve** : reçu (BL), fait (pointage ou attachement), ou ticket (petite dépense).
   Sans preuve, elle attend. HYDRA ne fait pas encore ce contrôle (§4).
5. **Elle se ferme par une deuxième preuve** : la ligne de banque, ou la décharge signée et le comptage de la caisse.
6. Le gérant approuve **l'engagement** (commande, contrat ST) et une **liste de paiements**, pas 170 papiers un par un.

## 1. La chaîne

```
 GÉRANT approuve          PREUVE que c'est dû                 DETTE                 SORTIE D'ARGENT       PREUVE que c'est payé
 ────────────────         ──────────────────────────         ─────────────────     ─────────────────     ──────────────────────────
 Commande (BC)      ───►  BL / réception ──► STOCK     ───►  Facture validée  ─┐
 Location d'engin   ───►  Pointage (jours, voyages)    ───►  Facture validée  ─┤                      ┌► Ligne de banque
 Contrat ST         ───►  Attachement ST               ───►  Décompte ST net  ─┼──► Bon pour paiement ┤
 Contrat récurrent  ───►  Échéance prévue              ───►  Facture validée  ─┤    (fait par HYDRA)  └► Décharge signée
 Dotation de caisse ───►  Tickets de la période        ───►  Relevé de caisse ─┘                          + comptage de la caisse

 STOCK ──► posé par nous ───────────────────────────► coût du lot
       └─► remis au ST ─────► retenu dans son décompte, selon son contrat

 ATTACHEMENT ST (quantités) ──► comparé à ──► ATTACHEMENT CLIENT ──► DÉCOMPTE CLIENT ──► part du titulaire ──► encaissement en banque
```

Le lien entre les trois mondes est la **quantité par article**, pas le montant :

| Contrôle | Règle | Ce que PRJ-B montre |
|---|---|---|
| Reçu ≤ commandé | par article, tolérance réglable | Le fournisseur et le chantier diffèrent sur 2 diamètres sur 10 |
| Facturé ≤ reçu | par ligne de facture | Non contrôlé dans HYDRA aujourd'hui |
| Posé ≤ reçu − stock réel | par article | 0,7 % des tubes sans explication : normal au total, mais presque tout sur un seul diamètre |
| Posé ≤ tranchée ouverte | par tronçon | Un ST a posé plus de mètres qu'il n'en a creusé sur un diamètre |
| Attachement client ≤ posé | par tronçon, une seule fois | Une antenne passée deux fois, trouvée à la main à la fin |
| Attachement ST ≤ attachement client | par article, alerte seule (M16-2) | Même métré recopié dans deux fichiers |
| Cumul = précédent + mois | calculé, jamais tapé | Deux lignes d'un décompte ST ont un cumul faux |

## 2. L'objet central : le compte de situation

Un seul modèle, deux sens. C'est le calcul que les logiciels de BTP appellent *progress payment* avec *retainage* et *backcharge*.

| Ligne | Compte du ST (nous devons) | Compte avec le titulaire (on nous doit) |
|---|---|---|
| + Travaux | Attachement ST validé × prix du contrat ST | Notre part du décompte client |
| − Fourni par l'autre partie | Sorties de stock vers le ST | Matériaux achetés par le titulaire pour nous |
| − Payé à sa place | Engins, sable, transport payés à un tiers | Factures payées par le titulaire à un tiers |
| − Avances | Bons d'avance non encore repris | Virements d'avance du titulaire |
| − Retenue de garantie | Taux du contrat, libérée à la réception | Même règle, dans l'autre sens |
| − Retenue à la source | Une seule fois par paiement, certificat lié | Une seule fois, certificat reçu |
| − Déjà payé | Bons payés | Encaissements en banque |
| **= Reste** | **Devient le bon pour paiement** | **Devient l'encaissement attendu** |

Règles :
- **CS-1** Chaque ligne vient d'un document existant, cliquable. Aucun montant retapé, aucun solde stocké : une vue, comme `facture_balance`.
- **CS-2** Un paiement ou une sortie de stock demande « pour qui ? » : le chantier, un ST, le titulaire. C'est **le seul champ nouveau** sur le terrain.
- **CS-3** Le contrat dit si le fourni est **déduit** ou **offert** (`27` §3.1). Sans réponse, HYDRA montre le montant et demande : il ne déduit jamais seul.
- **CS-4** Une déduction est visible par le ST **avant** le décompte, avec sa preuve (BL, pointage). Une déduction découverte à la fin devient un litige.
- **CS-5** Une déduction réduit ce qu'on paie, **pas** le montant du contrat (règle commune à Vista et JD Edwards).
- **CS-6** Reste négatif : le ST a reçu trop. Le bon suivant passe en rouge.
- **CS-7** Mode de TVA et nature HT / TTC fixés par contrat ou par fournisseur, jamais par mois (dans PRJ-B, le même prix est TTC puis HT).

Exemple inventé, ST-1, situation n° 2 :

| | DT |
|---|---|
| Travaux cumulés validés | 100 000 |
| Retenue de garantie 5 % | −5 000 |
| Sable remis (30 voyages × 300) | −9 000 |
| Engins payés à sa place (20 jours × 500) | −10 000 |
| Avances | −30 000 |
| Déjà payé, situation n° 1 | −25 000 |
| **Reste à payer, avant retenue à la source** | **21 000** |

## 3. La vie d'une facture

| État | Ce qui le donne | Qui |
|---|---|---|
| Reçue | Photo ou PDF, fournisseur, numéro, montant | Comptabilité ou assistant |
| Contrôlée | Quantité et prix comparés au BL et au BC | HYDRA |
| Validée | Pas d'écart : en un clic. Écart : un motif | Comptabilité ; chef de projet si l'écart est sur le chantier |
| Bon prêt | Créé depuis la facture, montant = reste à payer | HYDRA |
| Autorisée | Visa selon la société (`44` §3.2) | Gérant, DAF |
| Payée | Mouvement validé | Trésorerie |
| **Prouvée** | Ligne de banque **ou** décharge signée, puis comptage de la caisse | HYDRA propose, une personne confirme |

Par la banque : l'écran part du relevé. Ligne trouvée seule → confirmer ; plusieurs factures possibles → cocher ; rien → « à expliquer ».
Odoo fait la même différence entre « en paiement » et « payé ». C'est le point 3 de T17.

Par la caisse, trois cas, à ne pas mélanger :
1. **Facture payée en espèces** : même facture, même bon ; la preuve est la décharge.
2. **Petit ticket** : pas de bon. Le porteur photographie ; les tickets sont validés **ensemble** et la caisse est rechargée du montant validé.
3. **Argent envoyé à la caisse** : un transfert, pas une dépense. Le compter comme coût double le coût.

Espèces : total par **facture** ≥ 5 000 DT TTC = alerte forte. Le total par jour ne suffit pas, une facture peut être payée en plusieurs fois.

## 4. Ce que HYDRA fait déjà, ce qui manque

| Maillon | Aujourd'hui | Manque |
|---|---|---|
| Commande, visa cumulé 30 jours | Fait (D135, D138) | — |
| BL → stock | Fait ; le tiers existe sur le mouvement de stock | Sortie « remis au ST » reliée à son contrat |
| Facture → paiement, doublon de numéro | Fait (V70) | **Facturé ≤ reçu** : `facture_line` connaît déjà sa ligne de BL et de BC, mais la validation ne les compare pas |
| Bon automatique, PDF, signature | Fait (V77) | Naissance depuis un décompte ST ou un relevé de caisse |
| Saisies de terrain | Fait (V76) | Pointage d'engin avec « pour qui ? » |
| Coût par lot | Fait (V75) | Coût net du ST, après déductions |
| Banque ↔ paiement | Fait, 1 ligne = 1 paiement | « Vu en banque », virements non vus (T17) ; 1 ligne = N |
| Contrat ST, attachement, décompte ST | **Rien** | M16 |
| Compte avec le titulaire | **Rien** | M13-11 |
| Attachement et décompte client | **Rien** | M13 |

## 5. Par métier

| Métier | Voit en premier | Fait | N'a plus à faire |
|---|---|---|---|
| **Gérant** | Combien nous devons, combien on nous doit, 3 écarts | Approuve contrats, commandes, et la liste de paiement | Signer chaque petit bon |
| **DAF / finance** | Reste par ST, avances ouvertes, marge par chantier | Règle retenues, seuils, modes | Recalculer un décompte |
| **Trésorerie** | Bons autorisés, solde par compte | Paie, importe le relevé, confirme les lignes | Taper un bon |
| **Comptabilité** | Factures sans preuve, certificats de retenue | Valide les factures, prépare le dossier du mois | Chercher le BL |
| **Chef de projet** | Attachements à valider, écarts de quantité | Valide le travail du ST et le décompte client | Signer seul un paiement |
| **Ingénieur hydraulique** | Commandé, reçu, posé, essayé, par diamètre et PN | Valide métré et essais | Recompter à la fin |
| **Ingénieur génie civil** | Béton, acier, essais à 7 et 28 jours par ouvrage | Valide l'étape payable du ST | Croiser trois fichiers |
| **Magasinier** | À recevoir, à remettre | Reçoit, remet au ST | — |
| **Chef de chantier / d'équipe** | Sa journée, sa caisse | Photo du BL, jours d'engin, tickets | Remplir un tableau |
| **Sous-traitant** | Son relevé en PDF | Confirme ou conteste avec un motif | Découvrir une déduction à la fin |

## 6. Une petite société ne voit pas tout

| Réglage | Simple (2 à 10 personnes) | Standard | Complet |
|---|---|---|---|
| Facture ↔ BL | Avertit | Avertit, motif demandé | Bloque au-delà de la tolérance |
| Décompte ST | Montant et photo du métré | Quantités par article | + porte documentaire et agrément |
| Visas | Gérant seul | Chef de projet puis gérant | Seuils et deuxième personne |
| Compte du titulaire, décompte client | Cachés | Au choix | Affichés |
| Tickets de caisse | Validés par lot | Validés par lot | Plafond par ticket et par porteur |

Même modèle de données partout : changer de niveau montre ou cache des étapes, il ne change pas les calculs.

## 7. Où l'automatisme échoue (avis d'expert)

- **« Même montant, même bénéficiaire » n'est pas un contrôle de doublon.** Sur 170 bons : 211 paires de même montant, 47 avec le même
  bénéficiaire ; la plupart sont normales (avances rondes, voyages au même prix). Le bon contrôle est **le même BL, le même jour de pointage
  ou le même métré payé deux fois**. Sans preuve liée, HYDRA pose une question, il n'accuse pas.
- **Un bon sans preuve, seulement plus joli, ne corrige rien.** Automatiser le papier avant la réception rend l'erreur plus rapide.
- **Les avances sont le vrai risque.** Elles sont légitimes (le ST n'a pas de trésorerie). Il faut un plafond : avances ouvertes ≤ travaux constatés × taux.
- **Ne pas numériser les petits tickets un par un.** 29 % des bons valaient moins de 500 DT et ne faisaient que 3,5 % de l'argent.
- **Trop de niveaux tue le logiciel** (`23`). Le contrat ST commence avec un seul modèle : prix par ligne, déductions, 5 %.
- **Le métré reste un acte d'ingénieur.** HYDRA compare, il ne mesure pas.
- **Deux façons de travailler en même temps** : le mois d'essai doit comparer HYDRA à Excel, puis arrêter Excel.

## 8. Comment les autres font

| Logiciel | Ce qu'il fait | Repris |
|---|---|---|
| Trimble Vista | *Backcharge* suivi à part ; écriture négative qui réduit le paiement, pas le contrat | CS-5 |
| Oracle JD Edwards | *Progress payment* avec retenue et déduction par poste de coût | §2 |
| Sage 100 Contractor, Sage Intacct | Conformité du ST contrôlée au moment de payer | Porte documentaire, en alerte d'abord |
| Procore (article) | Prévenir vite, détailler, garder photos et journaux | CS-4 |
| Odoo 19 | Ligne de banque ↔ plusieurs factures, facture ↔ plusieurs lignes, ordre de règles | T17, puis 1 ligne = N |
| Codial, EBP Bâtiment | Situations, retenue de garantie, prorata, factures d'avancement de ST | §2 |

Aucune source lue ne décrit un **titulaire qui encaisse et un sous-traitant principal qui fait l'essentiel du chantier**. Le compte retourné (§2) est
donc un vrai avantage pour HYDRA. Ce n'est pas une preuve que personne ne le fait.

## 9. Règles tunisiennes vérifiées le 20/12/2026 (à confirmer avec le comptable)

| Sujet | Règle | Source | Dans HYDRA |
|---|---|---|---|
| Espèces | Amende de 20 % du montant pour l'acheteur dès 5 000 DT TTC, minimum 2 000 DT ; 8 % pour le vendeur qui ne déclare pas. La charge et la TVA restent déductibles depuis 2023 | Note commune 10/2023 (texte lu) | Alerte par facture, pas par jour |
| Retenue à la source | 1,5 % sur achats et services ≥ 1 000 DT TTC ; 1 % si le bénéficiaire est une société à l'IS de 20 % ; 0,5 % à 10 %. Due aussi sur un **acompte** d'une facture ≥ 1 000 DT, et sur un paiement ≥ 1 000 DT qui regroupe de petites factures | Guide InFirst 09/2026, citant la note commune 4/2011 | Calculée au **paiement**, pas tapée |
| Location d'engin, transport, construction | Dans ce même régime | Même guide | Nature du paiement |
| Certificat de retenue | Plateforme TEJ, selon les contribuables concernés | Même guide, ch. 10 | `45` |
| Garantie ST | 20 % du contrat, dans les 3 jours, pour salaires et CNSS ; après 7 jours d'impayé, le donneur d'ordre paie puis se retourne vers la banque | Arrêté du 23/09/2025 (texte lu) | Porte documentaire. Un ancien ministre la limite aux contrats publics ; le texte ne le dit pas |
| Agrément du ST | Autorisation écrite de l'acheteur public | Décret 2014-1039, art. 88 (`09`) | Champ « agréé le » |
| Plafond de 50 % sous-traité | Cité par une source secondaire, **non vérifié** dans le décret | — | Aucune règle avant confirmation |

## 10. Ordre de construction

| Étape | Contenu | Dépend de | Preuve qu'elle marche |
|---|---|---|---|
| **T17** (inchangée) | Virements non vus, « vu en banque », double « Créer l'opération » | T16 | Tests de `QUI-FAIT-FOI.md` §4 |
| **T23** Facture contre réception | Vue facturé / reçu / commandé par ligne ; avertir ou bloquer selon la société | T17 | Facture de 12 pour 10 reçus : motif exigé |
| **T24** Compte du ST, version courte | Contrat à un modèle, attachement par ligne, « pour qui ? » sur sortie de stock et paiement, avances, 5 %, reste → bon | T23, T18 | L'exemple du §2, au millime ; deux ST ; un reste négatif |
| **T25** Caisse : tickets par lot | Relevé validé → recharge ; avance ouverte par personne | T17, T21 | Recharge = tickets validés ; le transfert n'est jamais un coût |
| **T26** Compte avec le titulaire | Même vue, sens inversé ; encaissement attendu | T24 | Solde lisible chaque mois, sans formule |
| **T27** Attachement et décompte client | M13-4 à M13-6, contrôles du §1 | T24 | Tronçon passé deux fois : refusé |

**Pourquoi cet ordre** : T23 est petite, car les liens existent déjà en base. T24 rend visible la plus grosse somme invisible. Le décompte client vient
après, car il reprend les mêmes quantités. T24 attend le nouveau socle d'écrans (T18) pour ne pas faire les pages deux fois.

Avant T24 : écrire `docs/modules/subcontract/spec.md` depuis le modèle, accepté par le gérant.

Essai de recette, **hors dépôt** : rejouer les 170 bons et les situations des deux ST. Réussi si chaque bon a une origine (réception, pointage,
attachement, avance, caisse) ou une question ouverte, et si le reste de chaque ST s'explique ligne par ligne.

## 11. Questions au gérant

1. Le sable et les engins payés pour un ST : déduits, offerts, ou réglés ailleurs ?
2. Les « 8 % » des décomptes ST : quelle taxe, et le ST donne-t-il une facture ?
3. Jusqu'à quel montant le chef de projet signe-t-il seul ?
4. Le titulaire facture-t-il le sable HT ou TTC ?
5. Les ST ont-ils l'autorisation écrite de l'acheteur public ?

## Sources

- [Trimble Vista — backcharges](https://help.trimble.com/en/vista/vista/costs-and-contracts/subcontract-ledger/sl-management/about-subcontract-backcharges)
- [Oracle JD Edwards — backcharges](https://docs.oracle.com/cd/E26228_01/doc.93/e21945/ch_enter_backcharg.htm) et [progress payments](https://docs.oracle.com/cd/E26228_01/doc.93/e21945/ch_over_prog_pay.htm)
- [Procore — back charges](https://www.procore.com/library/construction-back-charges)
- [Sage Intacct — vendor compliance](https://www-p02.intacct.com/ia/docs/en_US/help_action/Construction/compliance/vendor-compliance-overview.htm)
- [Odoo 19 — bank reconciliation](https://www.odoo.com/documentation/19.0/applications/finance/accounting/bank/reconciliation.html)
- [Codial](https://www.batiweb.com/actualites/publi-redactionnels/codial-gestion-chantier-btp-46471), [EBP Bâtiment](https://www.ebp.com/wp-content/uploads/2022/05/ebp-logiciel-batiment-pro-2024-bd.pdf)
- [Note commune 10/2023](https://jibaya.tn/wp-content/uploads/2024/02/Note-Commune-N%C2%B010.pdf)
- [InFirst, Impôts directs en Tunisie 2026](http://www.infirst.tn/wp-content/uploads/2026/09/InFirst-Impots-directs-en-Tunisie-2026.pdf), p. 230 et 239–240
- [Arrêté du 23/09/2025, article 30 quater](https://www.ccicentre.org.tn/flashinfo2025/article30codedutravail.pdf)
- [Décret 2014-1039](https://legislation-securite.tn/latest-laws/decret-n-2014-1039-du-13-mars-2014-portant-reglementation-des-marches-publics/)
