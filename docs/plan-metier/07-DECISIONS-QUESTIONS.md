# 07 — Décisions et questions

## Décisions déjà prises (spec v1.0 et PLAN-CORE)

| # | Décision |
|---|---|
| D01 | L'argent d'abord ; le stock en R4 |
| D02 | Soldes calculés, jamais saisis |
| D03 | Rien n'est supprimé ; contre-passation pour l'argent comptabilisé |
| D04 | Contrôles WARN par défaut, réglables par le gérant |
| D05 | Un chantier appartient à un seul projet |
| D06 | Groupements : parts datées + compte courant associé ; mode de paiement = paramètre du groupement |
| D07 | Caisse chantier = avance permanente |
| D08 | ST et fournisseurs : argent et workflow seulement |
| D09 | Paie, impôts, bureau = mouvements + échéances sur le projet « Bureau » |
| D10 | Pas de comptabilité légale ; export vers le comptable |
| D11 | Visibilité réglable par le gérant (rôle × portée) |
| D12 | Isolation des entreprises par la base (RLS) |

## Décisions proposées dans ce plan (à valider par le gérant)

| # | Proposition | Recommandation |
|---|---|---|
| D13 | Ordre : argent (R2) avant marché (R3) — ou l'inverse | Argent d'abord (voir `05` §4) |
| D14 | Ajouter M21 Appels d'offres et études de prix | Oui, en R5 |
| D15 | Ajouter M22 Budget et fin d'affaire | Oui, minimal en R3, complet en R5 |
| D16 | Conformité des tiers (attestations fiscale / CNSS) dans M11 | Oui, en R1 |
| D17 | Facture client compatible El Fatoora (TTN) | Oui, en R3 |
| D18 | Taux légaux (RG, caution, avance, RS, TVA) = paramètres datés par marché, jamais en dur | Oui (réforme des marchés annoncée pour 2027) |
| D19 | Continuer le module Contrôle (phases 5–6) en parallèle | Oui, petit et utile tout de suite |
| D20 | Socle complet avant le métier (organisation, sécurité par rôle, traçabilité, workflow, notifications) | **Décidé par le gérant** le 12/12/2026 ; chaque brique livrée avec un premier usage réel |
| D21 | Un seul moteur pour workflow et chaîne porte par porte (type Coficab) | Oui (`11` §5.3) |
| D22 | Les changements d'argent sont revus « Vu / Validé » au-dessus d'un seuil réglable | Oui, WARN par défaut |
| D23 | Ajouter M23 Planning et M24 Simulation de trésorerie | Oui |
| D24 | Simulateur v0 sur hypothèses dès R3, temps réel en R5, optimisation mathématique seulement après 6–12 mois de données | Oui (`12` §6) |
| D25 | Pas de logiciel de planification complet : planning simple + import / export MS Project | Oui |
| D26 | Monolithe modulaire (une application, modules étanches) avec Spring Modulith, pas de microservices | Oui (`14` §1) |
| D27 | Communication entre modules : API vers le bas, événements vers le haut, points d'extension pour les nouveaux types | Oui (`14` §3, §7) |
| D28 | Reprendre de la concurrence : étape Parallèle et Porte (absentes de Procore), rapport journalier, sous-détail par équipe type, rapprochement côte à côte, événement de modification | Oui (`13`) |
| D29 | Grand livre type banque : tout solde est un compte, toute opération est un transfert équilibré ; le coût d'un projet = ses comptes de coût seulement | Oui (`15` §4) |
| D30 | Cautions en trois formes (garantie hors bilan, argent bloqué, dépôt hors marché) ; jamais un coût ; toujours liées à un AO ou à un marché | Oui (`15` §5) |
| D31 | Caisse chantier : « payé par le porteur » (compte tiers) au lieu d'une caisse négative | Oui (`15` §6) |
| D32 | Les fiches ST, associé, porteur et prêt deviennent des relevés de comptes tiers, signables | Oui (`15` §4.5) |
| D33 | Deux champs distincts sur une dépense : « payé depuis » (poche) et « à la charge de » (entité ou associé) | Oui (`15` P19) |
| D34 | BLOCK seulement pour ce qui protège l'existence de l'argent ; WARN pour le reste ; blocage progressif des pièces avec une date de nouveau départ | Oui (`15` §10) |
| D35 | Destination CHANTIER / MAGASIN sur chaque achat dès R2 | Oui, léger (`15` §9) |
| D36 | Gestes métier → écritures générées ; aucun compte comptable visible pour l'utilisateur | Oui (`16` §3) |
| D37 | Projet = axe sur toute écriture ; vraies poches seulement là où l'argent est à part | Oui (`16` §3.3) |
| D38 | Groupement = entité, parts datées, mandataire, mode M1 mandataire / M2 compte unique / M3 conjoint | Oui (`16` §4–5) |
| D39 | Coût et marge en HT ; trésorerie en net encaissé ; TVA, RS (dont RS TVA 25 %) et RG sur comptes tiers | Oui (`16` §7) |
| D40 | Bon de paiement généré, QR code, signé dans HYDRA ; TunTrust DigiGo au-dessus d'un seuil | Oui (`16` §6) |
| D41 | Conditions avant paiement (pièces, attestations, RIB, reste dû, disponible) | Oui (`16` §6.3) |
| D42 | Pack pays daté (taxes, retenues, plan comptable, devise, mobile money) dès R0 | Oui (`16` §12) |
| D43 | `17-PLAN-CONSOLIDE.md` fixe l'ordre de travail ; `05` et `10` deviennent des références | Oui |
| D44 | Structure « partie argent seulement » (`19`) avant le moteur d'argent ; compléter les modules ensuite | **Demandé par le gérant** (12/12/2026) |
| D45 | Règles d'adoption AD-1 à AD-10 (`17` §2.2) obligatoires dans chaque fiche et chaque écran | Oui |
| D46 | Portes business G1–G5 (`17` §2.3) à la place des chiffres des anciens plans | Oui |
## Questions pour le gérant

| # | Question | Bloque |
|---|---|---|
| Q01 | Pouvez-vous partager la spec v1.0 (doc Claude) avec ce projet, ou la coller ici ? | Fusion avec la spec |
| Q02 | Les attachements sont-ils signés chaque mois avec le client ? Sur quel modèle (Excel du client) ? | M13-4 |
| Q03 | Le décompte est-il préparé par l'entreprise ou par le client (SONEDE, CRDA…) ? | M13-5 |
| Q04 | Arrondi des taxes : par ligne ou sur le total ? | BR-X-14 |
| Q05 | Combien de marchés en cours, et combien sont financés par un bailleur étranger (TVA suspendue) ? | M13-1 |
| Q06 | Dans un groupement, qui facture : le mandataire seul ou chaque membre ? Par marché ? | M13-11 |
| Q07 | Quelles banques et quel format de relevé (Excel, PDF, CSV) ? | M15-7 |
| Q08 | Combien de caisses chantier, et quel fonds fixe par caisse ? | M15-5 |
| Q09 | Les cautions sont-elles toutes chez Banque 1 ? Suivez-vous les commissions ? | M15-8 |
| Q10 | Contrats ST : écrits avec prix par article, ou au forfait ? Le client agrée-t-il les ST ? | M16-1 |
| Q11 | Le comptable externe veut quel export (format, fréquence) ? | M20-2 |
| Q12 | Valorisation du stock : coût moyen ou dernier prix ? | M17-2 |
| Q13 | Faut-il les études de prix (M21) ou les offres se font-elles ailleurs (Excel) ? | D14 |
| Q14 | Pouvez-vous fournir 2–3 dossiers complets de marchés (bordereau, attachements, décomptes, cautions) ? Les vrais fichiers ne vont jamais dans le dépôt. | M13 tests |
| Q15 | Taux de retenue à la source appliqué par vos clients publics (1,5 % ?) | M13-5 |
| Q16 | Le « projet SOC-A finance » épinglé : pouvez-vous le coller ou l'envoyer ici ? | Intégrer son contenu |
| Q17 | Quels départements existent chez vous (administration, finance, technique, achats, magasin, chantier…) ? | SOC-1 |
| Q18 | Seuil au-dessus duquel une modification d'argent doit être « Validée » et pas seulement « Vue » ? Par qui ? | SOC-4 |
| Q19 | Donnez 2 chaînes réelles à modéliser en premier (ex. pose de conduite, coulage d'un réservoir, commande) avec leurs contrôles | SOC-7 |
| Q20 | Avez-vous déjà des sous-détails de prix (Excel d'étude) ou des rendements connus par article ? | M22-1 |
| Q21 | Délai réel moyen de paiement par client (SONEDE, CRDA…) sur vos derniers décomptes ? | M24-1 |
| Q22 | Facilités bancaires : découvert autorisé, taux, escompte de décomptes (mobilisation de créances) ? | M24-1 |
| Q23 | Fonds fixe et porteur de chaque caisse chantier ? Qui peut confirmer une réception de transit ? | `15` A4 |
| Q24 | Le comptable confirme-t-il : non-déductibilité des paiements en espèces ≥ 5 000 TND, comptes SCE pour le transit, les écarts et les dépôts, durée de conservation des pièces ? | `15` §2 |
| Q25 | Cautions en argent (blocage, chèque certifié) fréquentes, ou presque tout en garanties bancaires Banque 1 ? | `15` A7 |
| Q26 | Plancher de trésorerie et jour de mise à jour de la prévision à 13 semaines ? | `15` A11 |
| Q27 | Articles suivis en quantité dès R2 (tubes, ciment, gasoil, engins…) ? | `15` A12 |
| Q28 | Date de « nouveau départ » pour les contrôles de pièces ? | `15` A8 |

Questions détaillées par module (groupements, saisie unique, signature, HT/TTC, ST, trésorerie, pays) : voir `16-SAISIE-UNIQUE-GROUPEMENTS.md` §13.
