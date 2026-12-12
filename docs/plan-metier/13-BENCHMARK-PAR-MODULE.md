# 13 — Benchmark module par module : les applications les plus utilisées et ce qu'on leur prend

Recherche du 12/12/2026, pages ouvertes listées en bas. Pour chaque module : les références
du marché, ce qu'elles font de bien, et **les idées retenues pour HYDRA** (avec l'étape du
plan où elles entrent). « Non retenu » = idée vue mais inadaptée à notre cible.

Constat général : le marché est **éclaté**. Une entreprise américaine utilise souvent 5 à 8
logiciels (HCSS pour le génie civil, Procore pour le projet, Bluebeam pour les plans, Textura
pour les paiements ST, Kojo pour les matériaux, un ERP comptable…). **Personne ne couvre la
PME hydraulique tunisienne de bout en bout.** C'est l'espace de HYDRA : un seul système,
simple, avec les règles locales.

---

## Socle — Traçabilité, revue, annotations (M03, M04, M05)

| Référence | Ce qu'elle fait bien |
|---|---|
| Bluebeam Revu (le standard des PDF de chantier) | Annotations riches (nuages, flèches, formes, mesures) ; **liste des annotations** avec statut par annotation ; **superposition automatique** de deux versions de plan alignées par IA, opacité réglable ; sessions collaboratives sur le même PDF, sur tablette sans installation |
| Fieldwire | **Épingle de tâche posée sur le plan** ; comparaison de plans par superposition ; historique horodaté par tâche |
| Oracle Aconex | Registre de documents de projet et enregistrement complet des décisions (traçabilité opposable) |
| Textura | Journal de toutes les actions, signatures électroniques et documents de paiement |

**Retenu**
- La **liste des annotations** d'un document (tableau filtrable : auteur, couleur, statut, réponse) en plus de l'affichage sur le PDF → SOC-9.
- **Superposition** pour plans et scans (deux couleurs : ancien en rouge, nouveau en bleu, ce qui est commun en noir) en plus du côte à côte → SOC-11.
- **Épingle sur plan = tâche ou ticket** : une annotation peut porter une tâche → SOC-8/9.
- **Mesures sur plan** (longueur de conduite, surface) une fois l'échelle calibrée → LATER (M19), utile pour vérifier les métrés.
- Non retenu : sessions temps réel à plusieurs sur le même PDF (coût élevé, faible besoin).

## Socle — Workflow et chaîne de processus (M06)

| Référence | Ce qu'elle fait bien |
|---|---|
| Procore Workflows | Modèles de workflow par outil (commandes, factures…) avec 4 types d'étapes : **Réponse** (qui, délai, statut, réponses possibles), **Condition** (« Quand montant > X Alors envoyer au directeur »), **Fin réussie**, **Fin non réussie** |
| HCSS HeavyJob Forms / Fieldwire Forms | Formulaires de contrôle remplis et signés sur mobile, modèles réutilisables |
| Textura | **Blocage automatique du paiement** tant qu'un document de conformité manque |

**Retenu**
- Les 4 types d'étapes de Procore comme base simple, **plus** ce que Procore n'a pas : l'étape **Parallèle / Jonction** et la **Porte** (conditions d'entrée, contrôles) → SOC-5, SOC-7. C'est un vrai avantage sur le leader.
- Les **formulaires de contrôle** (liste à cocher, valeur, photo, signature) comme contrôles manuels des portes → SOC-7.
- **Blocage de paiement par conformité** (attestation fiscale ou CNSS expirée d'un ST) → M11-2 + M15.

## Socle — Tâches (M08)

| Référence | Ce qu'elle fait bien |
|---|---|
| Jira | Types de tickets, workflows par type, champs personnalisés, tableaux en colonnes, règles d'automatisation « quand / si / alors » |
| Fieldwire | Tâches de chantier : **catégorie = corps de métier**, priorité P1/P2/P3, puis **Terminé puis Vérifié**, lieu, plan, photos, cases à cocher, coût et main-d'œuvre optionnels ; vues calendrier et Gantt ; **duplication** pour les inspections répétitives ; **cloner un projet** pour réutiliser listes, lieux et réglages |

**Retenu**
- Statut final en deux temps **Terminé → Vérifié** (proche de notre « À valider ») → SOC-8.
- **Modèles de projet** : cloner catégories, workflows, chaînes, listes de contrôle d'un projet type → M12 (nouvelle étape M12-4).
- **Rapports programmés** envoyés à des personnes sans compte (ex. au client) en PDF → M20.
- Règles « quand / si / alors » : couvertes par les workflows et les contrôles, pas de second moteur.

## M13 Marché, attachements, décomptes

| Référence | Ce qu'elle fait bien |
|---|---|
| Procore Financials | **Tout coût passe par un code budgétaire** ; contrat client (recettes) et engagements (BC, contrats ST) reliés ligne à ligne ; facture client pré-remplie depuis les factures ST approuvées ; paiements reçus et émis mettent à jour le « payé à date » |
| Siteline | Facturation d'avancement (forfait, prix unitaires, régie) ; **prévision de facturation** sur une courbe (avancée, standard, plate) ; alerte quand la prévision ne colle plus au reste du contrat ; **date de paiement prévue** et relances |
| HCSS HeavyJob | Quantités posées saisies chaque jour sur le terrain, comparées au devis |

**Retenu**
- Chaque ligne d'attachement, de BC, de contrat ST et de dépense porte le **même code** (article / rubrique) : c'est ce qui fait marcher le budget → déjà dans `03` §4, confirmé.
- **Prévision de facturation** par marché avec courbe, et alerte d'écart → M24-1.
- **Date d'encaissement prédite** par décompte + relance automatique (tâche) quand le délai légal est dépassé → M13-6.
- **Quantités du jour** remontées du terrain comme brouillon d'attachement → MOB-4.

## M13 Avenants et modifications

| Référence | Ce qu'elle fait bien |
|---|---|
| Procore Change Events | Un **événement de modification** est ouvert avant de connaître son prix ; on demande des prix aux ST ; il en sort une modification côté client **et** côté ST ; les montants « en attente » apparaissent dans le budget avant approbation |

**Retenu**
- **Événement de modification** (travaux supplémentaires, quantité dépassée, aléa) qui vit avant l'avenant : chiffrage, demande de prix ST, impact budget « en attente », puis avenant client + avenant ST liés → M13-8 (enrichi) et M16.

## M15 Argent et M16 Sous-traitance

| Référence | Ce qu'elle fait bien |
|---|---|
| Oracle Textura | Paiements ST contrôlés : **pause automatique** si non-conformité, suivi des documents exigés, journal complet, surveillance de la santé financière des ST |
| Procore | Factures ST contre engagement ; paiement émis met à jour le budget |
| Kojo | Rapprochement **BC / preuve de livraison / facture côte à côte** avec écarts surlignés (erreurs trouvées sur 27 % des factures traitées) |

**Retenu**
- **Rapprochement à trois documents côte à côte** avec écarts surlignés (quantité, prix, montant) → M14-3 (le rapprochement existe, on ajoute la vue côte à côte).
- Paiement ST **en pause** si : attestation expirée, décompte ST > attachement client sur l'article, ou ST déjà payé au-delà de son crédit → M16-3 (contrôles BLOCK réglables).

## M17 Stock et matériaux

| Référence | Ce qu'elle fait bien |
|---|---|
| Kojo | Demande de matériel du chantier par **catalogue et panier** sur mobile ; demande de prix à plusieurs fournisseurs ; suivi de livraison avec **photo de preuve** ; stock visible par tous ; suivi des outils (qui, où, état) |
| Chiffre utile | Matériaux ≈ 40 % du coût de construction ; meilleure transparence des prix = 3 à 5 % d'économie, quand la marge nette moyenne est de 3 à 5 % |

**Retenu**
- **Catalogue + panier** pour la demande d'achat du chantier → M14-4 / MOB-2 (c'est aussi le circuit de `hydra_v0`).
- **Demande de prix multi-fournisseurs** et comparaison avant BC → M14 (nouvelle étape M14-5).
- **Outillage** suivi comme le matériel (affecté à qui, où, état) → M18-1.

## M18 Matériel et personnel

| Référence | Ce qu'elle fait bien |
|---|---|
| HCSS Equipment360, Telematics, FuelerPlus | Entretien préventif, ordres de réparation, pièces ; **heures moteur et position GPS** des engins ; **carburant** par engin |
| HCSS Resource Planner / Dispatcher | Tableau d'affectation des équipes et engins entre chantiers |
| Raken, HCSS myField | **Rapport journalier** : météo automatique, présences et heures, quantités, photos horodatées, signature |

**Retenu**
- **Rapport journalier de chantier** (météo, présents, heures, engins, quantités, photos, signature) comme objet central du terrain : il alimente heures (M18), quantités (M13), consommations (M17) → M18-2 + MOB-4.
- **Carburant par engin** : poste de dépense majeur en terrassement → M18 (nouvelle étape M18-5).
- **Tableau d'affectation** équipes / engins par chantier et par semaine → M23-3.
- Télématique GPS des engins : LATER (matériel à acheter).

## M21 / M22 Estimation et sous-détail

| Référence | Ce qu'elle fait bien |
|---|---|
| HCSS HeavyBid (3 000+ clients, génie civil) | Estimation par **équipes** : main-d'œuvre, engins et **rendement bougent ensemble** ; coût engin multi-variables (carburant, entretien, conducteur, amortissement, utilisation) ; prix par article de bordereau **et** par structure de travaux ; bibliothèques de coûts |
| HCSS HeavyBid Pre-Construction | Suivi des appels d'offres et dates de dépôt sur calendrier d'équipe |

**Retenu (important)**
- Le sous-détail se fait par **équipe type** (ex. « équipe pose PEHD » = 1 chef + 4 ouvriers + 1 pelle + 1 camion, rendement 120 ml/jour) plutôt que ressource par ressource : plus simple à saisir, plus juste → M22-1 revu.
- **Coût horaire d'engin calculé** (carburant + entretien + conducteur + amortissement, selon taux d'utilisation) → M18-1 / M22-1.
- **Rendement modulé** par conditions (rocher, nappe, été) → paramètre de l'équipe type, LATER pour l'automatique.

## M23 Planning et M24 Simulation

| Référence | Ce qu'elle fait bien |
|---|---|
| ALICE Technologies | Génère des **milliers de variantes de planning** à partir de la logique de séquence et des ressources ; objectifs classés (durée, jalon, utilisation des équipes) ; graphe **temps / coût** des variantes ; import / export Primavera P6 et MS Project |
| Autodesk Construction Cloud | Budget relié aux tâches du planning ; **4 courbes de répartition** (avancée, retardée, typique, linéaire) ; alerte si la répartition ne colle plus à la prévision finale ; graphe temps / argent |
| Siteline | Trésorerie prévue par semaine, creux de carnet de commandes multi-projets |

**Retenu**
- **Courbes de répartition** prêtes (avancée, retardée, en S, linéaire) pour répartir rapidement un budget ou une production sans planning détaillé → M24-1 (rend le simulateur utile dès R3, avant M23).
- **Graphe temps / coût / besoin de trésorerie** des scénarios → M24-2.
- **Génération de variantes** façon ALICE : c'est l'étape C (optimisation) de `12` §6, LATER ; confirmé comme possible par le marché, mais réservé aux grands projets chez eux.

---

## Ajouts au plan issus de ce benchmark

| Nouvelle étape | Contenu | Version |
|---|---|---|
| M12-4 | Modèles de projet (cloner catégories, workflows, chaînes, listes de contrôle) | R1 |
| M14-5 | Demande de prix multi-fournisseurs et comparaison | R1 |
| M18-5 | Carburant par engin | R4 |
| M13-8 enrichi | Événement de modification avant avenant (client + ST) | R3 |
| M14-3 enrichi | Rapprochement BC / BL / facture côte à côte avec écarts surlignés | R1 |
| M18-2 enrichi | Rapport journalier de chantier comme objet central du terrain | R4 |
| M22-1 revu | Sous-détail par équipe type avec rendement | R3 |
| M24-1 enrichi | Courbes de répartition prêtes | R3 |

## Sources ouvertes

- [HCSS — informations produits](https://hcss.com/ai-info/) · [HCSS — génie civil vs estimation générale](https://www.hcss.com/blog/heavy-civil-vs-general-estimating-software/)
- [Bluebeam — nouveautés](https://bluebeam.com/whats-new)
- [Fieldwire — fonctions principales](https://fieldwire.com/support/using-fieldwire)
- [Procore — guide gestion financière](https://support.procore.com/products/online/financial-management-user-guides/owner-financial-management-user-guide) · [Procore — types d'étapes de workflow](https://en-au.support.procore.com/faq/what-are-the-different-types-of-steps-in-a-workflow)
- [Oracle Textura — fiche produit](https://www.oracle.com/tw/construction-engineering/textura-construction-payment-management/datasheet/) · [Oracle Aconex — fiche produit](https://www.oracle.com/construction-engineering/aconex/datasheet/)
- [Contrary Research — Kojo](https://research.contrary.com/report/kojo)
- [Raken — rapports journaliers](https://www.rakenapp.com/daily-reports-vd)
- [Siteline — facturation et prévision de trésorerie](https://www.siteline.com/feature/billing-and-cash-flow-forecasting-software)
- [Autodesk — prévision de trésorerie](https://www.autodesk.com/blogs/construction/cash-flow-forecasting/)
- [The Digital Project Manager — ALICE](https://thedigitalprojectmanager.com/tools/alice-review/)
