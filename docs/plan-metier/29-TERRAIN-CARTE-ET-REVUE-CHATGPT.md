# 29 — Application chantier, mémoire sur la carte, et revue des échanges ChatGPT

> Complète `docs/product/PROJECT-MAP.md` (carte, couches, fiche du lieu) et
> `25-PAGES.md` §H (écrans terrain T1–T7). Ne les remplace pas.
> Source : demandes du porteur du projet (12/2026) et lecture de 9 conversations
> ChatGPT partagées (une dixième n'a pas pu être chargée). Société pilote : SOC-A.
> Verdicts : **GARDER**, **CHANGER**, **AJOUTER**, **REPORTER**, **VALIDER D'ABORD**.

## 1. Standard d'abord, adaptation ensuite

| ID | Règle |
|---|---|
| STD-01 | Sans aucun réglage, HYDRA fonctionne comme une entreprise organisée « type ISO » : validation, traçabilité, documents classés, rôles séparés quand c'est possible. |
| STD-02 | L'entreprise peut adapter : qui valide, combien d'étapes, délais, seuils, modes de prix, formulaires (voir 27, FLX-01..09). |
| STD-03 | **Jamais réglable** : montants justes (règles argent de 15/19), historique de qui a fait quoi, isolation entre sociétés, sauvegardes. Ce sont les décisions irréversibles. |
| STD-04 | Chaque adaptation est visible dans un écran « Nos règles » : la société voit en quoi elle s'écarte du standard. |

## 2. Application chantier : voix, photo, GPS, hors ligne

Objectif : **remplacer WhatsApp sur le chantier**. Si signaler un problème prend plus de temps
qu'un message WhatsApp, l'application est abandonnée (23, C3).

### 2.1 Ce qui marche hors ligne (et seulement ça)

| Action | Hors ligne | Pourquoi |
|---|---|---|
| Signalement (photo + voix + position) | oui | c'est le geste WhatsApp à remplacer |
| Pointage hommes / engins | oui | quotidien, souvent sans réseau |
| Quantité réalisée du jour | oui | alimente l'avancement |
| Réception de livraison (photo du BL) | oui | le camion n'attend pas le réseau |
| Dépense de caisse (photo du reçu) | oui | 27, CAI-02 |
| Consulter la carte de sa zone, ses ordres, ses problèmes ouverts | oui (lecture) | paquet hors ligne §2.4 |
| Argent, contrats, validations, décomptes | **non** | décisions au bureau, en ligne |

### 2.2 Règles techniques

| ID | Règle | Raison |
|---|---|---|
| OFF-01 | Chaque saisie terrain reçoit une **clé unique créée sur le téléphone**. Le serveur ignore un deuxième envoi avec la même clé. | Réseau faible = renvois ; jamais de doublon (22, DB). |
| OFF-02 | Les saisies terrain sont **ajoutées, jamais modifiées** hors ligne. Une correction = une nouvelle saisie liée à la première. | Rien à fusionner, donc pas de conflit. |
| OFF-03 | File d'attente visible : « 3 éléments en attente » + bouton **« Envoyer maintenant »**. | Synchro manuelle demandée ; l'utilisateur voit que rien n'est perdu. |
| OFF-04 | Synchro automatique à l'ouverture de l'application et au retour du réseau. Sur Android, aussi en arrière-plan. Sur iPhone, une application web (PWA) **ne peut pas** synchroniser en arrière-plan (Safari n'a pas Background Sync). | Ne pas promettre ce que la technique ne permet pas. |
| OFF-05 | Le texte et la position partent tout de suite ; photos et audio peuvent attendre le WiFi (réglage). Photos compressées sur le téléphone. | Coût des données mobiles. |
| OFF-06 | Chaque saisie garde **deux heures** : heure de l'événement (téléphone) et heure de réception (serveur). | Preuve honnête, sans accuser à tort. |
| OFF-07 | Après chaque envoi, l'élément passe de « en attente » à « reçu » (coche verte). | Confiance : on sait que le bureau a reçu. |

### 2.3 Voix et GPS

| ID | Règle | Raison |
|---|---|---|
| VOX-01 | L'**audio original** est la pièce de référence. La transcription est un aide-lecture optionnel, jamais le texte officiel. | Le darija mélangé au français est mal transcrit par les outils actuels. |
| VOX-02 | Une instruction technique issue d'un vocal devient officielle seulement quand une personne autorisée la confirme (ordre, validation). | Pas de décision prise par une transcription. |
| GPS-01 | La position est **accrochée** au tronçon ou nœud le plus proche, avec la précision affichée (± m). L'utilisateur peut déplacer le point. | Un téléphone fait 3 à 10 m, plus en tranchée. |
| GPS-02 | Sans GPS, choisir le tronçon sur la liste ou la carte. Jamais bloquer l'envoi. | Le signalement compte plus que la coordonnée. |

### 2.4 Paquet carte hors ligne

- L'utilisateur (ou le conducteur pour son équipe) choisit une **zone** ; HYDRA prépare un paquet : fond de carte de la zone, tronçons et nœuds, ordres et problèmes ouverts, documents essentiels choisis.
- Téléchargement **une fois, en WiFi**, mise à jour automatique quand le réseau revient.
- Fond de carte : **nos propres tuiles** ou fichiers vectoriels de la zone. Les serveurs publics d'OpenStreetMap interdisent le téléchargement en masse pour usage hors ligne.
- Données financières : seulement ce que le rôle doit voir (ex. caisse du chef), rien d'autre.

## 3. La carte comme mémoire de l'entreprise : ajouts

PROJECT-MAP.md a déjà : couches, fiche du lieu, curseur du temps, filtres, export.
Ce qu'on ajoute :

| ID | Ajout | Verdict |
|---|---|---|
| MAP-01 | **Ordre depuis la carte** : le patron ou le conducteur sélectionne un tronçon → « Ordre » (travail, ST, dates, matériaux, consignes, condition d'acceptation). Le ST le reçoit sur son téléphone et répond avec photos, pointage, quantité. | AJOUTER |
| MAP-02 | **Demande de preuve** : depuis un nœud, demander « envoie une photo de ce point » à une personne ; la réponse arrive sur le nœud. | AJOUTER |
| MAP-03 | **Réserve du bureau de contrôle** : enregistrée sur place (voix + photo + position) ; n'importe quel ouvrier autorisé la retrouve sur la carte et la corrige ; levée avec photo ; validation. | GARDER (déjà T2), insister |
| MAP-04 | **Passation** : quand une personne part ou arrive, HYDRA génère une fiche par projet : ordres en cours, problèmes ouverts, décisions récentes, documents de référence, responsables actuels. | AJOUTER |
| MAP-05 | **Garder une trouvaille** : un résultat de recherche utile (ancien problème similaire, document) peut être **lié** au problème en cours, sans copier ni modifier l'original. | AJOUTER |
| MAP-06 | **Prévu / réalisé par tronçon** : quantité, heures, matériaux, coût, et avancement déclaré vs validé. Un écart est une question, pas une accusation. | GARDER |
| MAP-07 | Historique d'un nœud **de la conception à la fin de la garantie**. Pas au-delà : après la réception définitive, le réseau appartient au maître d'ouvrage. Un identifiant stable par nœud permet de lui remettre l'historique (récolement, 26 R21). | CHANGER (ChatGPT proposait la vie entière de l'ouvrage) |
| MAP-08 | Tout n'est pas sur la carte : un paiement, un contrat, une validation ont leur propre écran ; ils sont **reliés** au tronçon, pas dessinés dessus. | GARDER |
| MAP-09 | **Faits, pas coupables** : la fiche montre ce qui s'est passé, quand, qui a reçu quelle consigne, quelles preuves. Elle ne conclut pas à la faute. | GARDER |

Test d'acceptation (VALIDER D'ABORD) : un ouvrier de SOC-A fait un signalement en
**moins de 20 secondes et 3 touchers** (ouvrir, photo ou voix, envoyer), sans aide.

## 4. Revue des conversations ChatGPT

### 4.1 Ce que ChatGPT dit et que je garde

| Point | Verdict | Commentaire |
|---|---|---|
| Vision complète, mais première livraison petite ; niveaux Vision / Architecture / Exécution | GARDER | Même logique que 21 (tranches T0–T9). |
| Protéger les décisions irréversibles (argent, isolation, historique, restauration) | GARDER | Devient STD-03. |
| Sauvegarde **restaurée au moins une fois** avant que SOC-A dépende de HYDRA | AJOUTER | Une sauvegarde jamais restaurée n'est qu'une hypothèse. À mettre dans la définition de « terminé » (22). |
| Monolithe modulaire, pas de microservices ni Kubernetes | GARDER | Déjà 14 / ARCHITECTURE-PLAN. |
| Outbox transactionnelle pour les événements fiables | GARDER | Déjà « événements après commit » ; préciser outbox. |
| Moteur de workflow : commencer séquentiel, pas d'éditeur visuel | GARDER | Rejoint 20 réduit. |
| Données clients : privées par défaut ; usage pour la R&D seulement avec accord écrit et clair | AJOUTER | Loi organique tunisienne 2004-63 sur les données personnelles (finalité déclarée, consentement). Articles exacts à faire vérifier. À écrire dans le contrat client. |

### 4.2 Où je ne suis pas d'accord avec ChatGPT

| Point ChatGPT | Mon avis | Pourquoi |
|---|---|---|
| « Reporter le hors ligne » | CHANGER | Sur chantier rural il n'y a souvent pas de réseau ; sans hors ligne, WhatsApp gagne. Mais limité aux 6 gestes de §2.1. |
| « Premier flux = demande de paiement » | CHANGER | L'argent reste l'accroche du patron, mais le signalement terrain remplace WhatsApp dès le premier jour et nourrit la carte. Ordre proposé : signalement terrain, puis demande de paiement. |
| Historique d'un ouvrage sur toute sa vie, entre sociétés | CHANGER | Produit différent (gestion de patrimoine d'un exploitant d'eau). Voir MAP-07. |
| Revues hebdomadaires répétées | CHANGER | Six revues identiques (7–12/12) disent toutes « pas de preuve d'usage ». Le signal est juste ; répéter le même texte ne sert plus. Mesurer plutôt : nombre de saisies réelles par semaine chez SOC-A. |

### 4.3 Les autres idées des conversations

| Idée | Verdict | Commentaire |
|---|---|---|
| **HYDRA Études** : plateforme d'ingénierie où l'IA orchestre de vraies formules (Darcy-Weisbach, etc.) et des moteurs de calcul (ex. EPANET), sans calculer elle-même | REPORTER (bonne architecture) | Séparation juste : l'IA comprend et explique, les formules calculent. Mais c'est un **deuxième produit**, beaucoup plus difficile (responsabilité d'ingénieur). Ne pas le mener en parallèle de HYDRA Gestion avant que SOC-A utilise HYDRA chaque semaine. |
| Profil en long depuis la carte (X, Y, Z, PK, charge, PN10/PN16) | AJOUTER plus tard, petit | Un **profil en long en lecture** depuis le tracé (Z du terrain + points hauts/bas = ventouses/vidanges) sert aussi l'exécution. Le dimensionnement reste à HYDRA Études. |
| Réseau réel de plusieurs centaines de km comme « laboratoire » | VALIDER D'ABORD | Un tracé et des diamètres ne sont pas des mesures de débit et de pression. Et ces données appartiennent au maître d'ouvrage et à SOC-A : autorisation écrite nécessaire. |
| Ouvrir un bureau d'études ou de contrôle avec ses propres outils | REPORTER | Un bureau d'études et un bureau de contrôle n'ont pas les mêmes agréments. Les deux demandent des ingénieurs, une assurance, une responsabilité. Plus tard, quand un outil est validé. |
| « Prendre les données des projets pour construire les outils » | CHANGER | Ne pas faire de l'extraction de données le modèle économique. Données privées par défaut, accord explicite pour la R&D (§4.1). |
| Étudier les logiciels libres (EPANET, etc.) | GARDER | Lire le code et les formules est permis selon la licence ; ne pas copier un logiciel payant ni contourner sa licence. |
| 2 ou 3 comptes Claude + Copilot gratuit en parallèle | GARDER avec limite | Une tâche = une branche = un agent ; jamais deux agents sur les mêmes fichiers ; l'humain fusionne (CLAUDE.md). Plus d'agents ne remplacent pas la validation sur le terrain. |
| « Boîtes » (modules testés à part puis branchés au cœur) | GARDER | C'est la tranche verticale de 21 (D48). |

## 5. Le vrai risque (rappel 23)

Les plans sont maintenant plus complets que le logiciel utilisé. Tant qu'aucune personne de SOC-A
ne saisit quelque chose chaque semaine, chaque nouveau document augmente le risque au lieu de le réduire.

Prochaine preuve demandée, avant tout nouveau document :
1. Une tranche en production chez SOC-A : **signalement terrain sur la carte** (photo, voix, GPS, hors ligne, suivi jusqu'à la levée).
2. Mesure chaque semaine : nombre de signalements, temps moyen de levée, part des problèmes encore envoyés sur WhatsApp.
3. Sauvegarde restaurée une fois.

## 6. Décisions proposées

- **D61** Standard « type ISO » par défaut ; adaptations visibles ; argent, historique, isolation et sauvegardes jamais réglables (STD-01..04).
- **D62** Hors ligne limité aux 6 gestes terrain de §2.1, avec clé unique, ajout seul, file visible (OFF-01..07).
- **D63** L'audio est la pièce de référence ; la transcription n'est jamais officielle (VOX-01..02).
- **D64** L'historique d'un nœud va de la conception à la fin de la garantie (MAP-07).
- **D65** HYDRA Études est un produit séparé, reporté jusqu'à l'usage hebdomadaire de HYDRA chez SOC-A.
- **D66** Données clients privées par défaut ; usage R&D uniquement avec accord écrit.
- **D67** Première tranche terrain = signalement sur la carte, avant la demande de paiement.

## Sources

- Background Sync non supporté par Safari : [MDN, Background Synchronization API](https://developer.mozilla.org/en-US/docs/Web/API/Background_Synchronization_API) (tableau de compatibilité)
- Politique d'usage des tuiles OpenStreetMap (pas de téléchargement en masse) : [operations.osmfoundation.org/policies/tiles](https://operations.osmfoundation.org/policies/tiles/)
- EPANET (moteur hydraulique, licence MIT) : [github.com/OpenWaterAnalytics/EPANET](https://github.com/OpenWaterAnalytics/EPANET)
- Loi organique n° 2004-63 (protection des données personnelles, Tunisie) : texte au JORT, articles à vérifier par un juriste.
- Conversations ChatGPT partagées par le porteur du projet (12/2026), non recopiées ici.
