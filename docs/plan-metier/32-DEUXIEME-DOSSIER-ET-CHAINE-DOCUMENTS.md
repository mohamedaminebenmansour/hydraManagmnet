# 32 — Deuxième vrai dossier : la chaîne des documents, ce qu'elle apprend, les questions

> Dossier réel d'un deuxième projet (Google Drive partagé par le porteur du projet, lu le 13/12/2026).
> **Anonymisé** : projet **PRJ-B**, notre société **SOC-A**, titulaire du marché **SOC-B**,
> sous-traitants **ST-1**, **ST-2**, **ST-3**, maître d'ouvrage **MO** (administration régionale agricole),
> bailleur **BAD**. Aucun nom, téléphone, matricule fiscal ou montant de personne n'est recopié ici.
> Complète `26-DOSSIER-REEL-CHANTIER.md` (premier dossier, R1–R24) : on ne répète pas, on ajoute **R25–R44**.

## 1. Le projet en chiffres

| Élément | Valeur |
|---|---|
| Type | Réhabilitation d'un réseau d'eau potable rural (conduites PEHD Ø75–200, ventouses, vidanges, réservoir surélevé RSP, réservoir RSE, 2 brise-charges, ouvrages courants) |
| Marché | ≈ 8,8 M DT TTC, approuvé 08/2024, cofinancé État + BAD |
| Organisation | SOC-B titulaire ; **SOC-A réalise ≈ 70 %** ; 3 sous-traitants de SOC-A |
| Durée | Fin des travaux 04/2026 ; PV de réception provisoire 07/2026 (avec 2 réserves) |
| Fichiers | **1 316 fichiers**, 100 dossiers : 170 bons pour paiement scannés, 150 bons de commande, ≈ 300 JPG de profils « à organiser », DWG + leurs `.bak` |
| Rangement | 6 dossiers : Administratif · Technique · Financier · Attachements-décomptes-métrés · Suivi journalier · Préparation récolement |

Le rangement est **bon** (proche des « dossiers » que HYDRA prévoit, 24). Les problèmes ne viennent pas du
classement mais de la **chaîne** : quel document attend quel autre, qui l'a, quelle version est la bonne.

## 2. La chaîne réelle des documents (reconstituée)

Chaque flèche = « ce document a besoin du précédent ». Entre parenthèses : qui le produit.

```
APPEL D'OFFRES ── cahier des charges, bordereau des prix (MO)
   └─► MARCHÉ approuvé (MO) ─► ORDRES DE SERVICE numérotés par année (MO)
          └─► CONTRATS SOUS-TRAITANTS + annexe prix + planning (SOC-A)
                 └─► PV DE RÉUNION de lancement : qui fait quel profil, quel ouvrage (SOC-A)
ACHATS   demande de prix ─► devis ─► tableau comparatif ─► BON DE COMMANDE (n°, « rectif »)
           └─► BON DE LIVRAISON (fournisseur) ─► PV DE RÉCEPTION des conduites par lot/diamètre
ESSAIS   bétonnage ─► éprouvettes ─► PV d'écrasement 7 j et 28 j par niveau (labo) ; essai de pression des conduites
TERRAIN  pointage ouvriers / engins par ST et par mois ; état du gasoil ; caisse du chef
CONSTAT  PV DE CONSTAT (MO + SOC-B) ─► PROFILS EN LONG actualisés (DWG ─► PDF)
MÉTRÉ    métré par ouvrage (réseau, RSP, RSE, BC1, BC2, ouvrages courants, terrassement)
           + PLAN DE MATÉRIALISATION de l'attachement + page de garde
   └─► ATTACHEMENT n ─► DÉCOMPTE m (m ≠ n !) ─► BORDEREAU D'ENVOI (dépôt chez le MO)
CÔTÉ MO  liste des travaux ─► certificat de paiement ─► DEMANDE D'OUVERTURE DE CRÉDITS
           (part budget de l'État + part BAD, deux imputations) ─► bordereau de transmission
           au service financier ─► paiement
CÔTÉ SOC-A   relevé de partage avec SOC-B (part 70 %, retenues, avances, factures payées pour nous)
           ─► attachements des ST ─► BONS POUR PAIEMENT (3 visas : chef de projet, finance, direction)
           ─► caisse / virement / chèque
CHANGEMENTS  travaux en plus ─► tableau comparatif (marché / exécuté / en plus / en moins)
           ─► note explicative ─► demande de crédit complémentaire (+6,26 %) ─► avenant
FIN      fin des travaux ─► PV DE RÉCEPTION PROVISOIRE avec réserves ─► levée des réserves
           ─► dossier de récolement (profils actualisés, schéma réseau, fichier KML) ─► réception définitive
```

## 3. Ce que ce dossier apprend (R25–R44)

| # | Constat | Déjà dans le plan ? | Ce qu'il faut |
|---|---|---|---|
| R25 | **Numéros différents** : l'attachement 5 est déposé avec le décompte 6 ; le décompte 4 est rangé dans le dossier de l'attachement 3 | Non | Attachement et décompte = deux numéros séparés, **liés** ; HYDRA affiche toujours la paire « Att 5 → Déc 6 » |
| R26 | Le paiement du MO attend une **ouverture de crédits** séparée pour la part État et la part bailleur | Partiel (R2) | Le décompte a un état « crédits demandés / ouverts » par source de financement ; la prévision de trésorerie compte ce délai |
| R27 | SOC-A n'est pas titulaire : **SOC-B encaisse**, puis verse la part de SOC-A (70 %) **moins** les avances, les factures fournisseurs qu'il a payées pour SOC-A, la retenue de garantie 5 % et la retenue 1 % | Oui en principe (16 §5) | Relevé de partage mensuel **automatique** à partir du décompte et des dépenses payées par le partenaire ; « solde SOC-A » visible à tout moment (dans le fichier réel il est **négatif** de plus d'1 M DT au début) |
| R28 | **Travaux en plus** sous pression sociale : 11 km de conduite ajoutés avant tout avenant ; compensés par des quantités en moins ailleurs | Partiel (R6) | Écart par article **marché / exécuté / en plus / en moins** calculé en continu ; alerte quand un article dépasse un seuil ou que le total dépasse un % ; génération du **tableau comparatif** et du brouillon de note explicative |
| R29 | Écarts forts par article : un diamètre +26 %, lit de sable **+116 %**, un autre diamètre −36 % | R6 | Même que R28 ; montrer aussi l'impact sur l'**achat** (commander plus de tubes avant d'être payé) |
| R30 | Les **bons pour paiement** sont écrits à la main, scannés (170) : montant introuvable par recherche | M14 prévu (16 §6) | Confirme M14 : bon numérique, 3 visas dans l'appli ; le PDF signé n'est qu'une copie |
| R31 | Bons de commande « **rectif** », profils « nouveau », « VF », « (1) », « actualisé » | Non | **Versions** dans HYDRA : un document garde son numéro, chaque révision = indice A, B, C ; la dernière version validée est marquée ; les anciennes restent lisibles (31 VER-02) |
| R32 | Mêmes profils rangés à **deux endroits** (« technique » et « préparation récolement ») | Non | Un document existe **une fois** ; il apparaît dans plusieurs dossiers par lien |
| R33 | En-tête de la feuille de caisse copié d'un autre appel d'offres (mauvais intitulé) | Non | Intitulés générés depuis le projet, jamais tapés ; à classer « erreur de modèle » dans le registre des écarts (31 §4) |
| R34 | **Gasoil** remis d'un ST à un autre et aux camions, suivi dans une feuille libre | Partiel (stock) | Mouvement de carburant = mouvement de stock entre « porteurs » (ST, engin, camion) avec deux gestes (envoi / réception, 31 ESP-01) |
| R35 | Pointage des engins **par ST et par mois**, « 26 jours facturés » si le ST part en congé trop tôt | Non | Clauses du contrat ST en **règles** : minimum de jours, congés à annoncer par écrit, présence obligatoire par mauvais temps ; le pointage les applique |
| R36 | Lettre de **réclamation** au ST (congés, intempéries, sable à sa charge car « clé en main », pose mal faite) | Partiel (tickets) | Courrier sortant lié au contrat ST, avec réponse attendue et délai ; historique des réclamations par ST (sans accusation, 31 JUS) |
| R37 | **PV de réunion** : réunion tous les 15 jours avec le chef de chantier, chaque mois avec les ST ; points = actions | Non | Réunion récurrente avec ordre du jour pré-rempli (écarts, retards, réserves) ; chaque point → action avec responsable et date (= ticket TACHE) |
| R38 | Essais béton **7 j et 28 j par niveau** du réservoir, faits par un labo, facturés à part | R19 | Planning automatique des essais depuis la date de coulage ; rappel J+7, J+28 ; résultat < seuil → écart P1 (30) |
| R39 | Réception des conduites en **9 lots**, chaque lot = plusieurs BL + PV fournisseur par diamètre | R11 | Lot de réception regroupant des BL ; quantité reçue par diamètre comparée à la commande et au posé |
| R40 | **PV de réception provisoire** 75 jours après la fin des travaux, avec réserves numérotées | Tickets RESERVE oui | Chaque réserve du PV → ticket RESERVE avec photo avant/après ; compteur jusqu'à la réception définitive ; date limite de la garantie |
| R41 | Dossier de dépôt d'attachement = **toujours la même liste** de pièces (métré, plan de matérialisation, BL, PV réception, essais, PV constat, page de garde) | Non | **Liste de contrôle du dossier** : HYDRA dit ce qui manque avant le dépôt, assemble un seul PDF numéroté et le bordereau d'envoi |
| R42 | Beaucoup de pièces arrivent par **WhatsApp** (photos de fiches d'essai, de devis) | Oui (29, appli terrain) | Partage vers HYDRA depuis WhatsApp (menu « Partager » du téléphone) dans la bonne case |
| R43 | Plans DWG + fichier **KML** du réseau pour le récolement | R21, R23 | Import KML dans la carte (29 MAP) ; le récolement part de la carte |
| R44 | Les courriers du MO sont en **arabe**, nos documents en français | R14 | Modèles bilingues ; recherche dans les deux langues |

## 4. Comment les autres logiciels gèrent la chaîne des documents

| Logiciel / norme | Idée | Pour HYDRA |
|---|---|---|
| **ISO 19650 (environnement commun de données)** | Chaque document passe par 4 états : en cours → partagé → publié → archivé ; passer d'un état à l'autre demande une validation | GARDER, simplifié : **Brouillon → Vérifié (interne) → Envoyé (au MO / au ST) → Accepté → Archivé** ; « Refusé » renvoie en Brouillon avec motif |
| **Procore (submittals)** | « **Ball in court** » : on voit toujours qui doit agir maintenant ; étapes en série ou en parallèle | GARDER : chaque document affiche « chez qui » et depuis combien de jours (alimente « Mes actions », 30) |
| **Autodesk Docs (reviews)** | Circuits de validation de 1 à 6 étapes, modèles réutilisables, export du rapport de revue | GARDER : modèles de circuit par type (métré : conducteur → chef de projet ; bon pour paiement : chef de projet → finance → direction) |
| **Oracle Aconex** | Registre unique, courrier relié aux documents, **journal non modifiable**, transmissions tracées | GARDER : le **bordereau d'envoi** devient une « transmission » générée par HYDRA, avec la liste des pièces et leur version ; la décharge (tampon) photographiée ferme la transmission |

Ce qu'aucun de ces logiciels ne fait et que HYDRA doit faire : la **paire attachement/décompte**,
les **crédits du MO** par source de financement, le **partage avec le titulaire**, et le dossier en arabe.

## 5. Fonctions proposées (verdicts)

| Fonction | Verdict | Priorité |
|---|---|---|
| F1 Chaîne attachement : liste de contrôle des pièces + PDF assemblé + bordereau d'envoi | AJOUTER | Haute — c'est le travail mensuel le plus long du bureau |
| F2 États de document + « chez qui » + versions A/B/C | AJOUTER | Haute |
| F3 Écart marché / exécuté par article en continu + tableau comparatif | AJOUTER | Haute — c'est l'argent des avenants |
| F4 Suivi « crédits demandés / ouverts » par source de financement | AJOUTER | Moyenne |
| F5 Relevé de partage automatique avec le titulaire | GARDER (16) | Haute pour SOC-A |
| F6 Bon pour paiement numérique 3 visas | GARDER (16 M14) | Haute |
| F7 Clauses du contrat ST en règles (pointage, congés, intempéries) | AJOUTER | Moyenne — VALIDER D'ABORD avec les patrons |
| F8 Réunions récurrentes → actions | AJOUTER | Moyenne |
| F9 Planning des essais béton 7 j / 28 j | AJOUTER | Basse (simple, utile) |
| F10 Gasoil = stock entre porteurs | AJOUTER | Moyenne |
| F11 Réserves du PV provisoire → tickets + compte à rebours garantie | GARDER (tickets) | Moyenne |
| F12 Lecture automatique (OCR) des 170 bons scannés pour reprendre l'historique | REPORTER, puis **mis de côté par D160** (pas d'OCR) | L'historique reste en PDF |
| F13 Lecture des DWG dans HYDRA | REPORTER | Exporter en PDF suffit (R23) |

Règles d'ingénierie : documents en ajout seul (22 DB-05) ; une pièce = un fichier unique référencé
plusieurs fois ; pas de document réel dans le dépôt (CLAUDE.md).

## 6. Questions à poser (français · arabe · anglais)

Je n'ai pas les réponses. Les poser aux **ingénieurs** (I) et aux **patrons** (P).

| # | Pour | Français | العربية | English |
|---|---|---|---|---|
| Q1 | I | Pourquoi le numéro du décompte est-il différent de celui de l'attachement ? Est-ce toujours +1 ? | علاش رقم الكشف (décompte) يختلف على رقم الـ attachement ؟ ديما يزيد بواحد ؟ | Why is the payment statement number different from the attachment number? Is it always +1? |
| Q2 | I | Quelles pièces sont **obligatoires** dans un dossier d'attachement ? Y a-t-il une liste écrite du MO ? | شنوّة الوثائق الإجبارية في ملف الـ attachement ؟ فمّا قائمة مكتوبة من الإدارة ؟ | Which documents are mandatory in an attachment file? Does the client have a written list? |
| Q3 | I | Combien de fois un attachement est-il **refusé** ou corrigé avant d'être accepté ? Pour quelles raisons ? | قدّاش من مرّة يترفض ولاّ يتصلّح الـ attachement قبل ما يتقبل ؟ علاش ؟ | How many times is an attachment rejected or corrected before it is accepted? Why? |
| Q4 | P | Entre le dépôt du décompte et l'argent sur le compte, combien de jours en moyenne ? Quelle étape est la plus lente ? | من نهار إيداع الكشف حتى توصل الفلوس للحساب، قدّاش من نهار في المعدل ؟ شنيّة المرحلة الأبطأ ؟ | From filing the statement to money in the bank, how many days on average? Which step is slowest? |
| Q5 | P | Le partage avec le titulaire (70 %) : qui calcule le relevé, chaque combien, et qui le signe ? | التقسيم مع صاحب الصفقة (70 %) : شكون يحسب الكشف، كل قدّاش، وشكون يمضي عليه ? | Sharing with the main contractor (70 %): who calculates the statement, how often, and who signs it? |
| Q6 | P | Les factures que le titulaire paie pour vous : comment vous les recevez et comment vous vérifiez ? | الفواتير اللي يخلّصها صاحب الصفقة في بلاصتكم : كيفاش توصلكم وكيفاش تثبتوا فيها ؟ | Invoices the main contractor pays for you: how do you receive and check them? |
| Q7 | I | À partir de quel % d'écart sur un article faut-il prévenir le MO ou demander un avenant ? | من قدّاش % فرق في فصل لازم نعلموا الإدارة ولاّ نطلبوا ملحق (avenant) ? | From what % of difference on an item must the client be told or an amendment requested? |
| Q8 | P | Faites-vous des travaux en plus **avant** l'accord écrit ? Qui décide, et comment c'est tracé ? | تخدموا أشغال زايدة **قبل** الموافقة الكتابية ؟ شكون يقرّر وكيفاش تتسجّل ؟ | Do you do extra work **before** written approval? Who decides and how is it recorded? |
| Q9 | P | Le bon pour paiement : les 3 visas sont-ils toujours obligatoires ? Montant au-dessous duquel un seul visa suffit ? | الـ bon pour paiement : الـ 3 إمضاءات ديما إجبارية ؟ تحت أي مبلغ تكفي إمضاء واحدة ? | Payment order: are the 3 approvals always required? Below what amount is one enough? |
| Q10 | P | Contrat ST : le minimum de 26 jours d'engin, les congés, la présence par mauvais temps — c'est dans tous les contrats ? | عقد المناولة : الـ 26 يوم متاع الماكينة، العطل، الحضور وقت الطقس الخايب — موجودين في العقود الكل ? | Subcontract: the 26-day machine minimum, leave, presence in bad weather — in every contract? |
| Q11 | I | Le gasoil donné aux ST : il est déduit de leur paiement ? À quel prix ? | المازوط اللي يتعطى للمناولين : يتنقص من خلاصهم ؟ بقدّاش ؟ | Fuel given to subcontractors: is it deducted from their payment? At what price? |
| Q12 | I | Les réserves du PV provisoire : qui les lève, en combien de temps, et comment le MO confirme ? | التحفّظات في محضر الاستلام الوقتي : شكون يرفعها، في قدّاش من وقت، وكيفاش الإدارة تأكّد ? | Reservations in the provisional acceptance: who clears them, how fast, how does the client confirm? |
| Q13 | I | Quelle version d'un profil est la bonne quand il y a « nouveau », « VF », « actualisé » ? Qui décide ? | أيّا نسخة من الـ profil هي الصحيحة كي يكون فمّا « nouveau » و« VF » و« actualisé » ؟ شكون يقرّر ? | Which profile version is correct when there are "new", "final" and "updated"? Who decides? |
| Q14 | P | Accepteriez-vous que chaque document montre « chez qui » il est et depuis combien de jours ? | تقبلوا كل وثيقة تبيّن « عند شكون » هي ومن قدّاش من نهار ? | Would you accept every document showing who holds it and for how many days? |
| Q15 | P | Combien d'heures par mois prend la préparation d'un dossier d'attachement aujourd'hui ? | قدّاش من ساعة في الشهر ياخذ تحضير ملف الـ attachement توّا ? | How many hours a month does preparing an attachment file take today? |

Q15 est la plus importante : elle mesure le gain réel de F1 (« faire gagner du temps », 27).

## 7. Décisions proposées

- **D78** Attachement et décompte : deux numéros, une paire liée.
- **D79** États de document Brouillon → Vérifié → Envoyé → Accepté → Archivé, avec « chez qui » et versions A/B/C.
- **D80** Liste de contrôle et assemblage du dossier d'attachement (F1) en priorité haute.
- **D81** Écart marché / exécuté par article calculé en continu ; tableau comparatif généré.
- **D82** Décompte suivi jusqu'à l'ouverture des crédits par source de financement.

## Sources

- États ISO 19650 : [NBS, Common Data Environments](https://www.thenbs.com/knowledge/common-data-environments) ; [Autodesk, ISO 19650 CDE et ACC](https://www.autodesk.com/autodesk-university/article/ISO-19650-Common-Data-Environment-and-Autodesk-Construction-Cloud-2021) ; [UCL, revue](https://discovery.ucl.ac.uk/id/eprint/10186260/1/240129_SLR_con_in_published.pdf)
- Procore : [séquentiel / parallèle](https://support.procore.com/faq/whats-the-difference-between-sequential-and-parallel-approval-in-the-submittal-workflow) ; [ball in court](https://support.procore.com/products/online/user-guide/project-level/submittals/tutorials/change-the-ball-in-court-on-a-submittal)
- Autodesk : [Review and Approve Files](https://help.autodesk.com/cloudhelp/ENU/Docs-Reviews/files/Reviews_Review_and_Approve.html) ; [workflows RFI / submittals](https://www.autodesk.com/blogs/construction/rfi-submittal-review-workflows-autodesk-build/)
- Aconex : [Oracle Aconex](https://www.oracle.com/construction-engineering/aconex/) (page du fournisseur)
- Groupements / coentreprises : [Moss Adams](https://mossadams.com/articles/2022/09/construction-joint-venture-considerations) ; [CMiC](https://cmicglobal.com/resources/article/Protect-Your-Bottom-Line-Joint-Venture-Accounting-Best-Practices)
- Marchés publics Tunisie : décret 2014-1039 en cours de révision ([Business News](https://businessnews.com.tn/?p=1431029)) — délais de paiement et intérêts moratoires **à vérifier** dans le texte officiel.
