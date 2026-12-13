# 27 — Flexibilité : chaque entreprise garde sa stratégie

> Source : explications du porteur du projet après lecture du dossier réel (26),
> plus recherche sur le droit tunisien (sources en fin de document).
> Principe : **HYDRA valide les principes, l'entreprise choisit sa façon de travailler.**
> Rien ici n'est encore validé par les patrons : voir les questions en 28.

## 1. Le principe

Le BTP tunisien compte surtout de petites entreprises : 2 ou 3 personnes au bureau,
une personne a plusieurs rôles, chaque patron a sa stratégie avec ses sous-traitants.
Un logiciel qui impose **une seule** façon de travailler sera abandonné (doc 23, C1, C4).

Règles qui en découlent :

| ID | Règle |
|---|---|
| FLX-01 | Une stratégie = **des options (données)**, jamais du code spécifique à un client. |
| FLX-02 | Chaque option a une **valeur par défaut** : l'entreprise qui ne configure rien travaille quand même. |
| FLX-03 | Trois niveaux : **Société** (défauts) → **Projet** → **Contrat** (ST, fournisseur). Le niveau le plus précis gagne. |
| FLX-04 | À la signature, le contrat **gèle une copie** des options. Changer le modèle ne change pas un contrat signé. |
| FLX-05 | Le choix se fait par **modèles prêts** (4 ou 5 cartes), puis « Personnaliser » pour les détails. Jamais un formulaire de 40 champs. |
| FLX-06 | Tous les calculs (montants, retenues, pénalités, échéances) restent **côté serveur** ; l'écran affiche le résultat. |
| FLX-07 | Une personne peut avoir **plusieurs rôles**. Si la même personne demande et valide, HYDRA l'accepte mais l'**enregistre** (« auto-validé »). En mode ISO, l'entreprise peut l'interdire. |
| FLX-08 | **Mode simple / mode ISO** : le mode ISO active en plus les non-conformités, les actions correctives, l'évaluation annuelle des fournisseurs et la maîtrise documentaire. Même données, plus de contrôles. |
| FLX-09 | HYDRA **avertit, ne bloque pas** (sauf règle légale ou de sécurité claire) : l'utilisateur voit le risque et décide, la décision est tracée. |

## 2. Le « −21 % » expliqué

Dans le contrat de sous-traitance lu (26, R8), le prix payé au sous-traitant est :

```
PU sous-traitant = PU HT du marché × (1 − 21 %)
```

Exemple : si le maître d'ouvrage paie 100 DT/ml de conduite posée, le sous-traitant
reçoit 79 DT/ml, et l'entreprise garde 21 DT/ml pour sa marge, ses frais, et ce
qu'elle fournit elle-même (selon le contrat).

Mais les offres réelles du même dossier montrent des prix **négociés ligne par ligne**
(« prix demandé » puis « prix final »), qui ne donnent pas exactement −21 %.
La question pour le patron (28, Q-ST-02) est : **le 21 % est-il une règle fixe,
un plafond, ou seulement un point de départ de la négociation ?**

HYDRA gère les deux : coefficient global **et** prix par ligne. Il montre, pour chaque
ligne, l'écart avec le coefficient (« cette ligne est à −14 %, la règle dit −21 % »).

## 3. Contrat de sous-traitance configurable

Le contrat ST est un ensemble d'options. Une entreprise choisit un modèle, puis ajuste.

### 3.1 Les options

| Option | Valeurs possibles | Défaut proposé |
|---|---|---|
| **Périmètre** | (a) clé en main : le ST gère tout (stock, ouvriers, engins, argent) ; (b) ST + appui : le ST fait le travail, l'entreprise fournit ce qu'il demande (matériaux, engins, logement…) ; (c) pose seule : l'entreprise fournit tous les matériaux | (b) |
| **Prix** | coefficient sur le marché (ex. −21 %) ; prix négocié par ligne ; forfait ; **régie** (pointage hommes et engins × taux) | prix par ligne |
| **Base de paiement** | attachement validé (quantités) ; pointage (régie) ; jalons ; mensuel | attachement |
| **Chaîne de validation** | chef de chantier → conducteur → (option) bureau de contrôle → direction | chef + conducteur |
| **Moment du paiement** | à la validation + N jours ; **payé quand payé** (après encaissement client) ; mensuel à date fixe | à la validation + 30 j |
| **Retenue de garantie** | % ; libération à la réception provisoire ou définitive (souvent ~1 an) ; option **« comme le marché principal »** (copie les règles du maître d'ouvrage) | 10 %, comme le marché |
| **Avance** | aucune ; montant fixe ; % du contrat ; remboursée par % sur chaque situation | aucune |
| **Fournitures de l'entreprise** | liste : matériaux, carburant, engins, logement, repas, transport… Pour chacune : **déduite** de la situation (au coût, ou coût + %) ou **offerte** | déduite au coût |
| **Planning et pénalités** | planning mensuel du ST (% ou quantités par mois) ; pénalité par jour de retard ou par % de retard ; plafond ; « comme le marché » | planning mensuel, alerte seule |
| **Porte documentaire** | attestation CNSS, situation fiscale, assurance, garantie (voir §3.3) | CNSS + fiscal |

### 3.2 Modèles prêts (cartes au choix)

| Modèle | Périmètre | Prix | Paiement | Pour qui |
|---|---|---|---|---|
| **Clé en main** | ST gère tout | par ligne ou −X % | attachement validé, payé quand payé possible | ST solide, gros lot |
| **Travail + appui** | ST + appui | par ligne | attachement validé, déduction des fournitures | cas le plus courant |
| **Régie** | ST + appui | pointage × taux | pointage validé chaque semaine/mois | petits travaux, urgences |
| **Forfait** | au choix | montant global | jalons | tâche bien définie |
| **Comme le marché** | au choix | −X % | mêmes délais, RG et pénalités que le contrat du maître d'ouvrage | « back-to-back » |

### 3.3 Le risque du patron : le ST qui n'avance pas

Exemple donné : une tâche sur 10 mois, 20 % réalisés après 9 mois.
Le seul vrai levier du patron est **l'argent**. HYDRA lui donne ce levier tôt, pas au 9e mois :

1. **Planning ST mensuel** obligatoire dès que l'option pénalités est active (quantités ou % prévus par mois).
2. Chaque attachement validé met à jour **réalisé vs prévu**. Si le cumul réalisé < seuil (ex. 80 % du prévu) : alerte au conducteur et au patron **dès le mois 2**, pas à la fin.
3. Le patron choisit l'action (FLX-09) :
   - lettre de **mise en demeure** générée (module Courrier, FR/AR) ;
   - **retenue complémentaire** sur la prochaine situation, si le contrat le prévoit ;
   - **pénalité** calculée selon le contrat (jours ou %, avec plafond) ;
   - **reprise partielle** : une partie des quantités restantes passe à un autre ST ou en régie ; le contrat initial est réduit (avenant ST).
4. Le paiement n'est possible que sur un **attachement validé** (option : validé aussi par le bureau de contrôle). Le reste dû (RG) n'est libéré qu'à la réception prévue au contrat.

Tout est **par mois** : le ST est payé chaque mois pour ce qu'il a réellement fait et fait valider.

### 3.4 Ce que dit la loi (à faire confirmer par un juriste)

- La **loi n° 2025-9 du 21 mai 2025** a modifié le Code du travail : elle **interdit la sous-traitance de main-d'œuvre** (louer des ouvriers à une autre entreprise). La sous-traitance de **travaux ou prestations ponctuels ou spécialisés** reste possible.
- Selon la presse, un arrêté de septembre 2025 prévoit une **garantie bancaire de 20 %** du contrat déposée par le prestataire. Elle est obligatoire pour les marchés avec les établissements publics. Si le prestataire ne paie pas les salaires et les cotisations sociales dans les **7 jours** après l'échéance, l'entreprise bénéficiaire paie directement et se rembourse sur la garantie. Pour le BTP privé, ce n'est pas obligatoire selon la même source.
- **Risque pour HYDRA** : un contrat « pose seule + paiement au pointage des ouvriers » ressemble à de la main-d'œuvre louée. Quand on choisit cette combinaison, HYDRA affiche un **avertissement** (pas un blocage) : « vérifiez avec votre conseiller que ce contrat est bien une sous-traitance de travaux ».
- Nous n'avons **pas** lu le texte officiel (JORT) : ni les conditions exactes, ni les sanctions, ni une règle propre au BTP. **À valider par un juriste ou l'expert-comptable** avant de coder la porte légale.

### 3.5 Paiement en espèces et travail « au noir »

- HYDRA **enregistre la réalité** : le paiement au ST par virement, chèque, mandat ou espèces. Le ST est responsable de ses ouvriers (selon son contrat).
- HYDRA ne gère **pas** de paie non déclarée et ne propose aucune fonction pour cacher une dépense.
- Espèces au-delà de **5 000 DT** pour un achat de biens ou de services : selon la presse fiscale, **amende fiscale de 20 %** (minimum à vérifier). HYDRA affiche un avertissement avant d'enregistrer, et propose de payer par virement ou chèque.

## 4. Caisse du chef d'équipe (fonds de chantier)

Le besoin : le chef d'équipe ne doit pas attendre le bureau pour une petite pièce,
du carburant ou un accident (hôpital). Le bureau lui confie une somme (exemple : 3 000 DT).

Modèle retenu : **fonds fixe (imprest)**, le système classique des caisses d'avance.

| Règle | Détail |
|---|---|
| CAI-01 | Chaque porteur a **un plafond** (ex. 3 000 DT) fixé par la finance. |
| CAI-02 | Dépense = **photo du reçu + montant + projet + catégorie**, en 3 clics, même hors connexion. |
| CAI-03 | Catégories **urgentes** sans accord préalable : petit matériel, carburant, accident / santé, transport. Au-delà d'un seuil par dépense (ex. 500 DT), l'accord du responsable est demandé (sauf catégorie « urgence santé »). |
| CAI-04 | **Réapprovisionnement** : la finance renvoie exactement le montant justifié et validé, pour revenir au plafond. |
| CAI-05 | Dépense non justifiée après N jours (ex. 7) : rappel, puis alerte à la finance. |
| CAI-06 | Une caisse peut servir **plusieurs projets** ; le projet est obligatoire **sur chaque ligne** (26, R12). |
| CAI-07 | Envoi d'argent par la finance : virement, mandat postal, chèque ; les **frais** (banque, poste) sont proposés automatiquement comme une ligne de dépense. |
| CAI-08 | La finance voit **toutes les caisses** sur un écran : solde, en attente de justification, dernier réapprovisionnement. |

## 5. Achats : du besoin au matériau sur chantier

```
Besoin (chantier ou ST) → Demande de prix (N fournisseurs) → Comparatif → BC
   → Paiement (avance ou après) → Livraison + BL → Entrée en stock
   → Sortie vers chantier / vers ST → Imputation au projet
```

### 5.1 Comparatif fournisseurs multi-critères

| Critère | D'où vient la donnée | Automatique ? |
|---|---|---|
| Prix HT, remises | offre | oui |
| Transport inclus ou non, coût du transport | offre | oui |
| Délai de livraison promis | offre | oui |
| **Respect des délais passés** | dates des BL vs BC | oui, calculé |
| **Livraisons conformes** (quantité, sur/sous-livraison) | BL vs BC | oui, calculé |
| **Réclamations / non-conformités** | réclamations ouvertes sur ce fournisseur | oui, calculé |
| Qualité / matériau agréé par le bureau de contrôle | fiche agrément (26, R20) | oui |
| Conditions de paiement (comptant, 30 j, 60 j) | offre | oui |
| Note libre de l'acheteur | saisie | non |

- Chaque critère a un **poids** réglable par l'entreprise. **Défaut : le prix seul** (ce que font la plupart aujourd'hui).
- Si l'acheteur ne prend pas le moins cher, HYDRA demande **une phrase de justification** (exigée en mode ISO).
- Nombre minimum d'offres (1, 2 ou 3) réglable par montant.

### 5.2 La livraison directe sur chantier et l'entrée « virtuelle » en stock

Les gros matériaux (conduites, ciment, agrégats) vont **directement sur chantier** ;
les petits passent par le dépôt. Le patron veut une **entrée en stock puis une sortie vers le chantier**,
même quand le camion va directement au chantier.

Ce que nous avons trouvé :
- La norme comptable tunisienne **NC 04 (stocks)** encadre l'évaluation des stocks. Nous n'avons **pas** trouvé de texte qui oblige à passer une livraison directe par un stock.
- Mais la pratique a de bonnes raisons :
  1. **Traçabilité** : qui a reçu, quand, quelle quantité (contrôle du BL contre le BC).
  2. **Coût par chantier** : la sortie vers le chantier impute le coût au bon projet.
  3. **Inventaire de fin d'année** : les matériaux achetés mais **pas encore posés** sur chantier sont encore à l'entreprise ; ils doivent figurer dans l'inventaire.
  4. **Matériaux confiés au ST** : la sortie vers un ST permet de les déduire de sa situation (§3.1).

Règle HYDRA :

| ID | Règle |
|---|---|
| STK-01 | Toute réception crée une **entrée en stock**, même livrée sur chantier. |
| STK-02 | Livraison directe = **un seul geste** pour l'utilisateur (« reçu sur chantier »). HYDRA crée lui-même l'entrée dans un **dépôt de chantier** puis la sortie vers le projet (ou la garde en stock chantier si non posé). |
| STK-03 | Chaque chantier a un **dépôt virtuel**. Fin de mois ou fin d'année : inventaire rapide du dépôt chantier (reste non posé). |
| STK-04 | Sortie vers un ST : liée à son contrat ; selon l'option, **déduite** de sa prochaine situation. |
| STK-05 | Écart livré / posé (26, R6) visible par article : livré − posé − reste sur chantier = **écart à expliquer** (casse, vol, erreur). |

À confirmer avec l'expert-comptable de l'entreprise (28, Q-STK-01) : est-ce une obligation
légale, une demande du comptable, ou une habitude de contrôle ?

## 6. Ce que ça change dans le plan

| Module | Ajout |
|---|---|
| M16 Sous-traitance | Contrat = options (§3.1), 5 modèles (§3.2), planning ST mensuel et alerte précoce (§3.3), avertissement légal (§3.4), fournitures déduites, mise en demeure. |
| Caisse | Fonds fixe par porteur, plafond, catégories urgentes, réapprovisionnement, écran finance (§4). |
| Achats | Demande de prix, comparatif pondéré, justification, évaluation fournisseur calculée (§5.1). |
| Stock | Dépôt virtuel par chantier, livraison directe en un geste, inventaire chantier, écart livré/posé (§5.2). |
| Paramètres | Niveaux Société / Projet / Contrat, copie gelée à la signature, mode simple / ISO (§1). |
| Courrier | Modèles FR/AR : mise en demeure ST, demande de prix. |

Décisions proposées (à ajouter au registre après validation des patrons) :

- **D56** Les stratégies sont des options en données, avec défauts, à trois niveaux, gelées à la signature.
- **D57** Le contrat ST est choisi par modèle (5 cartes) puis personnalisé.
- **D58** La caisse chantier est un fonds fixe par porteur.
- **D59** Toute réception passe par une entrée en stock ; la livraison directe utilise un dépôt virtuel de chantier.
- **D60** HYDRA avertit et trace, il ne bloque que sur une règle légale ou de sécurité claire.

## Sources

- Loi n° 2025-9 (contrats de travail, interdiction de la sous-traitance de main-d'œuvre) : [Juridoc](https://juridoc.tn/en/paroles-experts/60/principales-modification-du-code-du-travail-par-la-loi-2025-9-du-21-mai-2025), [Habib Rekik Law Firm](https://rekik-lawfirm.com/reforme-droit-travail-tunisie-cdi-sous-traitance/), [La Presse, tribune](https://www.lapresse.tn/2025/05/12/tribune-de-la-sous-traitance-1ere-partie/)
- Garantie de 20 % et intervention après 7 jours : [La Presse, 6/10/2025](https://www.lapresse.tn/2025/10/06/garantie-bancaire-de-20-un-bouclier-contre-les-impayes-dans-la-sous-traitance/)
- Espèces au-delà de 5 000 DT : [Managers, 26/12/2025](https://managers.tn/2025/12/26/circuler-avec-plus-de-5000-tnd-en-especes-ce-que-la-loi-vous-permet-et-ce-quil-faut-eviter/), [Managers, 2/12/2025](https://managers.tn/2025/12/02/a-partir-de-2026-les-paiements-en-numeraire-superieurs-a-5-000-dinars-seront-possibles/)
- Norme NC 04 (stocks) : [Ministère des Finances, CNC](https://www.finances.gov.tn/fr/conseil-national-de-la-comptabilite-cnc)
- Marchés publics, décret 2014-1039 et révision attendue en 2027 : [Business News, 11/12/2026](https://businessnews.com.tn/2026/12/11/marches-publics-un-nouveau-texte-juridique-attendu-debut-2027/1433358/)
- Critères de choix des fournisseurs en construction : [MDPI Applied Sciences](https://www.mdpi.com/2076-3417/15/14/8027), [Informatica](https://informatica.vu.lt/journal/INFORMATICA/article/1421/read)
- Fonds de caisse et justification des avances : [collectivites-locales.gouv.fr](https://www.collectivites-locales.gouv.fr/node/1163) (régies publiques françaises, utilisé seulement comme modèle de fonds fixe)

Non vérifié : textes officiels du JORT (loi 2025-9, arrêté de septembre 2025, CDPF sur les espèces).
Chaque règle légale ci-dessus doit être confirmée par l'expert-comptable ou un juriste avant d'être codée.
