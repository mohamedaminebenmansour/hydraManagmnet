# 31 — Argent en espèces, erreurs corrigées, rien n'est effacé, personne n'est accusé

> Le grand livre (comptes, opérations équilibrées, contre-passation, trois soldes, caisse en fonds fixe,
> comptage à l'aveugle, transit, invariants) est **déjà** décidé dans `15-NOYAU-ARGENT.md`.
> Rien n'est supprimé : déjà `04` BR-X-02 et `22` DB-05.
> Ce document ajoute : comment une banque traite une erreur, la journée d'espèces, le registre des
> erreurs avec le temps de correction, la culture « juste » (sans accusation), et la durée de conservation.

## 1. Comment une banque enregistre et corrige

| Principe bancaire | Ce que ça veut dire | Dans HYDRA |
|---|---|---|
| Un mouvement enregistré **ne change plus** | La banque n'efface jamais une ligne ; le relevé est la vérité du passé | 15 §4.2 : opération validée jamais modifiée |
| Correction par **contre-passation** | On annule toute la ligne fausse par une ligne inverse, puis on passe la bonne. Trace la plus claire | Méthode par défaut (D03) |
| Correction par **ajustement** | Une seule ligne pour la différence (ex. 10 TND de trop) | AJOUTER : permise seulement pour un écart ≤ seuil (ex. 20 TND), avec motif ; au-delà, contre-passation |
| **Compte d'attente** | Un mouvement qu'on ne sait pas encore expliquer va dans un compte « à identifier », jamais dans une catégorie au hasard | AJOUTER : compte `ATTENTE` par société ; chaque ligne a un **délai** (ex. 7 jours) et un responsable ; le compte doit revenir à zéro à la clôture du mois |
| **Saisie / validation par deux personnes** (maker-checker) | Celui qui saisit ne valide pas | 15 : BR-X-07 ; petite société : auto-validation permise mais **marquée** (27 FLX-07) |
| **Fin de journée** | Chaque soir la banque vérifie que tout est équilibré et que les comptes d'attente sont traités | AJOUTER : clôture de journée des caisses (§2) et contrôle nocturne des invariants (15 §11) |
| Rapprochement | Le relevé de la banque fait foi ; chaque différence a un nom | 15 §7 et I6 |

## 2. La journée d'espèces sur chantier

Les espèces circulent tous les jours ; le risque est la perte silencieuse : un bon oublié, une somme
remise sans trace, une erreur de rendu de monnaie.

| ID | Règle |
|---|---|
| ESP-01 | Toute remise d'espèces entre deux personnes = **deux gestes** : l'un envoie, l'autre confirme sur son téléphone (photo de la décharge ou code). Entre les deux, l'argent est « en transit » (15 §6.2). |
| ESP-02 | **Arrêté du soir** (optionnel par caisse, conseillé pour les caisses actives) : le porteur compte **sans voir le solde attendu** (comptage à l'aveugle), tape le total, HYDRA calcule l'écart. 30 secondes. |
| ESP-03 | Tout écart, même 1 TND, est **noté** (registre des écarts par porteur et par date). Les petits écarts ne bloquent rien ; c'est la **répétition** qui est signalée (même porteur, même jour de la semaine). |
| ESP-04 | Écarts en trop et en moins sont suivis tous les deux. Un écart n'est jamais « corrigé » en changeant une dépense : il va dans un compte « écarts de caisse », décidé par le gérant (15 §6.2.5). |
| ESP-05 | Paliers (réglables) : ≤ 5 TND noté ; 5–50 TND explication du porteur ; > 50 TND P1 au porteur, à la finance et au patron (30 §2). |
| ESP-06 | Pièce perdue : le porteur crée une **attestation sur l'honneur** (voix + photo du lieu) ; elle reste visible comme pièce de niveau faible (15 §7.2). |
| ESP-07 | Une saisie terrain n'est jamais perdue (MOBILE-APP SYN-01..07) : si l'argent est sorti, la ligne existe, même sans réseau. |

## 3. Rien n'est effacé

| ID | Règle |
|---|---|
| VER-01 | Aucun bouton « Supprimer » sur une donnée enregistrée. Un brouillon jamais envoyé peut être **abandonné** (archivé, visible dans « Abandonnés »). |
| VER-02 | Modifier = créer une **nouvelle version** ; l'ancienne reste lisible (qui, quand, quoi, pourquoi). Pour l'argent validé : contre-passation (§1). |
| VER-03 | Chaque modification d'une donnée validée demande un **motif** (liste courte + texte ou voix). |
| VER-04 | **Durée de conservation** : CHANGER l'idée « au moins jusqu'à la fin du projet ». La loi tunisienne sur le système comptable des entreprises (loi n° 96-112) impose de garder livres, états et pièces justificatives **au moins 10 ans** à partir de la clôture de l'exercice (à confirmer par l'expert-comptable). HYDRA garde donc tout **10 ans après la clôture**, et plus pour un projet sous garantie ou en litige. |
| VER-05 | À la fin du projet : le projet passe en **lecture seule**, puis en archive (24, DOC-..) ; export complet possible (PDF + Excel + fichiers) pour la société. |
| VER-06 | La seule vraie suppression autorisée : une demande légale sur une **donnée personnelle** (ex. CIN d'un ouvrier parti) après la durée légale, faite par le propriétaire, tracée. |
| VER-07 | Techniquement : tables en ajout seul (22 DB-05), sauvegardes **restaurées au moins une fois** (29), journal d'audit séparé que personne dans la société ne peut modifier. |

## 4. Les erreurs deviennent des données, pas des coupables

Ce que le porteur du projet voit tous les jours : quand quelque chose se passe mal, on cherche un coupable,
l'information se cache, et l'erreur revient. L'aviation l'a compris depuis les années 1970 : la « culture
juste » cherche **les circonstances** de l'erreur plutôt que la personne, et la raison principale pour ne
pas signaler une erreur est la peur des conséquences. HYDRA applique ce principe.

### 4.1 Le registre des écarts et erreurs

Chaque écart (caisse, livraison, quantité, document, paiement) devient une fiche :

| Champ | Exemple |
|---|---|
| Quoi | « 4 tubes Ø200 manquants à la livraison » |
| Où / objet lié | BL n°…, tronçon T3 |
| **Détecté** par / quand | magasinier, 12/03 09:10 (ou : contrôle automatique) |
| **Pris en charge** par / quand | conducteur, 12/03 09:40 |
| **Corrigé** quand / comment | 13/03, avoir fournisseur |
| **Cause** (choix court) | information manquante · double saisie · outil · délai · fournisseur · calcul · inconnu |
| Montant en jeu | 1 280 TND |
| Ce qu'on change pour que ça ne revienne pas | « BL photo obligatoire avant déchargement » |

Mesures calculées automatiquement : **temps pour détecter**, **temps pour prendre en charge**,
**temps pour corriger**, montant en jeu, causes les plus fréquentes par mois.

### 4.2 Règles « sans accusation »

| ID | Règle |
|---|---|
| JUS-01 | Le registre montre les **faits et le temps**, pas un « responsable de l'erreur ». La cause est une **circonstance** (manque d'information, outil, délai), pas un nom. |
| JUS-02 | Signaler sa propre erreur vite est **valorisé** : le tableau montre « erreurs signalées par soi-même » comme un bon indicateur, jamais comme un mauvais point. |
| JUS-03 | Les statistiques par personne ne sont visibles que par la personne elle-même et par le gérant ; pas de classement public. |
| JUS-04 | La différence entre erreur et faute volontaire (vol, fraude) reste une **décision humaine** du gérant, hors du registre, avec ses propres preuves. HYDRA garde les faits ; il ne juge pas. |
| JUS-05 | La preuve protège tout le monde : « j'ai envoyé la photo à 9 h 10 » se voit (heure téléphone + heure serveur, 29 OFF-06 ; qui a été prévenu, 30 NOT-08). Celui qui a bien fait son travail peut le montrer. |
| JUS-06 | Chaque mois, les 3 causes les plus fréquentes donnent **une action d'amélioration** (une règle, un contrôle, une formation). C'est le lien avec la logique ISO (actions correctives). |

### 4.3 Où se voit le « temps pour corriger »

- Sur chaque fiche : une barre de temps (détecté → pris en charge → corrigé).
- Tableau du gérant : nombre d'écarts ouverts, âge du plus ancien, temps moyen de correction ce mois vs mois précédent.
- Sur la carte (29) : couche « écarts » par tronçon.

## 5. Étapes

| Étape | Contenu | Dépend de |
|---|---|---|
| E1 | Journal d'audit commun (qui, quand, avant / après, motif) + suppression interdite par la base | socle |
| E2 | Versions et motifs sur les données validées (VER-02, VER-03) | E1 |
| E3 | Compte d'attente avec délai, ajustement ≤ seuil (§1) | grand livre (15 A1) |
| E4 | Arrêté du soir et registre des écarts de caisse (ESP-02..05) | caisse (15 §6) |
| E5 | Registre des écarts et erreurs + mesures de temps (§4) | E1 |
| E6 | Règles de conservation, lecture seule et export de fin de projet (VER-04..06) | archive (24) |

## 6. Décisions proposées

- **D73** Correction par contre-passation ; ajustement seulement pour un petit écart, avec motif.
- **D74** Compte d'attente avec délai ; il doit être vide à la clôture du mois.
- **D75** Conservation 10 ans après la clôture de l'exercice (à confirmer), pas « jusqu'à la fin du projet ».
- **D76** Registre des écarts et erreurs avec temps de détection, de prise en charge et de correction ; causes = circonstances, pas des noms.
- **D77** Arrêté du soir à l'aveugle, optionnel par caisse.

## 7. Questions (à ajouter à 28)

- Votre expert-comptable confirme-t-il la conservation 10 ans, et sous quelle forme (papier, scan) ?
- Quel écart de caisse est « normal » pour vous ? À partir de quel montant voulez-vous être prévenu ?
- Accepteriez-vous un arrêté du soir de 30 secondes pour les caisses actives ?

## Sources

- Contre-passation, ajustement, compte d'attente, fin de journée : [Oracle, erreurs bancaires](https://docs.oracle.com/cd/A60725_05/html/comnls/us/ce/bnkerror.htm) ; [Oracle FLEXCUBE, fin de journée](https://docs.oracle.com/cd/E80148_01/PDF/Core/AEOD.pdf) ; [Oracle, compte d'attente de contre-passation](https://docs.oracle.com/en/industries/financial-services/banking-corporate-lending/14.7.1.0.0/clbil/reversal_suspense_gl.html) ; [ACCA, compte d'attente](https://open-exam-prep.com/study-guides/acca-fa/ch5/bank-reconciliations-suspense)
- Espèces : [Beancount, rapprochement quotidien](https://beancount.io/blog/2026/10/12/daily-sales-reconciliation-cash-heavy-business-pos-till-bank-deposit-guide) ; [Shopify, équilibrer la caisse](https://www.shopify.com/blog/balancing-a-cash-drawer) ; [Université d'Utah, contrôle des espèces](https://fbs.admin.utah.edu/download/income/CashControlandDepositProcedures.pdf)
- Culture juste : [Just culture (Wikipedia)](https://en.wikipedia.com/wiki/Just_culture) ; [AHRQ PSNet, ce que la santé peut apprendre de l'aviation](https://psnet.ahrq.gov/perspective/errors-and-near-misses-what-health-care-could-learn-aviation) ; [SKYbrary](https://skybrary.aero/articles/need-just-culture-healthcare)
- Conservation : [Loi n° 96-112 (CMF)](https://www.cmf.tn/sites/default/files/pdfs/reglementation/textes-reference/loi_96-112_301296_fr.pdf) ; [Tunisie Numérique, conservation des documents comptables](https://www.tunisienumerique.com/conservation-des-documents-comptables-quelles-obligations-pour-lentreprise-tunisienne/)
