# 23 — Pourquoi les logiciels de chantier échouent, et les dangers pour HYDRA

Version 1.0 — 13/12/2026. Statut : **à lire avant toute tranche (`21` §3)**.
Question du gérant : pourquoi des entreprises essaient une application ou un ERP, puis reviennent à
WhatsApp et Excel ? Pour chaque cause : pourquoi certains logiciels réussissent là où d'autres
échouent, puis la règle HYDRA qui en découle.

Prudence sur les chiffres : les « 60–70 % d'ERP en échec » circulent sans source primaire claire.
Les études académiques sur les PME (Afrique australe, Jordanie) donnent 40–90 % selon la définition
d'« échec ». Le message est solide, le chiffre exact ne l'est pas.

---

## 1. Le scénario d'abandon (toujours le même)

1. Le gérant achète ou fait développer un logiciel « complet ».
2. Le bureau saisit pendant 1 à 3 mois ; le terrain ne saisit pas (ou en retard, ou faux).
3. Les chiffres du logiciel ne correspondent plus à la réalité ; on garde Excel « pour vérifier ».
4. Excel devient la vérité, le logiciel une double saisie.
5. WhatsApp reste le vrai canal du chantier, parce qu'il est **instantané, gratuit, déjà installé, sans formation**.
6. Abandon silencieux : personne ne décide d'arrêter, tout le monde arrête.

**Conclusion : l'échec n'est presque jamais technique. C'est la saisie qui meurt.** Tout le reste de ce
document vise à ce que la saisie ne meure pas.

## 2. Les 16 causes, ce qui fait la différence, et la règle HYDRA

| # | Cause d'abandon | Ce que font ceux qui réussissent | Règle HYDRA |
|---|---|---|---|
| C1 | **Celui qui saisit ne gagne rien** (la donnée sert la direction) | Raken, Fieldwire : l'outil fait d'abord gagner du temps **à celui qui saisit** (rapport journalier fait pour lui, plans dans sa poche) | Chaque saisie rend un service immédiat à celui qui saisit (`ADOPTION.md` levier 1, AD-2). Une saisie qui ne sert qu'au bureau est interdite tant qu'elle n'a pas de retour pour le terrain |
| C2 | **Trop compliqué / trop long à apprendre** | Fieldwire : prise en main en minutes, mobile d'abord ; Procore réputé plus lourd | Budget de clics (DS-03), test « sans lire » (DS-11), Mode Terrain sans tableau ni clavier |
| C3 | **Logiciel générique, pas fait pour le BTP** (pas d'attachement, de retenue de garantie, de décompte, de situation) | Les ERP BTP spécialisés gagnent ; les généralistes « personnalisés » échouent | Le métier tunisien est dans le cœur : décret 2014-1039, RS, TVA suspendue, El Fatoora, attachement → décompte (`09`, `15`) |
| C4 | **Mauvaise taille** (outil de grande entreprise pour une PME de 20 personnes) | Choisir l'outil de sa taille ; un outil **étroit et bien fait** est utilisé | Packs Solo / Bureau / PME ; modules activables ; rien d'obligatoire qui ne sert pas |
| C5 | **Démarrage « big bang »** (tout le monde, tous les modules, le même jour) | Déploiement par phases, un usage à la fois, un chantier pilote | Tranches par rôle (`21` §3) ; un chantier pilote ; un rôle à la fois |
| C6 | **Reprise des données sous-estimée** (20–30 % du coût d'un projet ERP selon les intégrateurs) | Import guidé avec aperçu et correction | Import Excel en 3 étapes avec aperçu (`VIEWS-RULES.md`) ; « mêmes chiffres que `analyse.py` » comme porte |
| C7 | **Le terrain n'a pas de réseau** | Hors ligne réel (Fieldwire, Raken) ; Procore hors ligne limité aux éléments déjà ouverts | PWA hors ligne avec file d'attente (FE-09) ; tout écran Terrain marche sans réseau |
| C8 | **Peur de la surveillance** (GPS, contrôle) | Présenter la donnée comme **protection** de l'ouvrier | « Bouclier, pas espion » (DS-08) ; GPS seulement à la saisie (D52) |
| C9 | **Personne n'en est responsable** (pas de « propriétaire » interne) | Un champion interne nommé, avec du temps | À l'installation : un « référent HYDRA » nommé ; tableau d'adoption pour lui (`ADOPTION.md` §6) |
| C10 | **Formation insuffisante** | Démonstrations, formation courte sur le vrai travail | Formation de 15 min par rôle sur ses vraies tâches ; aide intégrée en image ; mode démo avec données exemple |
| C11 | **Écart conception / réalité** (le logiciel suppose des processus que l'entreprise n'a pas) — cas jordanien | Partir des pratiques réelles, pas des « bonnes pratiques » importées | Contrôles OFF/INFO/WARN/BLOCK réglables ; workflow paramétrable ; rien de bloquant par défaut |
| C12 | **Le logiciel ne correspond plus à la réalité** (données en retard) | Saisie au moment de l'action, sur place | Saisie au moment (photo, présence), pas en fin de mois ; alerte « en retard » visible |
| C13 | **Double saisie** (logiciel + Excel + WhatsApp) | Une seule saisie, réutilisée partout | Un geste = toutes les écritures (`16`) ; export Excel au lieu de ressaisie ; lien WhatsApp vers la fiche |
| C14 | **Coût et licence par utilisateur** pour des ouvriers et ST | Plan gratuit pour le terrain (Fieldwire) | Utilisateurs terrain et espace ST gratuits ; on facture l'entreprise, pas le nombre de bras |
| C15 | **Lenteur** (écrans qui chargent, téléphone ancien) | Applications légères | PERF-11 : écran Terrain ≤ 100 Ko, 3G ; vignettes d'abord |
| C16 | **Perte de confiance après une erreur de chiffre** | Traçabilité, pouvoir expliquer chaque montant | Chaque chiffre est cliquable jusqu'à ses pièces ; contrôles de nuit ; correction par contre-passation, jamais d'effacement |

## 3. Pourquoi WhatsApp gagne, et comment vivre avec

| WhatsApp a | WhatsApp n'a pas | HYDRA |
|---|---|---|
| Instantané, gratuit, installé, zéro formation | Statut (fait / pas fait), lien au chantier, au PK, au marché | Chaque capture est rattachée au lieu, à l'étape, au montant |
| Photo + voix en 2 touchers | Recherche fiable ; la preuve se perd dans 500 messages | Carte du projet + fiche du lieu (`PROJECT-MAP.md`) |
| Tout le monde y est | Séparation du formel et du bavardage — les juges acceptent pourtant ces messages comme preuve, et une discussion WhatsApp peut même former un contrat | Notifications formelles (ordre de service, réserve, réception) **dans HYDRA**, avec accusé de lecture |
| | Propriété des données (téléphone perdu = historique perdu) | Données de l'entreprise, sauvegardées |

Règle : **ne pas combattre WhatsApp**. HYDRA envoie un lien vers la fiche dans WhatsApp, reçoit les
notifications par WhatsApp (D54), et garde la vérité.

## 4. Les dangers pour HYDRA (registre des risques)

| # | Danger | Probabilité | Impact | Parade |
|---|---|---|---|---|
| X1 | Construire 36 branches avant le premier utilisateur terrain | Haute | Fatal | Tranches par rôle (D48) ; T3 = terrain avant 3 mois |
| X2 | Développeur seul + GLM, code qui grossit sans règles | Haute | Haute | Règles `22` en CI ; skill `hydra-code` ; revue `review-branch` |
| X3 | Les chiffres de HYDRA diffèrent d'Excel une seule fois | Moyenne | Fatal (confiance) | `analyse.py` = référence ; tests sur fichiers réels ; contrôles de nuit |
| X4 | Le terrain ne saisit pas | Haute | Fatal | C1, C2, C7, C8 ; mesurer la part des dépenses saisies au jour J |
| X5 | Mauvaise connexion / téléphones anciens | Haute | Haute | PWA légère hors ligne ; Q29 à poser avant T3 |
| X6 | Fuite de données entre entreprises (SaaS) | Faible | Fatal | RLS + tests d'isolation (DB-01, DB-10) |
| X7 | Perte de données (serveur, fichiers) | Faible | Fatal | Sauvegarde + restauration testée (DB-12) ; stockage objet |
| X8 | Changement de loi (décret 2014-1039 en révision, attendu début 2027 ; loi 9-2025) | Certaine | Moyenne | Paramètres datés, pipeline de règles (BE-11) |
| X9 | Trop de contrôles bloquants → contournement par WhatsApp | Moyenne | Haute | WARN avant BLOCK (DS-09) ; BLOCK seulement sur l'argent |
| X10 | Le gérant veut tout, tout de suite (dérive du périmètre) | Haute | Haute | Colonnes NOW / LATER / NEVER de `01` ; une tranche à la fois |
| X11 | Dépendance à un seul client pilote | Moyenne | Moyenne | 2 entreprises pilotes dès T4 ; pack pays |
| X12 | Licences tierces (cartes, WhatsApp, signature TunTrust) qui changent de prix | Moyenne | Moyenne | Adaptateurs (port/adapter) ; carte libre (MapLibre + OSM) |
| X13 | L'outil est vu comme un outil de contrôle du gérant contre ses équipes | Moyenne | Haute | Chaque rôle a « Mon … » d'abord ; preuves qui protègent l'employé |
| X14 | Données personnelles (CIN, salaires, photos de personnes) | Moyenne | Moyenne | Classes de données ; salaires du ST privés ; loi tunisienne 2004-63 sur les données personnelles à vérifier avant T7 |

## 5. Indicateurs qui disent si HYDRA est en train d'échouer

À afficher chaque semaine au gérant et au référent :
- part des dépenses saisies **le jour même** (cible ≥ 80 % après T3) ;
- utilisateurs actifs par rôle sur 7 jours (un rôle à zéro = alarme) ;
- nombre de lignes encore tenues en Excel à côté (déclaratif, baisse attendue) ;
- délai entre l'action terrain et sa validation au bureau ;
- écarts de chiffres HYDRA vs Excel de contrôle (cible 0).

## Sources (lues le 13/12/2026)
- Échecs d'ERP dans le BTP (blogs d'intégrateurs, chiffres à prendre avec prudence) :
  https://www.gbq.com/resources/why-erp-implementations-fail-in-construction-how-to-succeed ·
  https://advaiya.com/construction-erp-implementations-fail-dynamics-365-business-central/ ·
  https://planyard.com/blog/why-small-contractors-dont-need-construction-erp ·
  https://projectsnext.ai/blog/erp-implementation-for-contractors-the-phased-approach-that-actually-works
- PME en Afrique australe (formation, réseau, implication des utilisateurs) : https://revistas.uminho.pt/index.php/ijispm/article/view/3841
- Écart conception / réalité, Jordanie : https://www.gdi.manchester.ac.uk/research/publications/di/di-wp45/
- PME sud-africaines, cadre de réussite : https://open.uct.ac.za/handle/11427/20559
- Fieldwire vs Procore (source éditeur) : https://www.fieldwire.com/blog/fieldwire-vs-procore-comparison/ · https://www.fieldwire.com/blog/procore-alternatives/
- Adoption terrain, étude Dodge : https://nrca.net/RoofingNews/dodge-study-finds-worker-acceptance-challenges-construction-technology-adoption.5-29-2018.6813/Details/Story
- WhatsApp et litiges sur chantier : https://constructionmanagement.co.uk/should-we-use-whatsapp-for-site-communications/ ·
  https://ts-p.co.uk/insights/should-we-use-whatsapp-for-site-communications/ ·
  https://www.pinsentmasons.com/en-gb/out-law/analysis/construction-companies-risks-electronic-communications
