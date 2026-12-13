# 24 — Les modules des grands logiciels, comment tout fonctionne ensemble, et l'archive documentaire

Version 1.0 — 13/12/2026. Complète `08` et `13` (benchmarks), `03` (modules M01–M24) et `14`
(intégration). Ici : **une carte complète module → fonctions → données échangées**, puis l'archive.

---

## 1. Comment les grands sont organisés

| Éditeur | Découpage (lignes de produits) | Ce qu'on en retient |
|---|---|---|
| **Procore** | Avant-projet (appels d'offres, préqualification), Gestion de projet (+ qualité/sécurité, plans, BIM), Ressources (productivité terrain, matériel), Finances (budget, factures, liaison comptable) | 4 familles ; la qualité/sécurité et le **journal quotidien** sont dans la gestion de projet ; le budget se nourrit des données terrain |
| **Autodesk Construction Cloud** | Docs (gestion documentaire type ISO 19650), Build (terrain, problèmes, coûts), Takeoff (métrés), BuildingConnected (appels d'offres) | Le **document** est la colonne vertébrale ; le coût est relié à l'ERP par connecteurs |
| **Trimble Viewpoint (Vista / Spectrum)** | ERP comptable du BTP (paie, coûts, comptabilité) + Team (documents) + Field View | L'ERP comptable reste la vérité financière ; le terrain s'y connecte |
| **Fieldwire / Raken** | Outils terrain étroits (plans, tâches, rapport journalier, photos) | Ils sont utilisés parce qu'ils font **peu et bien** ; souvent à côté d'un ERP |
| **ERP BTP français (Onaya, Graneet, Kalitics…)** | Devis/métré, chantiers, situations/décomptes, achats, sous-traitance, trésorerie | Le cycle **devis → situation → facture** est le cœur ; c'est notre attachement → décompte |

Leçon : **personne ne fait tout dans un seul bloc**. Les grands ont (1) un cœur financier qui fait
foi, (2) un document central, (3) des outils terrain légers, (4) des liens automatiques entre eux.
HYDRA fait la même chose **dans un seul produit** : c'est son avantage pour une PME tunisienne qui
n'a pas d'intégrateur.

## 2. Catalogue des modules HYDRA (vue complète)

Les numéros M renvoient à `03`. « Tranche » renvoie à `21` §3.

| Famille | Module | Fonctions principales | Tranche |
|---|---|---|---|
| **Avant-projet** | M21 Appels d'offres | Veille (TUNEPS), dossier de candidature, cautions provisoires, décision go / no-go | T9 |
| | M22 Étude de prix | Bordereau / DQE, sous-détail par équipe type, coefficient de vente, comparaison d'offres | T9 (import du bordereau déjà là) |
| | M24 Simulation de trésorerie | Courbe en S, besoin de financement, scénarios de délai de paiement | v0 en T5 |
| **Marché** | M13 Marché et décomptes | Marché, avenants, OS, avance, révision de prix, attachements, décomptes, RG, pénalités, réception | T5 |
| | M16 Sous-traitance | Contrats ST, matrice de responsabilités, attachements / décomptes ST, retenues, paiement pour compte | T4 |
| **Terrain** | M19 Terrain | Captures photo/voix/GPS, présence, problèmes, réceptions, rapport journalier, hors ligne | T3 (caisse), T6 |
| | Avancement et métré | Tracé, PK, étapes par tronçon, trois quantités, validation hybride | T6 |
| | Carte du projet | Calques, curseur de temps, fiche du lieu, export récolement | T6 |
| | Qualité / HSE | Points d'arrêt, essais (pression, compactage), non-conformités, incidents, réserves | T6 |
| **Ressources** | M17 Stock | Magasins, entrées / sorties, stock confié au ST, inventaire, alertes | T8 |
| | M18 Matériel | Parc, affectation, heures / km, carburant, location interne, entretien | T8 |
| | Main-d'œuvre | Pointage, équipes, coût horaire (paie complète = NEVER, `01`) | T8 |
| | M12 Achats | Demande, comparaison, BC, BL, facture, rapprochement à 3 | Existant + T4 |
| **Argent** | M05–M11 Noyau argent | Grand livre, opérations, caisses, banques, transit, tiers, cautions, échéances, rapprochement, clôture | T2 |
| **Pilotage** | M23 Planning | Planning simple, linéaire temps-lieu, jalons | T9 |
| | Tableaux de bord | Accueil par rôle, marge par chantier, alertes, réunion mensuelle | T1 puis chaque tranche |
| **Socle** | M01–M04 | Entreprises, utilisateurs, rôles, portées, audit, historique, contrôles, tâches, workflow, notifications | T0–T1 |
| | **Documents et archive** | Voir §4 | T1 (classement), T5 (dossier marché) |

## 3. Comment tout fonctionne ensemble (le fil de l'argent et de la preuve)

```
Appel d'offres ─► Étude de prix ─► MARCHÉ (bordereau, prix)
                                        │
            ┌───────────────────────────┼─────────────────────────────┐
            ▼                           ▼                             ▼
     Contrats ST (matrice)      Achats (BC → BL → facture)      Planning / tracé
            │                           │                             │
            ▼                           ▼                             ▼
  TERRAIN : présence · captures · réceptions · stock · matériel · étapes par tronçon
            │  (photo + GPS + heure = preuve ; hors ligne ; idempotent)
            ▼
  QUANTITÉS : estimée (GPS) → déclarée (ST / chef d'équipe) → validée (métreur)
            │
            ├──► Attachement client ─► Décompte ─► Échéance client ─► Encaissement
            ├──► Attachement ST ────► Décompte ST ─► Échéance ST ───► Paiement / pour compte
            └──► Coût chantier (MO, matériel, stock, achats) ─► Marge
                                        │
                          GRAND LIVRE (une seule vérité, écritures générées par les gestes)
                                        │
             Tableaux de bord · simulation de trésorerie · réunion mensuelle · archive
```

Règles de liaison (complètent `14` I-01…I-06) :
| Id | Règle |
|---|---|
| L-01 | Un module ne lit jamais les tables d'un autre : il passe par son API publique ou un événement |
| L-02 | Chaque objet métier a un `RecordRef` ; tout lien (pièce jointe, commentaire, tâche, lieu sur la carte) passe par lui |
| L-03 | Un geste terrain publie un événement ; l'argent ne bouge qu'après **validation humaine ou automatique tracée** |
| L-04 | Le **lieu** (projet + PK ou point) et la **date** sont des axes communs à tous les objets : c'est ce qui permet la carte et la fiche du lieu |
| L-05 | Une quantité validée n'est jamais modifiée : on corrige par une nouvelle quantité (comme une contre-passation) |
| L-06 | Chaque montant affiché est cliquable jusqu'aux pièces et aux captures qui le justifient |

## 4. L'archive documentaire

### 4.1 Ce que font les grands (norme ISO 19650 : environnement de données commun)
Quatre états d'un document : **En cours** (travail de l'auteur) → **Partagé** (vérifié, visible par
les autres équipes) → **Publié** (autorisé pour l'usage : exécution, contrat) → **Archivé** (plus actif,
mais consultable et relié). Chaque passage d'état = une vérification ou une autorisation. Les
révisions sont numérotées (P01, P02… en préliminaire ; C01, C02… une fois publié).

### 4.2 Règles HYDRA (simplifiées pour une PME)
| Id | Règle |
|---|---|
| DOC-01 | Trois états visibles seulement : **Brouillon**, **Valide** (en vigueur), **Remplacé / Archivé**. L'état ISO « Partagé » devient la revue « Vu / Validé » existante |
| DOC-02 | Un document = des **révisions** ; on ne remplace jamais un fichier, on ajoute une révision. La dernière valide est affichée, les autres restent consultables |
| DOC-03 | Tout document est rattaché à un objet (`RecordRef`) : marché, OS, attachement, BL, facture, capture, contrat ST… Un document sans objet va dans « À classer » |
| DOC-04 | **Classement automatique** : le dossier se déduit de l'objet (`FolderFilingService` existant) ; l'utilisateur ne choisit pas de dossier |
| DOC-05 | Les pièces d'argent validées (bon de caisse, facture, décompte signé) sont **figées** : empreinte SHA-256 stockée, jamais supprimées, seulement archivées |
| DOC-06 | Recherche plein texte sur le nom, l'objet, le tiers, le projet ; lecture du texte des PDF et OCR des photos de factures plus tard |
| DOC-07 | **Dossier du marché** généré à la demande : toutes les pièces d'un marché ou d'une période (zip + sommaire PDF), pour un litige, un contrôle fiscal ou la réception définitive |
| DOC-08 | Durées de conservation par type de pièce : paramètre du pack pays. **À vérifier** avec un expert-comptable tunisien (Code de commerce, droit fiscal) avant d'activer toute suppression ; par défaut **rien n'est supprimé** |
| DOC-09 | Valeur probante : signature électronique (loi tunisienne 2000-83 sur les échanges électroniques ; TunTrust) pour les bons de paiement et les décharges, plus tard ; d'ici là, photo du papier signé + empreinte |
| DOC-10 | Photos terrain : original conservé, vignette pour l'affichage, métadonnées (GPS, heure, appareil, utilisateur) non modifiables |
| DOC-11 | Fichiers dans un stockage objet (S3 compatible) ; base de données = métadonnées seulement ; sauvegarde des deux (DB-12) |

## Sources (lues le 13/12/2026)
- Procore, lignes de produits : https://www.procore.com/en-au/products
- ISO 19650, états de l'environnement de données commun : https://datadrivenaec.com/insights/common-data-environment-cde-iso-19650-states ·
  https://www.autodesk.com/autodesk-university/article/ISO-19650-Common-Data-Environment-and-Autodesk-Construction-Cloud ·
  https://help.autodesk.com/cloudhelp/ENU/Docs-Files/files/files-naming-standard/Status_Codes.html ·
  https://www.ukbimframework.org/wp-content/uploads/2021/02/Guidance-Part-C_Facilitating-the-common-data-environment-workflow-and-technical-solutions_Edition-1.pdf ·
  https://www.bimcollab.com/en/resources/blog/iso-19650-document-control-bimcollab-twin/
- Liaison Autodesk ↔ Viewpoint Vista (ERP comptable) : https://construction.autodesk.com.au/workflows/construction-software-integrations/viewpoint-vista-connector-by-agave
- ERP BTP, fonctions : https://www.lafabriquedunet.fr/logiciels/gestion/erp/erp-btp-batiment
- Conservation des documents en Tunisie : aucune source juridique ouverte trouvée (article payant :
  https://www.tunisienumerique.com/conservation-des-documents-comptables-quelles-obligations-pour-lentreprise-tunisienne/) → DOC-08 à valider.
