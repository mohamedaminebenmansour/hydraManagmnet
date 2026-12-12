# 11 — Le socle avant le métier : organisation, sécurité, traçabilité, workflow, chaîne de processus, tâches

**Principe du gérant (12/12/2026) : on construit d'abord ce que tout le système doit avoir,
puis le métier.** Ce fichier précise ce socle. Il étend R0 et R1 (voir `05` et `10`).

Avis d'expert : c'est le bon choix, à une condition. Chaque brique du socle doit être livrée
avec **un premier usage métier réel** (par exemple la revue ligne à ligne sur les mouvements
de caisse), sinon on construit des outils que personne n'utilise et qu'on doit refaire.

## 1. Organisation

Une seule façon de dire « qui est qui, où » : entreprise (tenant) → entités (société,
groupements) → départements (administration, finance, technique, achats, chantier) →
projets → chantiers. Chaque personne a un ou plusieurs **rôles** sur une **portée**
(toute l'entreprise, une entité, un département, un projet, un chantier).
Le département est ajouté par rapport au plan précédent : il sert aux workflows
(« la finance valide ») et aux files de tâches.

## 2. Sécurité des données par rôle (pas la sécurité du site web)

- **Voir** : chaque liste et chaque enregistrement filtrés par rôle × portée. Un chef de
  chantier voit son chantier ; la finance voit l'argent de tous les projets ; un ST ne voit
  que ses contrats.
- **Agir** : lire, saisir, valider, comptabiliser, administrer, par module.
- **Champs sensibles** : certains champs masqués selon le rôle (prix d'achat, marge, salaires).
- **Réglable par le gérant** : matrice rôle × module × portée, avec historique.
- **Facile à tester** : comptes de démonstration par rôle (le pack démo existe déjà) et un
  bouton « Voir comme… » réservé au gérant pour vérifier ce qu'un rôle voit, tracé dans l'audit.

## 3. Traçabilité « façon GitHub »

L'idée retenue de GitHub n'est pas l'outil, c'est quatre gestes : **voir la différence**,
**commenter un endroit précis**, **approuver**, **garder tout l'historique**.

### 3.1 Différence ligne à ligne (données)
- Toute modification d'un enregistrement crée une **révision** (qui, quand, pourquoi).
- Écran « Comparer » : version A et version B côte à côte, lignes ajoutées en vert,
  supprimées en rouge, champs changés surlignés (ancien → nouveau).
- Sur les documents à lignes (facture, BC, décompte, relevé de caisse, mouvements) la
  différence se voit **par ligne et par montant**, avec l'effet sur le total.

### 3.2 « Vu » et « Validé » sur les changements d'argent
L'argent compte : une modification financière n'est pas seulement enregistrée, elle est
**revue**.
- Quand la finance change une ligne (montant, imputation, tiers, date), un **élément de revue**
  part au responsable désigné par la règle (gérant, contrôle, chef de projet).
- Le responsable voit la différence et choisit : **Vu** (information), **Validé** (accord),
  **Refusé** (motif obligatoire, la ligne revient à l'auteur), ou **Question** (ouvre une discussion).
- Seuil réglable : en dessous de X TND, « Vu » suffit ; au-dessus, « Validé » est requis
  (contrôle `REVUE_CHANGEMENT_ARGENT`, WARN par défaut).
- Tant qu'un changement n'est pas revu, il est marqué d'un point orange partout où il apparaît.

### 3.3 Documents : comparaison côte à côte
- Chaque fichier (PDF, image, Excel) a des **versions** (le stockage par révision existe déjà).
- Vue « Comparer les versions » : ancienne à gauche, nouvelle à droite, défilement synchronisé.
  Pour un PDF texte, surlignage des mots changés ; pour un scan ou une image, superposition
  avec curseur et mise en évidence des zones différentes.
- Pour les fichiers Excel connus (bordereau, attachement, relevé), la comparaison se fait sur
  les **données** (3.1), pas sur l'image.

### 3.4 Annotations avec discussion (cercles, carrés, flèches)
- Sur un PDF, une image ou un plan : dessiner un **cercle**, un **rectangle**, une **flèche** ou
  poser une **épingle**, en couleur (rouge = erreur, orange = question, vert = OK, bleu = info).
- Chaque annotation ouvre un **fil de discussion** : question, réponse, pièce jointe, mention
  d'une personne, statut **Ouvert / Résolu**.
- Une annotation « erreur » peut devenir un **ticket** en un clic (lien conservé).
- Les annotations ouvertes bloquent ou avertissent la validation du document, selon le
  contrôle `ANNOTATIONS_OUVERTES` (WARN par défaut).
- Usage terrain plus tard : photo d'un défaut + cercle + question au bureau.

### 3.5 Historique unique
Un seul fil par enregistrement : changements (avec différences), validations, commentaires,
annotations, fichiers, tâches liées. Déjà prévu (P-07) ; il reçoit ici les révues et annotations.

## 4. Workflow : séquentiel par défaut, parallèle quand il faut, bureau et chantier

### 4.1 Ce qu'il doit savoir faire
- **Étapes en séquence** (cas général) et **branches en parallèle** qui se rejoignent
  (« attendre que toutes soient finies » ou « la première suffit »).
- Étapes de **bureau** et de **chantier** dans le même flux.
- Chaque étape : responsable (personne, rôle ou département), délai, ce qu'il faut produire
  (documents, champs, contrôles), et ce qui se passe à la fin (étape suivante, notification,
  création d'une tâche ou d'un document).
- **Déclenchement automatique** par un événement (nouveau projet, nouvelle commande,
  décompte déposé…), ou à la main.
- **Notifications** à chaque étape : ce qui m'est assigné, ce qui est en retard, ce qui
  vient d'être validé.

### 4.2 Exemple : nouveau projet

```mermaid
flowchart LR
  S[Marché gagné] --> P{Parallèle}
  P --> A[Administratif :<br/>caution définitive,<br/>assurances, OS]
  P --> F[Finance :<br/>budget, avance,<br/>compte projet]
  P --> T[Technique :<br/>bordereau, plans,<br/>planning]
  P --> H[Achats / ST :<br/>contrats ST,<br/>premiers BC]
  A --> J{Tout fini ?}
  F --> J
  T --> J
  H --> J
  J --> D[Démarrage chantier]
```

### 4.3 Exemple : nouvelle commande
Demande (chantier) → en parallèle : vérification budget (finance), disponibilité stock
(magasin), choix fournisseur ou ST (achats) → validation selon montant → BC → livraison →
réception sur chantier (photo) → facture → échéance → paiement. Chaque étape alimente l'argent
(engagé, puis dû, puis payé).

### 4.4 Flexible mais simple
- Le gérant construit un flux avec un **éditeur visuel simple** (blocs Étape / Parallèle /
  Condition), à partir de **modèles prêts** (le constructeur de règles actuel Quoi / Quand /
  Qui / Aperçu est la bonne base).
- Pas de langage de programmation pour l'utilisateur ; les conditions se choisissent dans des
  listes (montant >, type =, projet =).
- Un flux publié est **versionné** : les dossiers en cours gardent la version avec laquelle ils
  ont commencé.

## 5. La chaîne de processus « type Coficab » (porte par porte)

Le modèle du câblage industriel, appliqué au BTP de façon générale, pas à un seul module.

| Idée de l'usine | Traduction HYDRA |
|---|---|
| Une machine après l'autre, on ne saute pas | Une **chaîne** = suite de **postes** (étapes). Impossible de passer au poste suivant sans avoir franchi la porte du poste actuel |
| Chaque produit a un code et un rapport | Chaque **objet suivi** (projet, commande, ouvrage, lot de travaux, attachement) a un code et un **dossier de suivi** qui le suit de poste en poste |
| Au passage d'une machine à l'autre, le rapport s'enrichit | Chaque poste ajoute au dossier ce qu'il a fait : résultats de contrôles, documents, photos, signatures |
| Avant de travailler, la machine a ses exigences | **Conditions d'entrée** du poste : documents présents, contrôles passés, ressources disponibles (ex. pas de coulage béton sans réception du ferraillage) |
| L'opérateur fait des tests, certains manuels, d'autres automatiques | **Contrôles d'entrée et de sortie** : manuels (liste à cocher, photo, signature) ou automatiques (règle calculée : quantité ≤ bordereau, budget suffisant, attestation valide) |
| Après validation, la machine travaille, puis on teste à nouveau | Poste = **contrôle d'entrée → travail → contrôle de sortie → porte** |
| Même procédé à la machine suivante | Même structure pour tous les postes ; seuls les contrôles changent |

### 5.1 Exemple : pose d'une conduite (un tronçon)

| Poste | Conditions d'entrée | Contrôles de sortie | Ajouté au dossier |
|---|---|---|---|
| 1 Implantation | plans visés, OS reçu | PV d'implantation signé (manuel) | PV, photos, coordonnées |
| 2 Terrassement | poste 1 franchi, engin affecté | profondeur conforme (manuel), quantité ≤ bordereau (auto) | métré, photos |
| 3 Pose | tuyaux réceptionnés (BL), lit de pose OK | alignement (manuel) | lot de tuyaux, métré |
| 4 Essai de pression | pose terminée | essai réussi (manuel + valeur saisie) | PV d'essai |
| 5 Remblai | essai réussi | compactage (manuel) | métré |
| 6 Attachement | postes 1–5 franchis | quantité attachée = quantité posée (auto) | ligne d'attachement |

Résultat : **on ne peut pas attacher (et donc facturer) une quantité dont l'essai n'a pas été
fait**, et le dossier de suivi du tronçon devient la preuve en cas de litige.

### 5.2 Validation hybride et réglable
- Chaque contrôle a un mode : **manuel**, **automatique**, ou **les deux**.
- Chaque porte a une règle : **bloquante** (BLOCK) ou **avertissement** (WARN), réglable par
  le gérant comme les autres contrôles (`04` §5).
- Dérogation possible avec motif et personne autorisée ; elle reste visible dans le dossier.

### 5.3 Rapport entre chaîne et workflow
Le **workflow** organise *qui fait quoi et quand* (personnes, délais, notifications).
La **chaîne** garantit *la qualité et l'ordre* (portes, contrôles, dossier). Techniquement, une
chaîne est un workflow dont chaque étape a des conditions d'entrée, des contrôles de sortie
et un dossier. Un seul moteur, deux usages.

## 6. Tâches « type Jira »

- Une tâche : titre, description, **catégorie** (administration, finance, technique, achats,
  chantier, qualité… liste réglable), responsable, demandeur, échéance, priorité, projet
  (facultatif : « Bureau »), lien vers n'importe quel enregistrement.
- Statuts : À faire → En cours → À valider → Terminé (ou Annulé). « À valider » = le demandeur
  ou un responsable confirme que c'est bien fait.
- Vues : liste type Excel, **tableau en colonnes** (glisser une carte d'un statut à l'autre),
  « Mes tâches », « Tâches de mon équipe » pour le responsable.
- Visibilité selon la sécurité (§2) ; tâches privées possibles.
- Les workflows et chaînes **créent** des tâches ; une tâche peut **devenir** un ticket ou l'inverse.
- Le type TACHE des signalements existe déjà : on l'étend, on ne repart pas de zéro.

## 7. Notifications centralisées

Toutes les briques ci-dessus publient des événements ; une seule boîte « Mes actions » les
rassemble (à valider, à revoir, tâches, annotations où je suis mentionné, retards), avec
résumé quotidien par courriel. Réglage par personne : quoi, par quel canal.

## 8. Ordre de construction du socle

| # | Brique | Premier usage métier livré avec | Version |
|---|---|---|---|
| 1 | Sécurité base de données (RLS), audit avant / après, archivage | — (invisible mais vital) | R0 |
| 2 | Historique unique + comparaison de révisions (3.1, 3.5) | Mouvements de caisse et tiers | R0 |
| 3 | Contrôles réglables | 5 premiers contrôles argent | R0 |
| 4 | Organisation : entités, départements, portées | Projets et chantiers existants | R1 |
| 5 | « Vu / Validé » sur changements d'argent (3.2) | Mouvements de caisse | R1 |
| 6 | Workflow séquentiel + parallèle + notifications (§4, §7) | Démarrage de projet, commande | R1 |
| 7 | Tâches à catégories (§6) | Tâches de démarrage de projet | R1 |
| 8 | Annotations avec discussion (3.4) | Pièces de caisse et factures | R1 |
| 9 | Chaîne de processus porte par porte (§5) | Commande → réception → facture | R1 (moteur), R3 (chantier) |
| 10 | Comparaison de documents côte à côte (3.3) | Bordereau et plans | R2 |
