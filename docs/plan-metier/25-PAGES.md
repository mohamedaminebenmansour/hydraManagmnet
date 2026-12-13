# 25 — Toutes les pages, de la page 0 à la dernière, composant par composant

Version 1.0 — 13/12/2026. Statut : **catalogue de référence**. Chaque fiche module (`modules/Mxx`)
reprend ses pages d'ici et les détaille avant le code (skill `hydra-code` étape 2).

## Principe : écran simple, serveur intelligent
- Chaque page appelle **un endpoint « vue »** qui renvoie tout prêt : libellés d'état, couleurs, montants
  calculés, actions permises (`allowedActions`), avertissements. L'écran **n'a aucune règle métier** :
  il affiche et envoie.
- Une page = un composant page (intelligent) + des composants partagés (présentation).
- Toute page a 4 états : **vide** (avec l'action pour commencer), **chargement** (squelette),
  **erreur** (message en 3 parties + réessayer), **hors ligne** (Terrain : saisie en file d'attente).
- Budget de clics (DS-03) écrit pour chaque page : Q = tâche quotidienne, H = hebdomadaire.

```
GET /api/<module>/views/<page>?filtres  →  { header, kpis[], items[], total, allowedActions[], warnings[] }
POST /api/<module>/<objet>/<action>     →  { result, nextView? }   (idempotent si Terrain)
```

---

## A. Composants partagés (`shared/ui`) — construits une fois, utilisés partout

| Composant | Rôle | Données reçues du serveur |
|---|---|---|
| `hydra-shell` | Barre du haut (entreprise, projet courant, recherche, notifications, profil, « Voir comme »), menu latéral filtré par permission | menu déjà filtré, compteurs |
| `hydra-grid` | Grille type Excel : pagination serveur, filtres par colonne, tri, total filtré, sommes, colonnes choisies, export Excel, sélection multiple + actions groupées | colonnes, lignes, total, sommes |
| `view-switcher` | Tableau / Cartes / Kanban / Calendrier / Carte / Synthèse (`VIEWS-RULES.md`) | vues permises |
| `record-panel` | Panneau latéral d'un objet : en-tête, état, onglets (Détail, Pièces, Historique, Commentaires, Liens) | vue de l'objet |
| `status-chip` | Couleur + icône + mot (DS-02) | code d'état, libellé |
| `money` / `quantity` | Affichage TND 3 décimales, unité | valeurs formatées côté serveur |
| `kpi-tile` | Tuile d'accueil : icône, mot, nombre, âge du plus ancien | calculé côté serveur |
| `action-bar` | Boutons selon `allowedActions` ; jamais de bouton grisé sans raison affichée | actions + raison |
| `approval-bar` | « Vu / Valider / Refuser » avec commentaire obligatoire au refus | étape courante |
| `timeline` | Historique et fil de discussion d'un objet (style messagerie) | événements |
| `doc-viewer` | Aperçu PDF / image, révisions, épingle de commentaire | révisions |
| `import-wizard` | Import Excel 3 étapes : fichier → aperçu avec erreurs → confirmer | aperçu calculé côté serveur |
| `map-view` | Carte MapLibre, calques, curseur de temps | GeoJSON prêt |
| `capture-button` (Terrain) | Photo → voix → envoi ; GPS + heure automatiques ; file hors ligne | contexte (projet, étape) |
| `big-tile` (Terrain) | Tuile image géante ≥ 48 px, 1 toucher | — |
| `sync-badge` (Terrain) | ☁️✔ envoyé · ⏳ en attente · ✖ erreur | état local |
| `empty-state` | Illustration + phrase + bouton « Commencer » | — |

---

## B. Page 0 et entrée

| # | Page | Route | Pour qui | Composants | Clics |
|---|---|---|---|---|---|
| P0 | **Connexion** | `/connexion` | tous | logo, identifiant / téléphone, mot de passe, « Rester connecté », lien mot de passe oublié | 1 (rester connecté = 0 ensuite) |
| P0.1 | **Premier démarrage** (assistant) | `/installation` | gérant | 4 étapes : 1 entreprise (MF, RIB — contrôlés côté serveur) · 2 pack (Solo / Bureau / PME) · 3 inviter les personnes (téléphone, rôles cochés) · 4 premier projet (ou « données exemple ») | ≤ 10 min |
| P0.2 | **Invitation acceptée** | `/invitation/:jeton` | invité | nom, mot de passe, « Ce que vous pourrez faire » (rôles en images) | 2 |
| P0.3 | **Choix du visage** | automatique | tous | téléphone + rôle terrain → Mode Terrain ; sinon Bureau ; bascule dans le profil | 0 |

## C. Accueil

| # | Page | Route | Composants | Clics |
|---|---|---|---|---|
| P1 | **Accueil Bureau** | `/` | une section par rôle de l'utilisateur (`ROLES-ROUTINES.md`) ; `kpi-tile` « À faire » triées par retard ; bloc « Argent » (solde disponible, à payer 7 j, à encaisser) ; bloc « Chantiers » (alertes) ; recherche globale | Q : 1 clic vers chaque tâche |
| P1T | **Accueil Terrain** | `/t` | en-tête projet + météo de la journée (présents, dépenses du jour) ; 4 `big-tile` : **Travail · Problème · Matériel · Réception** ; « Mon argent » (caisse restante) ; `sync-badge` | Q : 1 toucher par action |
| P2 | **Mes actions** | `/mes-actions` | `hydra-grid` des tâches (validations, revues, échéances) ; actions groupées ; filtre par rôle | Q : 1 |
| P3 | **Notifications** | panneau | liste, lu / non lu, lien vers l'objet | 1 |
| P4 | **Recherche globale** | panneau | résultats groupés par type (projet, tiers, pièce, montant, PK) | 1 |

## D. Socle et administration

| # | Page | Route | Composants clés |
|---|---|---|---|
| P10 | Entreprise | `/parametres/entreprise` | identité, banque, logo, groupements (existant) |
| P11 | Utilisateurs | `/parametres/utilisateurs` | grille ; inviter ; rôles cochés ; portée (projets, départements) ; « Voir comme… » |
| P12 | Rôles et permissions | `/parametres/roles` | rôles par défaut + copie modifiable ; matrice module × action en cases |
| P13 | Contrôles | `/parametres/controles` | liste des contrôles avec OFF / INFO / WARN / BLOCK et seuils |
| P14 | Circuits de validation | `/parametres/circuits` | modèles prêts + paramètres (seuils, rôles) ; éditeur visuel plus tard |
| P15 | Pack pays et taux | `/parametres/pays` | valeurs datées (TVA, RS, CNSS, timbre) ; lecture seule sauf propriétaire |
| P16 | Journal d'audit | `/audit` | grille filtrable ; détail avant / après |

## E. Structure

| # | Page | Route | Composants clés |
|---|---|---|---|
| P20 | Projets | `/projets` | grille + cartes + carte ; création en 1 écran |
| P21 | **Fiche projet** | `/projets/:id` | en-tête (marché, avancement %, marge, trésorerie) ; onglets : Synthèse · Marché · Terrain · Argent · Achats · ST · Documents · Carte · Équipe |
| P22 | Tiers | `/tiers` | clients, fournisseurs, ST ; contrôles MF / RIB ; attestations et dates de fin |
| P23 | Fiche tiers | `/tiers/:id` | relevé de compte, documents, engagements, alertes d'attestation |

## F. Argent (T2, T4)

| # | Page | Route | Composants clés | Clics |
|---|---|---|---|---|
| P30 | **Trésorerie** | `/argent` | trois soldes (disponible, engagé, prévisionnel) ; comptes ; à payer / à encaisser 30 j | Q : 0 (lecture) |
| P31 | **+ Opération** | panneau | choix par tuile (Encaisser, Payer, Transférer, Avance caisse…) ; formulaire court ; écritures **générées côté serveur** et montrées en aperçu | ≤ 4 |
| P32 | Grand livre | `/argent/journal` | `hydra-grid` ; filtres axe projet / tiers / compte ; contre-passation | — |
| P33 | Rapprochement bancaire | `/argent/banque` | import relevé ; propositions de correspondance calculées côté serveur ; valider en lot | H : 1 par lot |
| P34 | Caisses chantier | `/argent/caisses` | fonds par chef de chantier ; pièces en attente ; relevé à valider | H : 2 |
| P35 | Échéances et bons de paiement | `/argent/echeances` | calendrier + grille ; bon de paiement (porte : attestation, crédit) ; signature | Q : 1 |
| P36 | Cautions | `/argent/cautions` | provisoires, définitives, RG ; dates de mainlevée ; alertes | — |
| P37 | Clôture du mois | `/argent/cloture` | liste de contrôles (vert / rouge) ; clôturer | M : 1 |

## G. Marché et sous-traitance (T4, T5)

| # | Page | Route | Composants clés |
|---|---|---|---|
| P40 | Marché | `/projets/:id/marche` | bordereau (import existant), avenants, OS, avance, révision |
| P41 | **Attachements** | `/projets/:id/attachements` | brouillon généré depuis les quantités validées ; écarts vs déclaré ; pièces jointes ; signature contradictoire |
| P42 | **Décomptes** | `/projets/:id/decomptes` | cumul → antérieur → mois ; RG, avance, pénalités, TVA, RS calculés côté serveur ; PDF / Excel ; El Fatoora |
| P43 | Contrats ST | `/sous-traitance` | contrat, **matrice de responsabilités** (cases), préréglage, retenues |
| P44 | Décompte ST | `/sous-traitance/:id/decomptes` | même moteur que P42 ; relevé signable |

## H. Terrain (T3, T6) — téléphone

| # | Page | Composants | Touchers |
|---|---|---|---|
| T1 | **Travail** | étape du tronçon pré-choisie (dernière + suivante) ; `capture-button` ; quantité déclarée optionnelle (pavé numérique géant) | ≤ 4 |
| T2 | **Problème** | photo → voix → type en tuiles (6 max) ; envoi ; suivi (ambre → vert) | ≤ 4 |
| T3 | **Matériel** | réception (BL photo + quantités cochées), sortie de stock, carburant | ≤ 4 |
| T4 | **Réception** | confirmer une livraison ou une avance d'argent (décharge doigt / photo) | 2 |
| T5 | **Présence** | liste des ouvriers avec cases ; « tous présents » en 1 toucher | 1–2 |
| T6 | **Mon argent** (chef de chantier) | caisse restante ; + dépense (photo du bon, montant, catégorie en tuile) | ≤ 4 |
| T7 | **Ma journée** | rapport journalier **construit automatiquement** depuis la journée ; ajouter une note vocale ; envoyer | 1 |

## I. Avancement, carte, qualité (T6)

| # | Page | Route | Composants clés |
|---|---|---|---|
| P50 | **Avancement** | `/projets/:id/avancement` | diagramme linéaire temps-lieu (PK × date) ; tronçons colorés par étape ; trois quantités |
| P51 | **À valider** (métreur) | `/validation` | file des déclarations ; photo avant / après ; contrôles automatiques (vert / ambre / rouge) ; valider en lot les vertes |
| P52 | **Carte du projet** | `/projets/:id/carte` | `map-view` ; calques ; curseur de temps ; clic = **fiche du lieu** (tout l'historique du point) |
| P53 | Qualité / HSE | `/qualite` | points d'arrêt, essais, non-conformités, réserves ; Kanban |

## J. Ressources (T8)

| # | Page | Route | Composants clés |
|---|---|---|---|
| P60 | Stock | `/stock` | existant ; ajouter : stock confié au ST, alertes de seuil |
| P61 | Achats | `/achats` | existant (BC, BL, facture, rapprochement) |
| P62 | Matériel | `/materiel` | parc ; affectation ; heures ; carburant ; coût par chantier |
| P63 | Équipes et pointage | `/equipes` | présences consolidées ; coût MO par chantier |

## K. Pilotage (T9)

| # | Page | Route | Composants clés |
|---|---|---|---|
| P70 | Tableau du gérant | `/pilotage` | marge par chantier, trésorerie 90 j, retards, risques |
| P71 | Simulation de trésorerie | `/pilotage/simulation` | scénarios ; courbe ; besoin max |
| P72 | Étude de prix | `/etudes` | DQE, sous-détail, coefficient |
| P73 | Appels d'offres | `/appels-offres` | Kanban go / no-go ; cautions provisoires |
| P74 | Planning | `/planning` | Gantt simple + linéaire |

## L. Espace sous-traitant (T7) — application séparée, gratuite

| # | Page | Composants |
|---|---|---|
| S1 | Mon argent | ce que l'entreprise me doit (lu depuis le contrat lié), avances, retenues, prochain paiement |
| S2 | Mon équipe | ouvriers, présence en cases, paie calculée (**privée**) |
| S3 | Mon travail | mêmes captures que T1 ; déclarations ; état de validation |
| S4 | Mon matériel et stock | stock confié, sorties, alertes |
| S5 | Partager | autorisations par classe de données ; « Conformité ✔ » sans montants |

## M. Documents

| # | Page | Route | Composants clés |
|---|---|---|---|
| P80 | Documents | `/documents` | arbre par projet (classement automatique, DOC-04) ; « À classer » ; recherche |
| P81 | Fiche document | panneau | `doc-viewer` ; révisions ; état ; objet lié ; empreinte |
| P82 | Dossier du marché | `/projets/:id/dossier` | générer le zip + sommaire (DOC-07) |

---

## N. Ordre de fabrication des pages
1. Composants partagés A (avant toute page de T1) : `hydra-shell`, `hydra-grid`, `record-panel`,
   `status-chip`, `action-bar`, `empty-state`.
2. Puis les pages dans l'ordre des tranches (`21` §3). Une page n'est commencée que si sa fiche module
   existe et que son endpoint « vue » est défini.

## O. Recherche à faire avant chaque page (dans la fiche module)
Pour chaque page, la fiche répond à : qui l'ouvre, combien de fois par jour, sur quel appareil ; ce
qu'il faisait avant (Excel, papier, WhatsApp) et combien de temps ça prenait ; ce que font Procore /
Fieldwire / Raken / ERP BTP français sur cet écran (`08`, `13`, `24`) ; le budget de clics ; les
données que le serveur calcule ; les états vides et d'erreur ; ce qui est hors du périmètre.
