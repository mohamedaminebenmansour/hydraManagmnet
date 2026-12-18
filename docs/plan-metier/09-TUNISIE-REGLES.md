# 09 — Comment ça marche en Tunisie (règles qui touchent HYDRA)

Recherche du 12/12/2026. Chaque chiffre a sa source en bas de page. Tout chiffre est un
**paramètre daté** dans HYDRA, parce que les règles changent : le ministre de l'Équipement a
annoncé le 10/12/2026 une révision du décret 2014-1039 (cautions, financement et paiement des
marchés, délais), attendue au JORT début 2027.

## 1. Marchés publics de travaux (décret n° 2014-1039 du 13 mars 2014)

| Règle | Valeur | Article | Effet dans HYDRA |
|---|---|---|---|
| Caution provisoire | 0,5 % à 1,5 % du montant estimatif, fixé par l'acheteur | art. 57 | M21 : instrument « caution provisoire », mainlevée si perdu |
| Variation des quantités sans avenant | limite 20 % du montant du marché (sauf clause contraire) | art. 84 | M13 : contrôle `MARCHE_DEPASSEMENT` (WARN dès 15 %, BLOCK paramétrable à 20 %) |
| Modification du marché | avenant écrit, signé, approuvé par la commission de contrôle | art. 83–87 | M13 : avenant = document versionné qui crée une nouvelle version du détail estimatif |
| Sous-traitance | autorisation écrite préalable de l'acheteur ; paiement direct du ST possible si le cahier des charges le prévoit ; changement de ST = nouvel accord | art. 88–89 | M16 : contrat ST avec statut « agréé par le client » ; mode « paiement direct » |
| Avance de démarrage | 10 % pour les travaux ; 20 % obligatoire pour petites et moyennes entreprises si marché > 1 an (12 premiers mois) ; à défaut 5 % plafonné à 100 000 TND ; contre caution personnelle et solidaire ; durée > 3 mois | art. 92–96 | M13 : avance reçue + caution d'avance ; remboursée par retenue sur décomptes (art. 96) |
| Vérification du décompte provisoire (travaux) | 8 jours | art. 101 | M13 : échéance « vérification client » ; alerte au 9e jour |
| Motif de non-paiement | notifié sous 15 jours après vérification | art. 102 | M13 : statut « contesté » |
| Mandatement (ordre de paiement) | 30 jours après vérification (45 jours bâtiments civils en maîtrise déléguée) ; puis 15 jours pour le comptable public | art. 103 | M13 → M15 : date d'encaissement attendue = dépôt + 8 + 30 + 15 jours |
| Intérêts moratoires | au taux moyen du marché monétaire (BCT) en cas de retard de vérification, de notification ou de paiement | art. 101–103 | M13 : calcul indicatif des intérêts dus, à réclamer |
| Cautionnement définitif | max 3 % du montant initial + avenants (10 % si garantie sans retenue) | art. 105 | M13 / M15 : instrument « caution définitive » |
| Retenue de garantie | max 10 % des acomptes ; cautionnement + retenue ≤ 15 % du marché | art. 109–110 | M13 : taux par marché ; contrôle du plafond 15 % |
| Remplacement | cautionnement et retenue remplaçables par une caution personnelle et solidaire, à la demande du titulaire | art. 112 | M13 : option « RG remplacée par caution » (la retenue n'est alors plus déduite) |
| Restitution du cautionnement | 1 mois après réception (s'il y a retenue) ; 4 mois après réception définitive / fin de garantie sinon | art. 108 | M15 : alerte de mainlevée à la date calculée |
| Restitution de la retenue | 4 mois après réception définitive ou fin du délai de garantie | art. 111 | M13 : échéance « RG à récupérer » |
| Règlement définitif | soumis à la commission de contrôle sous 90 jours après réception définitive ; examen en 20 jours | art. 104 | M13 : décompte définitif avec ses délais |
| Pénalités de retard (exemple de CCAP) | 1/500 du montant par jour, plafond 5 % du montant final | CCAP IGPPP art. 10 | M13 : taux et plafond par marché |
| Dépôt des offres | en ligne sur TUNEPS | art. 77 | M21 : lien vers l'avis TUNEPS |

## 2. Fiscalité utile

| Sujet | Règle | Effet dans HYDRA | Statut |
|---|---|---|---|
| Facture électronique | Loi de finances 2026 : facture via la plateforme **El Fatoora (TTN)**, signature électronique, horodatage, identifiant unique ; étendue aux services au 01/01/2026, déploiement progressif ; 0,190 TND par facture + 10 TND/mois | M14 : la facture client doit pouvoir être émise ou exportée au format TTN ; numéro TTN conservé | sourcé ; calendrier précis à suivre |
| Certificats de retenue à la source (TEJ) | Plateforme TEJ obligatoire pour tous les contribuables au 01/01/2026 ; saisie ou dépôt XML ; certificat hors TEJ : amende 30 % de la retenue, minimum 50 TND (mise à jour 18/12/2026) | Export XML depuis les bons de paiement (V2, `45` §2.2) | sources : presse, idaraty.tn |
| Suspension de TVA et droits | Projets financés par **emprunts extérieurs affectés** : TVA suspendue sur achats de biens, services et travaux, sur attestation préalable de suspension ; contrats à partir du 01/01/2026 (LF 2026 art. 44, note commune n° 9/2026) | M13 : marché marqué « TVA suspendue » + n° d'attestation ; décompte sans TVA ; achats rattachés avec attestation | sourcé — **très fréquent en hydraulique (bailleurs étrangers)** |
| TVA taux normal | 19 % | paramètre daté | à confirmer avec le comptable |
| Retenue à la source sur paiements des marchés publics | 1,5 % des montants TTC (seuil 1 000 TND) | M13 : ligne RS du décompte ; certificat de retenue à collecter | **non confirmé par une source ouverte** (Q15) |
| Paiement en espèces > 5 000 TND | amende 20 % (min. 2 000 TND) pour le payeur | contrôle `CASH_PAYMENT_LIMIT` | issu de PLAN-V2 |
| Déclaration mensuelle (TVA, RS) | vers le 28 du mois suivant | routine du rôle Saisie | ROLES-ROUTINES, à confirmer |

## 3. Social (CNSS, régime général non agricole)

| Part | Taux 2025 |
|---|---|
| Employeur | 16,97 % à 20,57 % (dont accident du travail 0,4 % à 4 % selon le secteur ; BTP en haut de fourchette) |
| Salarié | 9,18 % |
| SMIG | 528,320 TND (48 h) ; 448,238 TND (40 h), au 01/01/2025 |

Effet dans HYDRA : pas de paie complète (décision). On enregistre la masse salariale par
projet et une **échéance CNSS trimestrielle** calculée au taux paramétré, pour la
trésorerie prévisionnelle et le coût chantier. Les attestations CNSS des sous-traitants
sont suivies dans M11.

## 4. Pratiques du secteur (constatées dans les données et les CCAP)

- Clients : SONEDE, CRDA, ONAS, communes, DGGREE ; financements souvent extérieurs (BAD, AFD,
  KfW, BEI) → TVA suspendue, exigences de reporting du bailleur.
- Paiements publics souvent en retard au-delà des délais légaux → suivre les intérêts
  moratoires et l'âge des décomptes déposés est un vrai gain.
- Groupements fréquents (mandataire + membres) ; chaque membre facture sa part ou le mandataire
  facture tout, selon le marché (paramètre « mode de paiement du groupement », déjà décidé).
- Retenue sur sous-traitants 10 %, parfois 5 % ou 0 % (données SOC-A).

## Sources ouvertes

- [Décret n° 2014-1039 du 13 mars 2014 (texte intégral)](https://legislation-securite.tn/latest-laws/decret-n-2014-1039-du-13-mars-2014-portant-reglementation-des-marches-publics/) — art. 57, 88–89, 92–112
- [Guide général des marchés publics 2015](https://www.rnta.tn/sites/default/files/2019-03/Guide%20g%C3%A9n%C3%A9ral%20des%20march%C3%A9s%20publics.pdf) — art. 84 (20 %), 83–87, 104
- [Guide d'accès aux marchés publics, CCI Bizerte](https://www.ccibizerte.org/tiny_mce/plugins/filemanager/files/Guide-dacces-aux-marches-publics-Version-Francaise.pdf) — caution provisoire, avance 20 % PME, TUNEPS
- [CCAP type IGPPP 01/2024](https://igppp.tn/sites/default/files/ERP%20IGPPP%2001-2024_6.pdf) — 3 %, 10 %, pénalités 1/500 plafond 5 %
- [Business News, 10/12/2026 — révision des marchés publics](https://businessnews.com.tn/2026/12/10/marches-publics-le-gouvernement-veut-desserrer-letau-sur-les-entreprises/1433188/)
- [Business News, 30/12/2025 — facture électronique au 01/01/2026](https://businessnews.com.tn/2025/12/30/facture-electronique-ce-qui-va-reellement-changer-a-partir-du-1er-janvier-2026/1380856/)
- [AllAfrica, 23/03/2026 — suspension TVA projets financés par emprunts extérieurs](https://fr.allafrica.com/stories/202603230262.html)
- [CLEISS — cotisations sociales en Tunisie](https://www.cleiss.fr/docs/cotisations/tunisie.html)
