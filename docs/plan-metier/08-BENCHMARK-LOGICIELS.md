# 08 — Ce que font les grands logiciels du BTP (et ce qu'on en retient)

Recherche faite le 12/12/2026. Pages ouvertes listées en bas. Les logiciels étrangers servent
de **référence de couverture** ; HYDRA ne les copie pas, il cible un créneau qu'ils ne servent
pas : la PME tunisienne de travaux hydrauliques qui vit de marchés publics.

## 1. Les familles de logiciels

| Famille | Exemples | Point fort | Ce qui manque pour notre cible |
|---|---|---|---|
| ERP construction lourd (grandes entreprises, USA) | Trimble Viewpoint Vista, CMiC, Sage 300 CRE | Coût par chantier, contrats ST, facturation d'avancement, matériel, paie, comptabilité intégrée | Règles US (AIA, retainage US, paie US), prix et complexité hors de portée d'une PME tunisienne |
| Gestion de projet chantier (cloud) | Procore | Documents, plans, RFI, avenants, qualité, sécurité, mobile | Peu de finance réelle (caisses, banque), pas de décompte au sens tunisien |
| ERP généralistes avec option BTP | SAP S/4HANA, Microsoft Dynamics 365, Oracle, Odoo, Acumatica | Robustes, intégrés | Lourds à paramétrer ; le métier marché public tunisien est à construire soi-même |
| Logiciels BTP français (PME) | Onaya BTP, Sage Batigest, EBP Bâtiment, Graneet, Kalitics | Devis, situations de travaux, DGD, sous-traitance, paie | Règles françaises (DSN, TVA FR, autoliquidation) ; peu orientés travaux publics hydrauliques |
| Logiciels de métré / 5D génie civil | RIB iTWO, outils de métré | Quantités depuis plans, budget détaillé | Hors périmètre PME ; coûteux |

## 2. La couverture fonctionnelle type (synthèse)

Ce que l'on retrouve chez presque tous, comparé à la carte HYDRA :

| Bloc fonctionnel (référence) | Chez qui | Équivalent HYDRA | État dans le plan |
|---|---|---|---|
| Avant-vente : appels d'offres, études de prix, devis | Vista « Pre-Construction », Onaya « Études de prix » | **manquant** → proposé **M21 Appels d'offres et études de prix** | nouveau, R5 |
| Budget du chantier, coût engagé, coût réel, reste à dépenser, prévision fin d'affaire | Vista « Job Cost », Procore « Budget », tous | **manquant en tant que tel** → proposé **M22 Budget et fin d'affaire** | nouveau, R3 (minimal) puis R5 |
| Contrat client, facturation d'avancement, retenue | Vista « Job Billing », Onaya « Situations, DGD » | M13 Marché et décomptes | prévu, R3 |
| Avenants / ordres de modification | Procore « Change Orders » | M13 avenants, travaux supplémentaires | prévu, R3 |
| Achats, commandes | Vista « Purchase Order » | M14 BC, BL, factures | prévu, R1 |
| Grand livre sous-traitants | Vista « Subcontract Ledger » | M16 Sous-traitance | prévu, R3 |
| Fournisseurs à payer / clients à encaisser | Vista « Accounts Payable / Receivable » | M15 échéances et règlements | prévu, R2 |
| Trésorerie | Vista « Cash Management » | M15 poches, banque, rapprochement | prévu, R2 |
| Comptabilité générale | Vista « General Ledger » | **NEVER** : export vers le comptable | décidé |
| Matériel et engins | Vista, Procore « Equipment Tracking » | M18 | prévu, R4 |
| Paie et pointage | Vista, Onaya, Procore « Timesheets » | M18 pointage simple ; paie = échéances | R4 (pas de paie complète) |
| Stock | Vista « Inventory » | M17 | prévu, R4 |
| Documents, plans, RFI, visas | Procore | M04 fichiers, M08 tickets (VISA_DOCUMENT existe), M19 plans | partiel |
| Conformité des tiers (attestations à jour) | Procore « Compliance Tracking » | **à ajouter dans M11** : attestations fiscale et CNSS des ST, dates d'expiration | ajout, R1 |
| Qualité, sécurité, réserves | Procore | M08 tickets (RESERVE existe) | existant |
| Mobile, hors ligne | Procore, Onaya, Kalitics | R6 (prototype `hydra_v0`) | prévu |
| Tableaux de bord | tous | M20 | R0 puis R5 |
| Facture électronique | Onaya (FR) | **à ajouter** : facture client via El Fatoora (TTN) | ajout, R3 (voir 09) |

## 3. Ce que HYDRA doit faire **mieux** qu'eux (notre différence)

1. **Le décompte de marché public tunisien de bout en bout** : attachement → décompte →
   retenue 10 % → avance remboursée → pénalités → TVA → retenue à la source → net, avec les
   délais légaux (vérification 8 jours, mandatement 30 jours, intérêts moratoires).
2. **La caisse chantier réelle** : avance permanente, bons de caisse photo, relevés,
   contrôle espèces > 5 000 TND. Les ERP étrangers supposent que tout passe par la banque.
3. **Les groupements** à parts datées avec compte courant associé, très fréquents dans les
   marchés hydrauliques tunisiens et mal servis ailleurs.
4. **Les cautions bancaires** (provisoire, définitive, avance, retenue) suivies avec leurs
   dates de mainlevée : de l'argent bloqué que les PME oublient de récupérer.
5. **La simplicité** : écrans en français de chantier, type Excel, pour des équipes qui
   viennent d'Excel et de WhatsApp.

## 4. Ce qu'on retient pour l'architecture

- Ajouter **M21 Appels d'offres et études de prix** (offre, détail estimatif, caution provisoire,
  suivi gagné / perdu) : c'est le point d'entrée du cycle ; aujourd'hui le projet naît au
  marché signé.
- Ajouter **M22 Budget et fin d'affaire** : budget par rubrique / article, engagé (BC, contrats
  ST), réalisé (M15), reste à faire, **prévision de marge**. C'est la question n°1 d'un gérant
  de BTP, et le pont entre M13 (recettes) et M15 (dépenses).
- Dans M11 : conformité des tiers (attestation de situation fiscale, attestation CNSS, avec
  date d'expiration et contrôle avant paiement).
- Garder le principe « pas de comptabilité générale » : les grands ERP intègrent un grand livre
  comptable ; pour une PME tunisienne, le comptable externe garde ce rôle, HYDRA exporte.

## Sources ouvertes

- [Trimble Vista — Costs and Contracts](https://help.trimble.com/en/vista/vista/costs-and-contracts) (Job Billing, Job Cost, Purchase Order, Pre-Construction, Subcontract Ledger)
- [Trimble Vista — Accounting](https://help.trimble.com/en/vista/vista/accounting) (AP, AR, Cash Management, General Ledger)
- [Capterra — Procore vs Vista](https://www.capterra.com/compare/56250-239335/Procore-vs-Vista) (job costing, subcontractor management, change orders, compliance, equipment, mobile/offline)
- [Appvizer — Onaya BTP](https://www.appvizer.fr/construction/btp/onaya-btp) (études de prix, suivi de chantier, situations, DGD, co-traitance, paie)
- [Innowise — ERP pour le BTP](https://innowise.com/fr/blog/construction-erp-software/) (modules clés ; SAP, CMiC, Odoo, Acumatica, Dynamics 365, Oracle)
