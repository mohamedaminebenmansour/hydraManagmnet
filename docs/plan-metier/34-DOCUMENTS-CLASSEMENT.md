# 34 — Documents : un seul registre, classé par attributs

Suite de `32` (chaîne des documents, R25–R44) et `33` (ce qu'on construit). Ici : **comment
ranger et retrouver** tous les documents de tous les projets, et ce qu'il faut changer dans
HYDRA. Recherche du 13/12/2026 (sources en fin de page).

## 1. Ce que font les grands logiciels du BTP

| Logiciel / norme | Idée principale | Ce qu'on prend |
|---|---|---|
| **ISO 19650** (CDE) | Chaque document a un **identifiant unique** construit selon une convention écrite (projet, émetteur, zone, type, rôle, numéro) ; statut et révision sont des **attributs**, pas une partie du nom. Quatre états : en cours → partagé → publié → archivé. Les champs varient par pays. | Numéro unique automatique ; statut et révision séparés ; cycle de vie |
| **Procore** | Modèle de dossiers **par défaut** copié sur chaque projet ; mais pour les documents suivis, **attributs plutôt que dossiers** : un dossier oblige un document à vivre à un seul endroit ; les « vues enregistrées » remplacent les dossiers ; les droits suivent les attributs (type, statut). Convention de nommage fixée **avant** le premier envoi. | Dossiers = vues ; droits par type ; règles avant envoi |
| **Autodesk Docs** | Convention de nommage imposée par dossier ; un fichier non conforme va dans une **zone d'attente** ; circuits de visa avec statuts par document. | Zone « à classer » ; visa par type |
| **Oracle Aconex** | **Registre** : n° de document, révision, titre, type, statut ; **transmissions** (ce qui a été envoyé, à qui, quand) ; alerte quand une partie travaille sur une révision dépassée. | Registre + journal d'envoi |

**Conclusion** : tous convergent vers **un registre unique de documents décrits par des
attributs**, les dossiers n'étant qu'une façon de les afficher. Personne ne range « la
vérité » dans l'arborescence.

## 2. Ce qu'HYDRA a aujourd'hui (lu dans le code)

| Existant | Bon | Problème |
|---|---|---|
| Table `document` + `document_revision` + tags (V10) | Registre unique, révisions, statuts `DRAFT…ARCHIVED` | `folder_id not null` : le dossier est obligatoire, donc le classement **est** le dossier |
| Modèle de dossiers `01_ADMIN … 08_SST` (V8, V9, V46) | Arborescence familière, copiée par projet | Créée par 4 modules (`cash`, `document`, `project`, `stock` — `IMPACT-MAP.md`) |
| `document_id` dans BC, BL, factures, paiements, tickets | Les modules pointent vers le registre | **Plusieurs sans clé étrangère** (« validé par l'application ») : lien cassé possible |
| `ticket_attachment` (V49) | — | Second circuit de fichiers, hors registre |
| Droits par dossier (`folder_access`, V15) | — | Un document confidentiel déplacé change de droits sans le vouloir |
| `on delete cascade` vers les révisions | — | Contraire à « on ne supprime jamais » (`31`, VER-01) |

## 3. Le modèle cible

**Règle unique : tout fichier entré dans HYDRA est une révision d'un document du registre.**
Photo de chantier, PDF de BC, scan de BP, plan, PV : même table, même stockage, mêmes droits.
Les modules (achat, caisse, ticket, processus) **référencent** un document ; ils ne stockent
jamais de fichier eux-mêmes.

### 3.1 Les attributs d'un document

| Attribut | Exemple | Obligatoire |
|---|---|---|
| Numéro (généré) | `PRJB-SOCA-BC-0042` | oui, automatique |
| Projet | PRJ-B | oui (sauf documents de société) |
| Type | Bon de commande | oui |
| Lot / zone | Lot 2 – Station de pompage | selon le type |
| Émetteur | SOC-A, MO, ST-3, fournisseur | oui |
| Titre | BC gravier 15/25 | oui |
| Date du document | 12/11/2026 | oui |
| Statut | brouillon · en visa · approuvé · rejeté · remplacé · archivé | oui (`DocStatus` existant) |
| Révision | A, B, C… ou 0, 1, 2 | automatique |
| Confidentialité | normale · finance · direction | déduite du type |
| Lien métier | BC n°42, ticket n°17, mouvement de caisse | facultatif, avec clé étrangère |
| Empreinte du fichier (SHA-256) | — | automatique : même fichier envoyé deux fois = averti |

Le **numéro** est le seul identifiant humain. Il ne contient ni statut ni révision (ISO 19650).
Compteur par (société, projet, type), sans trou (DB-07).

### 3.2 Le catalogue des types

Configurable par société, livré pré-rempli à partir des trois dossiers réels (`28`, `32`, `33`).
Chaque type porte ses règles : champs obligatoires, confidentialité, circuit de visa,
**dossier d'affichage par défaut**, durée de conservation.

| Famille | Types (exemples) | Dossier par défaut | Confidentialité | Visa |
|---|---|---|---|---|
| Marché | Marché, CPS, CCAP, avenant, OS | 01_ADMIN | normale | non |
| Technique | Plan, note de calcul, BPU/DQE, fiche technique | 02_TECH | normale | oui (révisions) |
| Exécution | Rapport journalier, PV de réunion, PV de constat, photo | 03_EXEC | normale | non |
| Qualité | PV d'essai, rapport labo, PV de réception | 04_QUAL | normale | oui |
| Achat | Demande, BC, BL, facture fournisseur | 05_ACHAT | finance | BC : oui |
| Finances | Attachement, décompte, situation ST, ordre de paiement / BP, caution | 06_FIN | finance | oui (3 visas, `33` K3) |
| HSE | Plan HSE, accident, formation | 07_HSE | normale | non |
| Sous-traitance | Contrat ST, attachement ST | 08_SST | finance | oui |

### 3.3 Les dossiers deviennent des vues

- L'arborescence `01_ADMIN…08_SST` **reste à l'écran** : c'est ce que les gens connaissent.
  Mais elle est **calculée** depuis le type (et le lot), plus saisie.
- Un document apparaît aussi dans d'autres vues : « mes documents à viser », « tout le lot 2 »,
  « tous les BC de PRJ-B non facturés », « documents remplacés ».
- Un document sans type va dans **« À classer »** (idée Autodesk) ; il n'est visible que de
  son auteur et du responsable documents jusqu'au classement.

### 3.4 Droits

Les droits viennent de **trois choses** : appartenance au projet + confidentialité du type +
rôle. Plus de droits par dossier. Déplacer un document ne change jamais qui le voit.

### 3.5 Cycle de vie et conservation

- Nouvelle version d'un fichier = **nouvelle révision du même document**, jamais un nouveau document.
- Les révisions remplacées restent lisibles, marquées « remplacé » (Aconex : alerte si on
  travaille sur une révision dépassée).
- **Aucune suppression** : archiver. Conservation 10 ans pour les pièces comptables
  (`31`, VER-01). Erreur d'envoi → révision « annulée » avec motif (`31`, JUS).

### 3.6 Stockage

- Clé de stockage : `org/<org_id>/doc/<document_id>/<revision_id>` — **jamais le nom du
  fichier** (il change, il contient des accents et des espaces).
- Seau privé, liens de lecture signés à durée courte ; envoi direct au-delà de 5 Mo (PERF-08).
- Photos : vignette générée ; date et position GPS conservées si l'application mobile les donne.

### 3.7 Journal d'envoi (plus tard)

Ce qui a été remis au maître d'ouvrage, au BET, à un sous-traitant : quel document,
quelle révision, quand, par quel moyen, accusé de réception. Utile pour les litiges.
**Pas dans la démo.**

## 4. Passage de l'existant à la cible (sans tout casser)

Méthode « étendre puis contracter » (`docs/core/MODULE-RULES.md`, MOD-10) : on ajoute,
on bascule, puis seulement on retire.

| Étape | Changement | Risque |
|---|---|---|
| DOC-1 | Ajouter `number`, `project_id`, `lot`, `issuer`, `doc_date`, `confidentiality`, `sha256` ; table `doc_type` (catalogue) ; compteur de numéros | Nul : ajout seul |
| DOC-2 | Remplir les nouveaux champs pour les documents existants (type → famille → dossier) | Script vérifiable, réversible |
| DOC-3 | Clés étrangères manquantes sur tous les `document_id` (après contrôle des liens orphelins) | Faible si contrôle d'abord |
| DOC-4 | `ticket_attachment` → documents du registre (copie, puis lecture depuis le registre) | Moyen : tester les tickets |
| DOC-5 | Un seul service `document` crée les dossiers ; `cash`, `project`, `stock` l'appellent | Moyen : 3 modules |
| DOC-6 | Droits par type + projet ; `folder_access` en lecture seule puis retiré | Moyen : tester les rôles |
| DOC-7 | `folder_id` facultatif ; arborescence calculée | Après DOC-1…6 |
| DOC-8 | Remplacer `on delete cascade` par interdiction de suppression | Faible |

Chaque étape = une branche, une PR, avec la section « Impact » (`docs/core/CHANGE-IMPACT.md`).

## 5. Décisions proposées

| # | Décision |
|---|---|
| D89 | Tout fichier est une révision d'un document du registre ; aucun module ne stocke de fichier |
| D90 | Classement par attributs ; les dossiers sont des vues calculées |
| D91 | Numéro unique automatique sans statut ni révision ; compteur sans trou |
| D92 | Droits = projet + confidentialité du type + rôle ; plus de droits par dossier |
| D93 | Aucune suppression de document ni de révision ; archivage et annulation motivée |
| D94 | Catalogue de types configurable par société, pré-rempli depuis les dossiers réels |

## 6. Questions pour le propriétaire et les ingénieurs

| # | Français | العربية | English |
|---|---|---|---|
| Q27 | Qui donne aujourd'hui un numéro aux documents (BC, PV, plans) ? Le maître d'ouvrage impose-t-il un format ? | شكون يعطي اليوم نومرو للوثائق (BC، PV، المخططات)؟ صاحب المشروع يفرض شكل معيّن؟ | Who numbers documents today (POs, minutes, drawings)? Does the client impose a format? |
| Q28 | Quels documents ne doivent **pas** être vus par le chef de chantier ? | شنوّة الوثائق اللي ما لازمش يشوفها رئيس الحضيرة؟ | Which documents must the site manager **not** see? |
| Q29 | Comment envoyez-vous les documents au maître d'ouvrage et au BET (papier, mail, WhatsApp) ? Gardez-vous une preuve ? | كيفاش تبعثو الوثائق لصاحب المشروع ومكتب الدراسات (ورق، إيميل، واتساب)؟ تحتفظو بإثبات؟ | How do you send documents to the client and engineering office (paper, email, WhatsApp)? Do you keep proof? |
| Q30 | Un plan modifié : gardez-vous l'ancienne version ? Qui décide qu'elle est remplacée ? | كي يتبدّل مخطط: تحتفظو بالنسخة القديمة؟ شكون يقرر إنها تبدّلت؟ | When a drawing changes, do you keep the old version? Who decides it is superseded? |

## Sources

- [Autodesk — ISO 19650 naming standard template](https://help.autodesk.com/cloudhelp/ENU/Docs-Files/files/files-naming-standard/ns-set-up/ns-import/Naming_Standard_Template.html)
- [UK BIM Framework — National Annex guidance (ISO 19650-2)](https://www.cdbb.cam.ac.uk/files/national_annex_guidance.pdf)
- [Designing Buildings — File naming conventions](https://www.designingbuildings.co.uk/wiki/File%20naming%20conventions)
- [Procore — Standard project folder structure](https://v2.support.procore.com/product-manuals/documents-project/tutorials/create-a-standard-project-folder-structure-for-the-documents-tool/)
- [Procore — Document organization and saved views](https://support.procore.com/products/online/user-guide/project-level/document-management/document-management-getting-started-guide/document-organization-and-saved-views)
- [Procore — Construction document control](https://www.procore.com/library/construction-document-control)
- [Autodesk Docs — Naming standards](https://help.autodesk.com/cloudhelp/ENU/BIM360D-Document-Management/files/common-data-environment/Set_Up_Common_Data_Environment.html)
- [Oracle — Aconex document fields playbook](https://www.oracle.com/ce-help/playbook/pl04-setting-up-your-document-fields/)
- [Oracle — Four principles of document revision management](https://www.oracle.com/construction-engineering/aconex/four-principles-of-document-revision-management/)
