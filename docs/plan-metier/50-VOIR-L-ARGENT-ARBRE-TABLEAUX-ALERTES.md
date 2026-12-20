# 50 — Voir l'argent : arbre, tableaux de bord, alertes, une seule saisie

Version 0.1 du 20/12/2026. Étude, **rien n'est codé ici**. Décision : D153 (`39` §9.3), approuvée par le gérant le 20/12/2026.
Maquette cliquable, chiffres inventés : `docs/core/maquette/argent.html`. Questions à poser avant de coder : `51`.
Base : l'outil d'analyse de SOC-A (un classeur réel d'environ 11 000 lignes), le code de HYDRA, et une recherche (§11).
Ce document **complète** `FRONT-V2.md` (menu, formulaire unique), `ROLES-ROUTINES.md` (travail par rôle), `44` (achat → banque) et `49` (une seule
chaîne). Il ne les répète pas.

## 0. En bref

1. **Un seul écran nouveau**, « Où va l'argent », dans la place « Argent ». Un arbre qui se lit comme Excel : du total jusqu'à la pièce.
2. **Trois tableaux courts**, pas un grand : la société, un chantier, un compte. Chaque chiffre s'ouvre sur ses lignes.
3. **Une saisie, tout suit.** Une opération validée met à jour le solde, la facture, le tiers, le chantier, l'arbre et la prévision.
4. **Chaque banque a son état** : solde prouvé, écart, jours de marge, date du relevé.
5. **Peu d'alertes**, chacune avec un responsable et une action. Elle disparaît seule quand le problème est réglé.
6. **HYDRA n'affiche pas de « bénéfice » avant d'avoir les décomptes client** (T27). Aujourd'hui il peut dire « encaissé − payé », et c'est différent.

## 1. Ce que l'outil d'analyse nous apprend

Cet outil a prouvé que les données se laissent vérifier. Il montre aussi ce qu'il ne faut pas refaire.

| Constat | Mesure | Leçon pour HYDRA |
|---|---|---|
| Trop de pages | Une trentaine d'entrées de menu, ajoutées version après version | Une idée nouvelle devient un **filtre** ou une **vue**, pas une page |
| Page surchargée | 79 boutons et environ 1 200 mots sur la seule page « Projets › Postes » | Un bouton principal ; le reste dans « Plus » |
| Contrôle après coup | Des milliers de lignes « à vérifier » | Le contrôle doit se faire **à la saisie**, sur une ligne, pas sur 3 000 |
| Même fait écrit plusieurs fois | Caisse centrale, caisse espèces, fiche du sous-traitant, relevé | Une seule écriture, plusieurs lectures (§4) |
| Le débit n'est pas le coût | Une part importante des sorties n'est pas une dépense : transferts, prêts, cautions | Séparer **transfert**, **argent qui reviendra** et **coût** |
| Caisses jamais comptées | Aucun comptage écrit | Un solde sans comptage s'affiche « non prouvé » |
| Catégorie devinée dans le texte | Une quarantaine de mots-clés | La nature se choisit une fois, à la commande (`46`) |

**À garder** : la banque est la vérité ; « comme l'Excel » à côté de « vue expert » ; chaque montant ouvre ses lignes ; rien n'est corrigé tout seul ;
l'explication de chaque différence.

## 2. L'écran « Où va l'argent »

### 2.1 La loi de l'écran
```
Argent au départ + Entrées − Sorties = Argent à la fin = somme des comptes + argent en route
```
Elle est écrite en haut, avec quatre chiffres. Si elle ne tombe pas juste au millime, l'écran le dit, il ne l'arrange pas.

### 2.2 L'arbre
Un **tableau en arbre** : des lignes qui s'ouvrent, des colonnes fixes. Pas un dessin de flèches.

| Colonne | Contenu |
|---|---|
| Nom | Chantier › nature › tiers › opération |
| Montant | TND, trois décimales |
| Part | % du niveau au-dessus, avec une barre |
| Prouvé | % vu en banque, ou avec reçu signé pour les espèces |
| Opérations | Nombre |
| À vérifier | Nombre, cliquable |

- **Trois branches au départ** : « Entrées », « Sorties », « Transferts entre nos comptes ». Les transferts ne s'ajoutent jamais aux sorties.
- Dans « Sorties », **« Dépenses »** (réel) et **« Argent qui doit revenir »** (avance, prêt, caution, retenue) sont deux branches : c'est `money_kind`.
- **Quatre lectures prêtes**, un clic : par chantier, par tiers, par compte, par période (semaine ou mois). Pas de constructeur libre au début.
- Dernier niveau : l'opération, qui s'ouvre dans le **panneau** avec son bon, sa facture, sa ligne de banque.
- « Comme Excel » montre **les mêmes lignes à plat** : filtre par colonne, total des lignes filtrées, « Exporter Excel ». Le même filtre, le même total.

### 2.3 Suivre un paiement
Depuis toute opération : une bande de gauche à droite.
```
Banque BQ-1 ──► Caisse bureau ──► Caisse chantier PRJ-B ──► Ticket « carburant »
  prouvé          reçu signé          reçu confirmé             photo
```
**Limite à dire à l'écran.** Dans une caisse, l'argent se mélange : on ne peut pas savoir quel billet a payé quoi. HYDRA montre ce qui est entré, ce
qui est sorti et ce qui reste. Il trace un lien seulement s'il existe : même facture, même transfert, même demande. Il n'invente pas de chemin.

### 2.4 Pourquoi pas un diagramme de Sankey
Il est beau pour cinq étapes, illisible avec quarante tiers, et il ne supporte pas les allers-retours entre comptes. Une étude de 2026 le trouve plus
simple qu'un tableau pour suivre des liens, mais avec trois experts et sur des paramètres d'ingénieur, pas de l'argent. Décision : arbre d'abord ;
un petit diagramme, à cinq étapes au plus, seulement si le patron le demande après le mois d'essai.

## 3. Trois tableaux de bord

Règle commune : six chiffres au plus, la date de chaque chiffre, un clic pour les lignes, aucun camembert, aucune jauge.

### 3.1 La société (accueil du gérant)
| Bloc | Contenu | Existe dans HYDRA ? |
|---|---|---|
| Ce qui demande votre décision | 5 lignes au plus, la plus grosse somme d'abord | En partie (« Mes actions ») |
| Argent disponible | Banques, caisses, en route, avec la date du relevé | Oui, à réunir |
| On nous doit / nous devons | Décomptes client non payés ; factures à payer, en retard | À payer : oui. Client : **non** (T27) |
| Les 13 semaines | Solde prévu le plus bas, et quand | **Non** |
| Chantiers | Une ligne par chantier (§3.2) | En partie |

### 3.2 Un chantier
| Chiffre | Définition exacte | Quand |
|---|---|---|
| Marché | Montant signé + avenants | Champ existant, à remplir |
| Engagé | Commandes confirmées + dépenses sans commande | Existe (V1.7) |
| Coût | Factures validées HT + dépenses directes | Existe (V1.7) |
| Payé | Sorties validées | Existe |
| Encaissé | Entrées du client | Existe |
| **Encaissé − payé** | Le chantier vit-il de son argent ? | Possible tout de suite |
| Facturé au client | Décomptes | T27 |
| **Marge à ce jour** | Travaux réalisés × prix du marché − coût | T27 |
| **Marge prévue à la fin** | Marché − (coût + reste à dépenser estimé) | Après T27, estimation du chef de projet chaque mois |

**Piège** : un chantier peut avoir beaucoup d'argent et perdre (avance du client), ou gagner et manquer d'argent (client en retard). Afficher
« bénéfice » à la place de « encaissé − payé » ferait prendre de mauvaises décisions. Autre piège : le coût est **HT**, l'argent est **TTC** ; on
ne les soustrait pas.

### 3.3 Un compte : l'état de chaque banque et de chaque caisse
| Indicateur | Calcul | Vert | Orange | Rouge |
|---|---|---|---|---|
| Solde prouvé | Dernier relevé, avec sa date | ≤ 7 jours | 8 à 15 jours | > 15 jours ou jamais |
| Écart HYDRA / banque | Solde HYDRA − solde du relevé − opérations non vues | 0,000 | expliqué en partie | non expliqué |
| Non vu en banque | Payé dans HYDRA, absent du relevé | aucun | < 5 jours ouvrés | plus |
| Solde prévu le plus bas | Sur 13 semaines | au-dessus du minimum | proche | sous le minimum |
| Minimum du compte | Fixé par le gérant | — | — | — |
| Caisse : dernier comptage | Date et écart | ≤ 7 jours, écart 0 | 8 à 30 jours | jamais, ou écart |

Les seuils sont des **réglages par société**. Les valeurs ci-dessus sont des propositions, pas des normes. Couleur toujours avec icône et mot.

### 3.4 La prévision à 13 semaines
Argent d'aujourd'hui + encaissements attendus − sorties prévues, semaine par semaine. Sources : factures et leur échéance, salaires, traites et
chèques émis, impôts et CNSS (calendrier), puis décomptes client quand ils existent.
Un encaissement d'un client public n'est **pas** placé à sa date contractuelle mais à la date prévue par une personne, avec le délai réel des
décomptes précédents à côté. Relue chaque semaine ; le réel remplace le prévu. Sans dates d'échéance saisies, la prévision ment : voir `51` F-07.

## 4. Une seule saisie, tout suit

« mva » dans la demande est compris comme **« mouvement »**. Si c'est la TVA : elle suit la facture, jamais le mouvement.

| La personne saisit | HYDRA fait seul | Reste à une personne |
|---|---|---|
| Une facture | Doublon, échéance, coût du lot, « à payer », prévision | Valider |
| Un paiement | Bon numéroté, circuit d'accord, solde, reste de la facture, tiers, arbre, prévision | Accorder |
| Un transfert | Sortie de l'un, « en route », entrée chez l'autre | Le porteur confirme |
| Un relevé de banque | Rapprochement, « vu en banque », écart, frais reconnus | Confirmer les cas douteux |
| Une photo de ticket | Brouillon dans la caisse du porteur | Vérifier par lot (T25) |
| Un comptage | Écart, alerte | Décider l'écart |

Règle : **un écran ne garde jamais un total**. Tous lisent la même vue SQL. Ce qui n'est pas automatique, exprès : la preuve, l'accord, le doute.

## 5. Les alertes

Trop d'alertes apprennent à ne plus les lire. Donc : cinq au plus sur l'accueil, regroupées (« 4 tickets sans photo », pas quatre lignes), une personne
responsable, une action. Pas d'e-mail, sauf le rouge du gérant une fois par jour.

| # | Alerte | Pour | Action | Niveau |
|---|---|---|---|---|
| A1 | Compte sous son minimum, aujourd'hui ou dans la prévision | Gérant, finance | Décaler, relancer, virer | Rouge |
| A2 | Écart de banque non expliqué | Finance | Rapprocher | Rouge |
| A3 | Paiement non vu en banque après 5 jours ouvrés | Finance | Vérifier l'ordre | Orange |
| A4 | Argent en route depuis plus de 2 jours | Porteur, puis finance | Confirmer | Orange |
| A5 | Caisse négative sur le papier | Finance | Trouver l'entrée oubliée | Rouge |
| A6 | Caisse non comptée | Porteur | Compter | Orange |
| A7 | Espèces : une facture atteint 5 000 DT TTC, en une ou plusieurs fois | Finance, **avant** l'envoi | Changer de moyen | Rouge |
| A8 | Facture en retard, ou due cette semaine | Finance | Payer | Orange |
| A9 | Sans pièce depuis plus de 7 jours | Porteur | Photo | Orange |
| A10 | Avance ouverte trop ancienne ou trop grosse | Finance | Justifier | Orange |
| A11 | Relevé de banque trop vieux | Finance | Importer | Orange |
| A12 | Chantier : payé plus qu'encaissé, au-delà d'une limite | Gérant, chef de projet | Voir le chantier | Orange |
| A13 | Déclaration ou cotisation dans 7 jours | Finance | Préparer | Orange |

Une alerte peut être **reportée** avec une date et un motif ; elle n'est pas supprimée. Ce qui vient de T17 (non vu en banque, double saisie) reste dans T17.

## 6. Le travail, jour par jour

Complète `ROLES-ROUTINES.md`. Les durées sont des **objectifs** à mesurer, pas des constats.

| Rythme | Gérant | Finance, caisse | Chef de projet, chantier | Comptable |
|---|---|---|---|---|
| **Jour** | 5 min : décisions, argent disponible | Saisir, payer, joindre ; relevé si disponible | Photo des BL et tickets, pointage | — |
| **Semaine** | 15 min : liste à payer, 13 semaines, un chantier | Importer les relevés, compter une caisse, relancer les pièces | Dépensé et engagé ; besoins à venir | — |
| **Mois** | 30 min : valider le mois, chaque chantier | Fermer : transit à 0, banque expliquée, pièces | Attachement, reste à dépenser | Déclaration mensuelle, retenues |
| **Trimestre** | Revoir marges et sous-traitants | Soldes confirmés par écrit avec chaque tiers | Avenants, révision de prix | CNSS ; acompte provisionnel s'il est dû |
| **Semestre** | Seuils, droits, cautions à libérer | Registre des prêts, cautions, retenues | Garanties | Situation provisoire |
| **Année** | Bilan par chantier, décisions | Inventaire, dossier complet | Réceptions, retenues à réclamer | États financiers, déclarations annuelles |

**Où le temps part aujourd'hui** (constats de SOC-A, confirmés par la recherche) : recopier la même dépense ; chercher la pièce ; rapprocher à la fin ; répondre
à « combien il reste ? » ; refaire les totaux. Des enquêtes d'éditeurs donnent 20 à 50 heures par mois pour rapprocher l'argent, et placent
« courir après l'information » en tête des difficultés de clôture. Ces enquêtes portent sur d'autres pays et sont faites par des vendeurs : HYDRA
doit **mesurer** chez ses clients (`51`, partie F).

## 7. Aider le patron à comprendre vite

1. **Une phrase avant les chiffres** : « Argent disponible 412 000. Point bas prévu : semaine 6, sous le minimum de BQ-2. » Phrase construite par des
   règles, pas par une intelligence artificielle : elle doit toujours être juste.
2. **Du grand au détail** : phrase → six chiffres → arbre → opération → photo. Cinq niveaux, un clic par niveau, un chemin de retour.
3. **Comparer** : chaque chiffre avec le mois précédent. Un chiffre seul ne dit rien.
4. **Le récap du lundi** : une page PDF, même forme chaque semaine : argent, 13 semaines, à payer, chantiers, trois décisions. Il se lit sur un téléphone
   et s'imprime. L'envoi automatique par message attend une décision sur la confidentialité.
5. **Dire ce qu'on ne sait pas** : « relevé de BQ-2 vieux de 19 jours » vaut mieux qu'un faux solde.

## 8. Comment les autres font

| Outil ou source | Ce qui est utile | Repris |
|---|---|---|
| Fédération française du bâtiment | Trésorerie nette, factures impayées, délai de paiement, écarts de coût par chantier ; revue mensuelle ; chaque chiffre relié à sa source ; choisir peu d'indicateurs | §3 |
| Deltek, JMCO | Prévision glissante à 90 jours ou 13 semaines, relue chaque semaine ; marge suivie par chantier pendant le chantier | §3.4 |
| Agicap | Plusieurs banques réunies, prévision à 13 semaines | §3.3, §3.4 |
| Procore | Coût engagé et prévision reliés au budget ; tableaux pour la direction | §3.2 |
| Graneet, EBP, Winbat | Dépenses et facturation comparées par chantier | §3.2 |
| Odoo | Rapprochement proposé puis confirmé | `49` §8 |

Les pages des éditeurs sont de la publicité : elles disent ce qui est promis, pas ce qui marche. Aucune ne traite le cas fréquent chez nous :
**beaucoup d'espèces, plusieurs caisses, un partenaire qui paie à notre place**. C'est là que HYDRA peut être meilleur.

## 9. Architecture

### 9.1 Données : aucune deuxième vérité
| Élément | Choix |
|---|---|
| Vue `money_flow` | Une ligne par opération validée, en route ou contre-passée, avec sens, chantier, nature, tiers, compte, mois, `money_kind`, état de preuve. Construite sur `cash_movement`, `cash_pot_leg`, `bank_line`, `payment_voucher_state` |
| Chantier et nature | Ceux de la facture payée, sinon ceux de l'opération. **Une opération partagée** (plusieurs factures ou lots) est découpée ; le reste des millimes va à la plus grosse part, la somme reste exacte |
| Droits | `hydra_sees_money` sur chaque ligne. Un chef de projet voit l'arbre de ses chantiers, jamais le solde des banques |
| Réglages | Table `money_alert_setting` : société, compte ou chantier, code, seuil. Report d'une alerte : `money_alert_snooze` |
| Alertes | **Calculées**, pas stockées : réglé = disparu. Pas de tâche qui oublie de s'éteindre |
| Prévision | Calculée ; seules les lignes ajoutées à la main sont stockées (`cash_forecast_item`) |

### 9.2 API (proposée), paquet `tn.hydra.cash.insight`
- `GET /api/cash/insight/tree?view=PROJECT|PARTY|ACCOUNT|PERIOD&path=…&from&to` : **un niveau à la fois**, 50 lignes puis « Voir plus », total du niveau.
- `GET /api/cash/insight/lines` et `/export` : les lignes du nœud, mêmes filtres, même total.
- `GET /api/cash/insight/accounts`, `/summary`, `/alerts`, `/forecast`, `GET /api/cash/movements/{id}/path`.
- `view` est une liste fermée côté serveur. Aucun nom de colonne ne vient du navigateur.
- Toutes ces routes **lisent**. Aucune écriture d'argent nouvelle.

### 9.3 Vitesse
Regrouper en SQL, jamais dans le navigateur. Index `(org_id, movement_date)` et `(org_id, project_id, movement_date)` à vérifier avec `explain`. Objectif : 300 ms
pour 50 000 opérations. Pas de table de totaux tant que la mesure ne le demande pas : un total stocké est une deuxième vérité.

### 9.4 Écran
Composants de `FRONT-V2` : `hydra-page`, `hydra-grid`, `hydra-panel`, `hydra-money`, `hydra-status`. Un seul composant nouveau : `hydra-tree-grid` (clavier : flèches
pour ouvrir et fermer ; sur téléphone : nom et montant seulement). L'adresse garde le filtre et le chemin ouvert : un lien envoyé montre la même vue.

### 9.5 Preuves
| Test | Attendu |
|---|---|
| Loi de l'écran | Départ + entrées − sorties = somme de `cash_pot_leg` + en route, au millime |
| Quatre lectures | Même total par chantier, tiers, compte et période |
| Arbre = lignes = export | Même somme pour le même filtre |
| Transfert, prêt, contre-passation | Aucun des trois n'est un coût |
| Paiement de trois factures de deux chantiers | Découpé, somme exacte |
| Droits | Chef de projet : ses chantiers seulement ; autre société : rien |
| Alerte réglée | Disparaît sans action |

## 10. Ordre de construction

| Étape | Contenu | Après |
|---|---|---|
| **T28** | Arbre, lignes, export, quatre lectures, bande « suivre un paiement » | T17, T18 |
| **T29** | État des banques et caisses, alertes A1 à A11, réglages | T17, T19, T28 |
| **T30** | Tableau de la société, tableau du chantier (sans marge), récap du lundi en PDF | T28, T29 |
| **T31** | Prévision à 13 semaines, échéances fiscales, A1 sur la prévision, A13 | T30, dates d'échéance remplies |
| plus tard | Marge à ce jour et à la fin | T27 |

T28 d'abord : les tableaux et les alertes ne sont que des résumés de l'arbre. Avant de coder, au moins un patron et une personne de finance
répondent à `51`, et essaient la maquette sur les trois tâches de `51` partie F.

**Ce que je déconseille** : reprendre toutes les pages de l'outil d'analyse ; un tableau de bord que chacun construit ; l'envoi d'alertes par téléphone avant
d'avoir réglé les seuils ; une comptabilité complète dans HYDRA (le comptable garde la sienne, HYDRA lui prépare le dossier).

## 11. Sources

- [FFB — tableau de bord de l'entreprise](https://www.ffbatiment.fr/gestion-entreprise/comptabilite-banque-assurances/tresorerie-comptabilite/dossier/pilotage-entreprise-tableau-bord) (lue)
- [Deltek — contractor financial checkup](https://www.deltek.com/resources/articles/contractor-financial-checkup/) (lue)
- [JMCO — 13-week cash flow forecast](https://www.jmco.com/articles/real-estate/why-real-estate-and-construction-owners-need-a-13-week-cash-flow-forecast/) (lue)
- [Ledge — month-end close benchmarks 2025](https://ledge.co/content/month-end-close-benchmarks-for-2025), [Vena — month-end close survey](https://www.venasolutions.com/blog/month-end-close-benchmarks-survey) (enquêtes d'éditeurs, résumé seulement)
- [FMI et PlanGrid, 2018 — temps perdu à chercher l'information](https://www.autodesk.com/blogs/construction/construction-disconnected-fmi-report/) (déclaratif, États-Unis)
- [Tables ou Sankey, arXiv 2026](https://arxiv.org/abs/2601.10232), [Storytelling with Data — limites du Sankey](https://www.storytellingwithdata.com/blog/what-is-a-sankey-diagram)
- [Domo — trop d'alertes](https://www.domo.com/learn/article/operational-vs-executive-dashboards)
- [Agicap — gestion de trésorerie](https://agicap.com/fr/produits/gestion-de-tresorerie/), [Procore — financial management](https://www.procore.com/financial-management), [Digitiz — marge et trésorerie](https://digitiz.fr/rentabilite-btp-suivi-comptable/)
- Échéances : [septembre 2026](https://www.tunisienumerique.com/fiscalite-cinq-echeances-cles-a-retenir-en-septembre-2026/), [CNSS, 3e trimestre 2024](https://www.leconomistemaghrebin.com/2024/10/11/cnss/). Les dates exactes changent : **réglages**, à confirmer avec le comptable
