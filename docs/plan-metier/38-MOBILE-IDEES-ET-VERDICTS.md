# 38 — Les idées pour le mobile : recherche et verdict, maintenant ou plus tard

> **24/12/2026** : idées et raisons. Le plan actuel de l'application, avec la table de ce qu'il remplace ici, est dans le dépôt `hydra_v0`, `docs/PLAN.md` (§6). Ce que le serveur répond : `docs/modules/terrain-mobile.md` §0.

Date : 13/12/2026. Suite de `37` (hors ligne, synchronisation). Les idées du propriétaire,
une par une : ce que font les autres, ce qu'il faut en garder, **quand** le faire.
Sources en fin de page.

## 0. Le verdict en une table

| # | Idée | Verdict | Quand |
|---|---|---|---|
| I-1 | Voix envoyée du chantier, écoutée au bureau | **Oui**, déjà dans l'application ; régler la qualité et le suivi au bureau | **V1** |
| I-2 | Photos de bonne qualité pour voir le problème | **Oui, et corriger d'abord** : aujourd'hui 640 px à 70 % (trop petit) ; plusieurs photos guidées | **V1** |
| I-3 | Vidéo | Oui, **courte et compressée**, envoi quand le réseau le permet | **V1** (limitée) |
| I-4 | Compression | Oui, règles par type de média (§3) | **V1** |
| I-5 | GPS et heure | Oui (`37` OFF-05, OFF-06) ; ajouter la détection de position simulée | **V1** |
| I-6 | Deux modes : Chantier (sans écrire) et Gestion | **Oui** ; le mode vient du rôle, même application | **V1** Chantier ; **V2** Gestion |
| I-7 | Présence ouvriers, engins, carburant | Oui, en tapant des noms et en photographiant compteur et ticket ; **pas** de suivi GPS des ouvriers | **V1** |
| I-8 | Le sous-traitant voit son argent | **Oui, priorité** : ce qui lui est dû, payé, retenu. C'est ce qui le fait utiliser l'application | **V1** (lecture) |
| I-9 | Alerte de fin de location d'engin | Oui | **V2** |
| I-10 | Paie des ouvriers du sous-traitant, gestion complète du sous-traitant | Utile pour la diffusion, mais c'est **son** métier et des données sociales | **V3**, version simple |
| I-11 | Carnet de contacts par zone (mécanicien, citerne, pneus) | **Bonne idée, peu coûteuse** | **V2** |
| I-12 | La voix devient des données (IA, darija) | Oui pour l'avenir ; **commencer maintenant à collecter proprement** | Collecte **V1** ; IA **mise de côté par D160** (20/12/2026) |
| I-13 | Le propriétaire donne des ordres sur la carte | **Oui, fort** | **V2** (une version « envoie-moi une photo de ce point » possible en fin de V1) |
| I-14 | Diffusion : le propriétaire montre aux autres propriétaires | Oui, mais le levier le plus fort est le **sous-traitant** qui travaille pour plusieurs sociétés | Décision commerciale **maintenant** |

## 1. Le principe : utiliser le téléphone, pas le clavier

Sur un chantier, avec des gants, au soleil, sans réseau, personne ne tape un formulaire. Le
téléphone a cinq outils : **appareil photo, micro, GPS, horloge, notifications**. Le mode Chantier
n'utilise que ceux-là. Tout ce qui demande d'écrire se fait au bureau.

## 2. Les deux modes

| | Mode **Chantier** | Mode **Gestion** |
|---|---|---|
| Pour qui | Chef d'équipe, chef de chantier, magasinier, ouvrier qualifié | Sous-traitant (le patron), chef de chantier |
| Écran d'accueil | 6 gros boutons : **Photo · Voix · Présence · Réception · Problème · Tâches** | Mon argent · Mes équipes · Mes engins · Mes tâches · Alertes |
| Écrire | Jamais obligatoire | Possible |
| Réseau | Jamais nécessaire | Lecture des chiffres à jour quand le réseau revient ; sinon dernière version, datée |
| Choix du mode | Selon le rôle de l'utilisateur ; un sous-traitant a les deux | |

## 3. Médias : qualité, taille, envoi

**Ce que montrent les guides de documentation de chantier** : photographier chaque problème
**avant et après** ; une vue **large** qui montre où l'on est, puis le **détail** ; un **repère
d'échelle** (mètre, main) pour les réseaux enterrés ; date, position et auteur sur chaque image ;
photographier ce qui va être **caché** (tranchée avant remblai) avant qu'il disparaisse.

| ID | Règle |
|---|---|
| MED-01 | **Photo** : côté long 1 920 px, JPEG qualité 80 (≈ 300–600 Ko). L'actuel 640 px / 70 % est **remplacé** |
| MED-02 | **Plusieurs photos par saisie** (1 à 5), guidées : 1re « vue d'ensemble », puis « détail » ; pour un problème, le bouton « Après » est proposé à la clôture |
| MED-03 | Tranchée, conduite, regard avant remblai : la saisie demande **une photo avec repère d'échelle** |
| MED-04 | **Voix** : mono, 16 kHz, AAC ≈ 32 kbit/s (≈ 240 Ko par minute au lieu d'environ 1 Mo), 3 minutes max par note ; durée visible ; on peut en enregistrer plusieurs |
| MED-05 | **Vidéo** : 30 s max, 720p, compressée sur le téléphone (≈ 3–6 Mo) ; envoi par morceaux qui reprend après coupure ; attend le Wi-Fi ou un bon réseau si l'utilisateur le choisit |
| MED-06 | Date, heure, GPS (avec précision), auteur et projet dans les **métadonnées** de chaque média ; un tampon visible sur la photo seulement pour les litiges (option) |
| MED-07 | Ordre d'envoi quand le réseau revient : **données d'abord**, puis voix, puis photos, puis vidéos |

**Budget de données d'une journée type** (1 rapport, 8 photos, 3 notes vocales de 1 min, 1 vidéo) :
≈ 4 Mo + 0,7 Mo + 4 Mo ≈ **9 Mo**, envoyés en une fois quand le réseau passe.

## 4. Présence, engins, carburant (mode Chantier)

| Saisie | Comment, sans écrire | Ce que le bureau en tire |
|---|---|---|
| Présence ouvriers | L'équipe du jour est proposée ; on **touche** les absents | Effectif par jour et par lot (réalisé main-d'œuvre, `35` §3) |
| Engins | Liste des engins du chantier ; pour chacun : présent / en panne / parti ; **photo du compteur horaire** | Heures réelles ; base des alertes de location (I-9) |
| Carburant | Litres (gros pavé numérique) + **photo du ticket ou de la pompe** | Coût carburant par engin et par lot ; anomalies (litres / heures) |

**Pas de suivi GPS continu des ouvriers.** La position est prise **au moment d'une saisie**,
jamais en permanence. Raison : la loi 2004-63 demande un consentement écrit pour traiter des
données personnelles et la surveillance des employés doit être justifiée ; un suivi permanent
ferait aussi refuser l'application par les équipes.

### 4 bis. GPS et batterie (confirmé par le propriétaire, 13/12/2026)

Le GPS ne s'allume **que** quand on prend une photo, une note vocale, une vidéo ou une autre saisie.
Jamais en arrière-plan, jamais en continu.

| ID | Règle |
|---|---|
| GPS-01 | Une seule lecture par saisie, lancée **dès l'ouverture** de l'appareil photo ou du micro (le GPS cherche pendant que la personne cadre ou parle), puis coupée |
| GPS-02 | Délai max 10 s. Si pas de position : on prend la **dernière position connue** si elle a moins de 5 min et on la marque « position approchée » ; sinon « sans position ». Jamais de blocage |
| GPS-03 | Plusieurs photos d'une même saisie partagent **la même lecture** (pas une lecture par photo) |
| GPS-04 | Pas de permission « localisation en arrière-plan » (`ACCESS_BACKGROUND_LOCATION`) : l'application ne la demande jamais |
| GPS-05 | Suivi continu seulement sur l'écran carte **ouvert**, coupé dès qu'on le quitte (déjà le cas : `site_map_screen.dart:180`), et en économie d'énergie : précision moyenne, déplacement minimum 25 m |
| GPS-06 | On garde la précision (en mètres) avec chaque position ; le bureau voit « ± 8 m » ou « ± 150 m » |

État actuel de `hydra_v0` (lu le 13/12/2026) : GPS-04 et la coupure du suivi sont **déjà bons** ;
la lecture est faite au moment d'enregistrer (après la photo) au lieu de l'ouverture (GPS-01), et
il n'y a pas de repli sur la dernière position connue (GPS-02). À corriger en M1.

### 4 ter. Seulement ce qui est capturé sur place (confirmé par le propriétaire, 13/12/2026)

C'est ce qui donne son sens à l'application : une photo, une voix ou une vidéo HYDRA est **une
preuve**, parce qu'elle a été prise à cet instant, à cet endroit, par cette personne.

| ID | Règle |
|---|---|
| CAP-01 | Photo, vidéo et voix **uniquement capturées dans l'application**. Pas de galerie, pas de fichier, pas de partage depuis WhatsApp |
| CAP-02 | Au moment de la capture, le téléphone calcule l'**empreinte SHA-256** du fichier et l'enregistre avec l'heure, le GPS (GPS-01), l'utilisateur et l'appareil. Le serveur refuse un fichier dont l'empreinte ne correspond pas : une photo ne peut pas être remplacée ou retouchée après coup |
| CAP-03 | Capture et saisie liées : la photo appartient à **une** saisie ; elle ne peut pas être réutilisée dans une autre |
| CAP-04 | Le bureau voit un badge « **Prise sur place** » avec heure, position (± m) et auteur ; les signaux faibles sont affichés, jamais cachés : position simulée, heure à vérifier, sans position, loin du point |
| CAP-05 | Les documents papier (BL, ticket de carburant, facture fournisseur) sont **aussi photographiés sur place**, pas importés |
| CAP-06 | Les fichiers importés (PDF fournisseur, plan, scan) passent **par le web**, dans le registre de documents (`34`), avec la mention « importé » : ils ne portent jamais le badge « Prise sur place » |

**Limites, à dire franchement** : la règle empêche l'erreur et la triche facile (une vieille photo
de la galerie, une photo d'un autre chantier envoyée par WhatsApp). Elle n'empêche pas tout :
photographier un écran ou une vieille photo imprimée, ou un téléphone modifié (rooté) avec fausse
position. Pour cela : les signaux de CAP-04, le contrôle « loin du point » (§7), et plus tard (V3)
la vérification d'intégrité de l'appareil (Google Play Integrity). Une preuve forte, pas une
preuve parfaite.

État actuel de `hydra_v0` (lu le 13/12/2026) : **déjà caméra seulement** partout
(`ImageSource.camera`, 6 endroits ; aucune galerie). Manquent : l'empreinte à la capture (CAP-02)
et le badge au bureau (CAP-04). À faire en M1 et M4.

## 5. Le sous-traitant et son argent (mode Gestion)

**V1 — lecture** : ses attachements (saisis, vérifiés, approuvés), ce qui lui est dû, payé, la
**retenue de garantie** retenue, la prochaine échéance. C'est la raison pour laquelle il ouvrira
l'application chaque jour, et donc qu'il enverra ses saisies (`37` §4, levier 3).

**V2** : engins loués avec début, fin, prix par jour ; **alerte 2 jours avant la fin** ; alerte
« engin présent sans heures depuis 2 jours » (à rendre). Les loueurs (EquipmentShare, Procore)
font exactement cela : rendre l'engin dès qu'il ne sert plus.

**V3** : petit carnet de paie de ses propres ouvriers et de ses dépenses. Utile pour la diffusion
(HYDRA devient **son** outil), mais ce sont ses données sociales (CNSS, salaires) : version simple,
consentement, jamais visibles par l'entreprise principale.

## 6. Carnet de contacts par zone (I-11)

Un chantier en zone rurale perd des heures à chercher un mécanicien, une citerne d'eau, un
réparateur de pneus. L'idée du propriétaire : **garder chaque contact utilisé, rattaché à un lieu**.

| Règle | Contenu |
|---|---|
| CON-01 | Contact = nom de l'entreprise ou du métier, téléphone professionnel, **catégorie** (mécanique, citerne, pneus, location, matériaux…), **position**, chantier où il a servi, date |
| CON-02 | Après chaque usage : « Bien / Pas bien » en un geste |
| CON-03 | Recherche : « près de moi », par catégorie, triée par distance et avis |
| CON-04 | Partagé dans la **société** (pas entre sociétés) ; données professionnelles seulement, contact supprimable sur demande |

Coût faible, valeur qui grandit avec les années : c'est la mémoire de la société.

## 7. Ordres sur la carte (I-13)

Comme les « tâches épinglées » de Fieldwire sur un plan (lieu, responsable, priorité, photos,
échéance, couleur selon l'état), mais **sur la carte du réseau** (chambres de vannes, regards,
tronçons).

1. Le propriétaire ou le conducteur touche un point de la carte → **demande** : « vérifier »,
   « envoie-moi une photo », « aller travailler », avec équipe ou sous-traitant, échéance, photo
   obligatoire ou non.
2. Le téléphone la reçoit à la prochaine synchronisation, dans **Tâches**, avec le chemin.
3. La réponse est une saisie (photo, voix) **dont la position est comparée au point** : à plus
   de 50 m, elle est marquée « loin du point ».
4. Le point change de couleur : demandé, en cours, fait, refusé.

Dépend des tâches et notifications du socle (`36` S5) → **V2**. Une version minimale « envoie-moi
une photo de ce point » peut arriver en fin de V1.

## 8. La voix devient des données (I-12)

**État de l'art (13/12/2026)** : des modèles ouverts Whisper adaptés au **darija tunisien** avec
mots français existent, entraînés sur les jeux de données LinTO / TunSwitch. Le meilleur trouvé
annonce environ **30 % de mots faux** (12 % de caractères faux). Le darija n'a pas d'orthographe
fixe, ce qui fait une grande partie des erreurs. Ailleurs, les applications de rapport par la voix
(NoteVault, Bentley SYNCHRO Notes, et d'autres) font toutes **relire et valider** le texte par un
humain avant envoi ; certaines utilisent même des transcripteurs humains.

**Conclusion** : l'IA peut proposer un **brouillon**, jamais écrire seule une quantité ou un montant.

| Étape | Quand | Contenu |
|---|---|---|
| Collecte | **V1** | Chaque note vocale est gardée **avec ce que le bureau en a fait** (la quantité saisie, la tâche créée). Ce couple (voix, donnée validée) est exactement ce qu'il faut pour entraîner un modèle plus tard |
| Consentement | **V1** | Clause écrite : la voix est enregistrée pour le chantier ; son usage pour améliorer HYDRA est **demandé à part** ; déclaration INPDP |
| Brouillon IA | V3 | Voix → texte (modèle darija) → champs proposés (quantité, article, lieu) → **le bureau ou le sous-traitant valide** |
| Modèle propre | Après des milliers de notes validées | Adapter le modèle aux mots du chantier (vannes, regards, PEHD, Ø…) |

Une note vocale n'est jamais la pièce officielle d'un montant : elle devient une donnée
**seulement** après validation par une personne.

## 9. La diffusion (I-14)

**L'idée du propriétaire** : un propriétaire satisfait montre HYDRA à d'autres. C'est vrai, et
c'est lent (un propriétaire en voit peu d'autres).

**Le levier plus fort, observé chez Procore** : utilisateurs **illimités et gratuits** pour les
sous-traitants, fournisseurs et clients invités. Un sous-traitant travaille pour plusieurs sociétés ;
s'il gère déjà son argent et ses équipes dans HYDRA, il le **demande** à la société suivante.
Les analystes appellent cela un effet de réseau. (Chiffres de Procore non publiés : c'est une
analyse, pas une preuve.)

**Décision commerciale proposée** : la société principale paie ; **sous-traitants et équipes de
terrain gratuits et sans limite**. Le mode Gestion du sous-traitant (I-8, puis I-9, I-10) est
le produit qui porte cette diffusion.

## 10. Ce qui change dans les étapes du mobile (`37` §7)

| Étape | Ajout |
|---|---|
| M1 (couche de données) | CAP-01…03, GPS-01…06, MED-01, MED-04 (qualité photo et voix), plusieurs photos par saisie |
| M3 (écrans) | Mode Chantier : 6 boutons ; Présence, Engins (photo compteur), Carburant (photo ticket) ; vidéo courte |
| M3b (nouveau) | Mode Gestion lecture seule : l'argent du sous-traitant |
| M4 (web) | Liste « voix à écouter » : écouter, transformer en donnée ou en tâche, marquer « traité » |
| V2 | Ordres sur la carte ; locations d'engins et alertes ; carnet de contacts par zone |
| V3 | Brouillon IA de la voix ; carnet de paie du sous-traitant |

## 11. Décisions

| # | Décision |
|---|---|
| D114 | Deux modes selon le rôle : Chantier (photo, voix, présence, réception, problème, tâches ; sans écrire) et Gestion |
| D115 | Photos 1 920 px qualité 80, plusieurs par saisie, vue d'ensemble puis détail ; repère d'échelle avant remblai |
| D116 | Voix mono 16 kHz ≈ 32 kbit/s ; vidéo 30 s 720p compressée, envoi par morceaux |
| D117 | Position prise à la saisie seulement, jamais de suivi continu des personnes |
| D118 | Le sous-traitant voit son argent dès la V1 (lecture) |
| D119 | Voix gardée avec la donnée validée qui en est tirée ; consentement séparé pour l'usage IA ; l'IA ne fait que proposer |
| D121 | GPS lu une seule fois par saisie, jamais en arrière-plan ; repli sur la dernière position < 5 min (GPS-01…06) |
| D122 | Médias uniquement capturés dans l'application, empreinte à la capture, badge « Prise sur place » ; les imports passent par le web (CAP-01…06) |
| D120 | Sous-traitants et utilisateurs de terrain gratuits et illimités ; la société principale paie |

## 12. Questions

| # | Français | العربية | English |
|---|---|---|---|
| Q40 | Quand le bureau reçoit une photo aujourd'hui (WhatsApp), qu'est-ce qui manque le plus : la netteté, l'endroit, l'échelle ? | كي يوصل للمكتب تصويرة اليوم (واتساب)، شنوّة اللي ناقص أكثر: الوضوح، البلاصة، القياس؟ | When the office gets a photo today (WhatsApp), what is missing most: sharpness, location, scale? |
| Q41 | Les engins loués : qui suit la date de fin aujourd'hui ? Avez-vous déjà payé des jours d'engin inutile ? | الماكينات المكرية: شكون يتبّع تاريخ النهاية اليوم؟ صار خلّصتو أيام ماكينة ما خدمتش؟ | Rented machines: who tracks the end date today? Have you paid for idle machine days? |
| Q42 | Le sous-traitant aimerait-il voir dans son téléphone ce qu'on lui doit et ce qui est retenu ? | المقاول الفرعي يحب يشوف في تلفونو قدّاش يتسال وقدّاش محجوز؟ | Would the subcontractor like to see on their phone what is owed and what is held back? |
| Q43 | Accepteriez-vous que les notes vocales servent, sans noms, à apprendre au système le darija du chantier ? | تقبلو التسجيلات الصوتية تستعمل، بلا أسماء، باش السيستام يتعلّم دارجة الحضيرة؟ | Would you accept that voice notes are used, without names, to teach the system site Darija? |

## Sources

- [Whisper-small Tunisian Derja (Hugging Face)](https://huggingface.co/TheBiggyBang/whisper-small-tunisian-derja) · [int8 version](https://huggingface.co/TheBiggyBang/whisper-small-tunisian-derja-ct2) · [GitHub whisper-tn-ct2](https://github.com/TheBiggyBang1/whisper-tn-ct2)
- [Whisper Tunisian ASR (AffesYessine)](https://github.com/AffesYessine/whisper-tunisian-asr) · [tunisian-asr (ymen200)](https://github.com/ymen200/tunisian-asr)
- [LinTO Tunisian datasets (arXiv 2504.02604)](https://arxiv.org/html/2504.02604) · [Code-switched Tunisian ASR (arXiv 2309.11327)](https://arxiv.org/pdf/2309.11327) · [TunSwitch-TO benchmark](https://www.scitepress.org/Papers/2026/144577/144577.pdf)
- [NoteVault (ForConstructionPros)](https://www.forconstructionpros.com/blog/11565248/keep-and-organize-jobsite-notes-with-notevault-mobile-app) · [Bentley SYNCHRO](https://bentley.com/?p=9400) · [FieldLog](https://www.producthunt.com/products/fieldlog-voice-daily-reports)
- [AIA — Using photography to evaluate on-site work](https://www.aia.org/resource-center/using-photography-evaluate-site-work) · [CompanyCam — liability photos](https://companycam.com/resources/blog/what-to-photograph-on-a-job-site-to-protect-against-liability) · [Projul — photo documentation standards](https://projul.com/blog/construction-photo-documentation-standards-guide) · [Autodesk — construction photos](https://www.autodesk.com/blogs/construction/construction-photos/)
- [tus_background_upload](https://pub.dev/packages/tus_background_upload) · [tusc](https://pub.dev/documentation/tusc/latest/) · [light_compressor_v2](https://pub.dev/packages/light_compressor_v2)
- [Procore Equipment Command Center](https://www.procore.com/blog/equipment-command-center-civil-sc) · [EquipmentShare app](https://www.equipmentshare.com/rent-app) · [HAPN — utilization tracking](https://gethapn.com/blog/equipment-utilization-tracking/)
- [SYNCHRO Crew](https://apps.apple.com/tr/app/synchro-crew/id954838953) · [Truein — site attendance](https://truein.com/blogs/construction-site-attendance-app) · [Fieldwire — labor management](https://www.fieldwire.com/blog/construction-labor-management-software/)
- [Fieldwire — field task management](https://www.fieldwire.com/blog/field-task-management/) · [Fieldwire for subcontractors](https://fieldwire.com/blog/subcontractors-jobsite-management-app)
- [Procore pricing (unlimited users)](https://www.procore.com/pricing) · [Procore for subcontractors](https://www.procore.com/en-gb/project-execution/subcontractors) · [Analysis: Procore network effects](https://koalagains.com/stocks/NYSE/PCOR/business-and-moat)
- [DLA Piper — Tunisia data protection](https://www.dlapiperdataprotection.com/?t=law&c=TN) · [DPO Consulting — Tunisia](https://www.dpo-consulting.com/tunisia)
