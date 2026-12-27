# 52 — Toutes les questions au gérant, par catégorie (une seule liste)

> 20/12/2026. Rassemble, sans doublon, les questions encore ouvertes de `07`, `15`, `16`, `21`, `26`, `28`, `30`, `31`,
> `32`–`38`, `40`–`42`, `44`–`46`, `49`, `51`, `AUDIT-2026-12.md`, `docs/modules/terrain-mobile.md`, `tresorerie.md`,
> `docs/product/*`, de l'analyse des bons d'un chantier réel (PRJ-B) et du rapport « finance sans effort » du 20/12/2026.
> **Cette liste remplace la lecture des sections « Questions » de ces documents.** Les anciens numéros restent dans la colonne
> « Sources » pour retrouver le contexte. Une réponse reçue devient une décision (D-number) dans le document du module, puis la
> ligne passe dans la partie Z.
>
> Qui répond : **G** gérant · **F** finance et caisse · **C** comptable · **I** ingénieurs (chef de projet, conducteur, métreur) ·
> **CC** chef de chantier · **A** avocat ou conseiller. « Par défaut » = ce que HYDRA fait sans réponse (★ dans les docs d'origine).
>
> Les réponses remplies contiennent de vrais noms et montants : elles ne vont **pas** dans le dépôt (AGENTS.md §3).
> Pour un entretien, imprimer `28` et `51` (formulaires à cocher, partie F « regarder travailler » d'abord) ; cette liste sert à
> savoir **ce qui reste ouvert**.

## 0. Les 12 questions à poser en premier

Elles bloquent le mois d'essai ou les tâches `todo` de `TASKS.md` (T22–T31).

| # | Question | Bloque |
|---|---|---|
| 1 | Quel chantier pour le mois d'essai en double avec Excel (petit, en cours, avec un ST) ? Payé par le client ou par un titulaire (U-01) ? | Mois d'essai |
| 2 | Quelles banques, combien de comptes, et quel format de relevé (Excel, CSV, MT940, PDF) ? | T7, rapprochement |
| 3 | Combien de caisses chantier, quel fonds fixe, quel porteur ? | T25 |
| 4 | Seuils : visa unique sous quel montant ; deux personnes au-dessus de quel montant ; le chef de projet signe seul jusqu'à combien ? | `44` couloirs, T24 |
| 5 | Accepteriez-vous d'approuver une **liste de paiement par semaine**, et quel jour ? | `44`, T24 |
| 6 | Montant minimum par compte (plancher de trésorerie) ? | T31 (déjà réglable dans « État des comptes » ; sans réponse, pas d'alerte) |
| 7 | Sable, engins, carburant payés pour un ST : déduits de son décompte, offerts, selon le contrat ? | T24 |
| 8 | Avance maximale à un ST, taux et durée de sa retenue de garantie ? | T24 |
| 9 | Quel logiciel et quel format veut votre comptable, chaque mois, pour quel jour ? | Export comptable |
| 10 | Le comptable confirme-t-il les règles fiscales « à confirmer » (§K : espèces ≥ 5 000 DT, RS, taxe « 8 % » des ST) ? | `49` §9 |
| 11 | Le décompte client : qui le prépare, délai réel entre dépôt et paiement ? | T27, T31 |
| 12 | Si HYDRA ne pouvait faire qu'une seule chose pour vous cette année, laquelle ? Qu'est-ce qui vous ferait revenir à Excel ? | Priorités |

## A. Priorités et façon de travailler

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| A-01 | La seule chose que HYDRA doit faire pour vous faire gagner du temps cette année ? | G | — | `28` Q-FIN-01 |
| A-02 | Qu'est-ce qui vous ferait arrêter le logiciel et revenir à Excel et WhatsApp ? | G | — | `28` Q-FIN-02 |
| A-03 | Le matin, quelles sont les trois choses que vous voulez savoir en premier ? | G | Argent prouvé, à payer sous 7 jours, à encaisser | `51` P-01, `36` Q36 |
| A-04 | Pilote d'un mois sur un seul chantier, en double avec Excel : quel chantier ? | G | — | `33` Q26, `35` Q32 |
| A-05 | Peut-on chronométrer cinq tâches réelles avant HYDRA, puis après un mois ? (`51` partie F) | G, F | Oui | `51` F, `32` Q15, `33` Q24 |
| A-06 | Les trois problèmes qui vous ont coûté le plus cher sur vos chantiers passés ? | G | — | `42` Q5 |
| A-07 | Quelles listes regardez-vous chaque jour, avec quels filtres ? Quelles colonnes de votre Excel regardez-vous vraiment ? | G, F | — | `36` Q36, `51` F-11 |

## B. Organisation, rôles, droits, signatures

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| B-01 | Combien de personnes au bureau et sur chantier ? Qui fait quoi (métré, achats, paiements, ST, courrier, qualité) ? Quels départements ? | G | — | `28` Q-ENT-01/02, `07` Q17 |
| B-02 | Une même personne peut-elle demander **et** valider une dépense ? Sous quel montant ? | G | Deux personnes au-dessus du seuil rouge | `28` Q-ENT-04, `16` Q-U2 |
| B-03 | Qui prépare les bons de paiement, qui les signe aujourd'hui, et qui exécute le virement en banque en ligne ? | G | — | `16` Q-S1, `44` Q-BP1 |
| B-04 | Seuil vert et seuil rouge des paiements ; deux personnes au-delà du rouge, ou vous seul avec un motif ? | G | 2 000 et 20 000 TND ; seul possible avec motif journalisé | `44` Q-BP2/BP4, `32` Q9, `16` Q-U2 |
| B-05 | Jusqu'à quel montant le chef de projet signe-t-il seul ? (sur PRJ-B, il signe seul à partir d'un certain bon) | G | — | `49` Q3, `51` P-14, PRJ-B |
| B-06 | Quelles décisions gardez-vous pour vous (paiements, commandes, avances ST, nouveau fournisseur) ? | G | Seuils actuels de HYDRA | `51` P-04 |
| B-07 | Au-dessus de quel montant une modification d'argent doit-elle être « Validée » et pas seulement « Vue » ? | G | Réglage par société | `07` Q18 |
| B-08 | Qui peut créer un nouveau fournisseur ou sous-traitant ? | G | Achats et finance | `36` Q34 |
| B-09 | Quels documents et quels montants le chef de chantier ne doit-il pas voir ? Qui voit les montants d'un chantier ? | G, I | Le chantier voit ses opérations, pas les soldes | `34` Q28, `51` CP-05 |
| B-10 | Signature certifiée TunTrust (DigiGo) exigée au-dessus de quel montant ? Avez-vous déjà DigiGo, ID-Trust ou un cachet ? | G | 20 000 TND | `16` Q-S2/S3, `44` Q-BP8 |
| B-11 | Paiement en espèces : signature du bénéficiaire sur téléphone et photo de la CIN au-dessus de quel montant ? | G | 500 TND | `16` Q-S4 |
| B-12 | Faut-il encore imprimer les bons, ou seulement le PDF signé ? | G | PDF seulement | `16` Q-S6 |

## C. Sociétés, banques, groupements, partenaires

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| C-01 | Combien de sociétés dans HYDRA ? Combien de comptes bancaires par société, dans quelles banques ? | G | — | `16` Q-G1/G2, `07` Q07 |
| C-02 | Pour chaque groupement : membres, parts, mandataire, mode (M1 mandataire, M2 compte unique, M3 conjoint) ? Convention type (PDF) ? | G | Entité groupement, parts datées | `16` Q-G3/G4/G7 |
| C-03 | Les parts peuvent-elles changer pendant le marché ? Partage par parts, par lots ou par avancement ? | G | Oui avec date d'effet ; par parts | `16` Q-G5/G6 |
| C-04 | Qui facture le client dans un groupement : le mandataire seul ou chaque membre ? | G | Selon le marché | `07` Q06, `16` Q-H6 |
| C-05 | Le partenaire voit-il son relevé dans HYDRA, ou le reçoit-il en PDF signé ? Qui saisit quand il paie lui-même un fournisseur ? | G | PDF signé ; le mandataire saisit, le partenaire confirme | `16` Q-G8/G9 |
| C-06 | Appels de fonds et distributions formels (mode M2) ? | G | — | `16` Q-G10 |
| C-07 | Quand vous êtes sous-traitant du titulaire (PRJ-B) : qui calcule le relevé de partage, chaque combien, qui le signe ? Dernier solde signé par les deux ? | G | Relevé mensuel calculé par HYDRA | `32` Q5, `51` P-10 |
| C-08 | Les factures que le titulaire paie pour vous : comment les recevez-vous et les vérifiez-vous ? Facture-t-il le sable HT ou TTC ? | G, F | — | `32` Q6, `49` Q4 |
| C-09 | Sur PRJ-B, la part indiquée dans le fichier est-elle celle de SOC-A ou celle du titulaire ? Les libellés du fichier se contredisent | G | — | PRJ-B |
| C-10 | La trésorerie consolidée montre-t-elle votre part de chaque groupement, ou 100 % ? | G | Votre part, avec le détail | `16` Q-T2 |

## D. Paiements et bons de paiement

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| D-01 | Un petit bon répété (gasoil, électricité, loyer) peut-il être validé par les règles si vous le voyez dans un résumé et pouvez le retirer ? | G | Oui, après 3 mois | `44` Q-BP3 |
| D-02 | Conditions avant paiement : attestation fiscale, CNSS, assurance, RIB exigés pour quels tiers, au-dessus de quel montant ? | G | — | `16` Q-S5, `28` Q-ST-11 |
| D-03 | Pièce jointe obligatoire au-dessus de quel montant ? | G | Toujours, sauf ticket de caisse en lot | PRJ-B |
| D-04 | Un virement paie-t-il souvent plusieurs factures ? Où est noté le détail ? Mettez-vous une référence dans le libellé ? | F | — | `51` F-05, `44` Q-BP7 |
| D-05 | Chèques et traites émis mais pas encore débités : où sont-ils notés, combien en ce moment ? | F | — | `51` F-08 |
| D-06 | Sur PRJ-B : les 3 doublons probables ont-ils été payés deux fois ou un bon a-t-il été annulé ? Où sont les bons après le dernier scanné ? | F | — | PRJ-B |
| D-07 | Un compte personnel utilisé pour payer pour la société : à traiter comme « payé par le porteur » (dette de la société envers lui) ? | G, C | Oui | PRJ-B, `15` D31 |

## E. Banque et rapprochement

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| E-01 | Format du relevé par banque, fréquence, nombre de lignes par mois ? Une API existe-t-elle chez votre banque ? | F | Import une fois par semaine ; alerte après 15 jours | `07` Q07, `16` Q-U4, `44` Q-BP5/BP6, `51` F-04 |
| E-02 | Après un virement, combien de jours avant de le voir à la banque ? Un chèque ? | F | 5 jours ouvrés | `51` F-06 |
| E-03 | Délai maximal accepté entre l'opération et sa saisie avant alerte ? | G | 48 h | `16` Q-U3 |
| E-04 | Facilités bancaires : découvert, taux, escompte ou mobilisation de décomptes ? | G | — | `07` Q22 |

## F. Caisses chantier

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| F-01 | Chaque chef d'équipe a-t-il une caisse ? Montant confié, fonds fixe, porteur ? Une personne = une caisse pour tous ses chantiers ? | G, F | Une caisse par porteur | `07` Q08/Q23, `15` Q23, `26` Q39, `28` Q-CAI-01/02/03 |
| F-02 | Dépenses autorisées sans demander, montant maximum par dépense ? | G | — | `28` Q-CAI-04 |
| F-03 | Comment le chef rend-il compte (reçus, photo WhatsApp, cahier, Excel) ? Délai pour justifier ? | F, CC | 7 jours | `28` Q-CAI-05/07, `51` F-10, S-01 |
| F-04 | Comment la finance renvoie l'argent, et tous les combien ? Comment le porteur confirme qu'il l'a reçu ? Qui peut confirmer un transit ? | F, CC | — | `28` Q-CAI-06, `51` S-04, `15` Q23 |
| F-05 | Qui compte la caisse, et quand ? Quel écart est normal ? Que fait-on d'un écart ? Un arrêté du soir de 30 secondes ? | G, F | Chaque semaine ; écart décidé par le gérant | `51` F-09, `31` §7 |
| F-06 | Quand la caisse du chef est négative, qui le sait, en combien de jours est-il remboursé ? | F | « Payé par le porteur » | `33` Q16 |
| F-07 | Pourquoi deux copies de la caisse d'un même projet ? Laquelle est la vraie ? | F | — | `33` Q17 |
| F-08 | Le chef a-t-il l'argent du chantier mélangé avec le sien ? Internet sur le chantier ? Écrire, parler ou photo ? | CC | — | `51` S-02/03/05 |
| F-09 | Votre argent personnel entre-t-il dans la caisse de la société, ou l'inverse ? Comment le voir ? | G, C | Compte de l'associé, à part | `51` P-09 |
| F-10 | Plafond d'un ticket de caisse : 500 TND vous convient-il ? Au-dessus, bon pour paiement obligatoire. | G, F | 500 TND (réglage de la société) | `caisse-chantier.md` CB4, `49` §7 |
| F-11 | Part de l'argent payé avec un document : quel objectif par mois, et à partir de quand une alerte ? | G, F | Pas d'objectif avant la fin du mois d'essai, puis 90 % | T57, D191, `source-du-paiement.md` §7 |

## G. Achats, fournisseurs, factures reçues

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| G-01 | Qui fait la demande de matériel ? Combien d'offres avant d'acheter, au-dessus de quel montant ? Critères de choix ? | G, I | — | `28` Q-ACH-01/02/03 |
| G-02 | Paiement du fournisseur : avant, à la livraison, à N jours ? Connaissez-vous la date d'échéance de chaque facture ? | F | — | `28` Q-ACH-04, `51` F-07 |
| G-03 | Qui reçoit et signe le BL sur chantier ? | CC | — | `28` Q-ACH-05 |
| G-04 | Pourquoi un bon de commande est-il rectifié après l'envoi ? Qui le vérifie avant ? | I | — | `33` Q20 |
| G-05 | Une pièce non conforme ou remplacée : qui l'accepte, la facture change-t-elle ? | I | — | `33` Q19 |
| G-06 | Combien de factures reçues et émises par mois ? Comment arrivent-elles (papier, WhatsApp, e-mail) ? | G | — | `45` Q-FA2/FA6, rapport du 20/12 |
| G-07 | Vos fournisseurs envoient-ils déjà la facture El Fatoora (QR, référence TTN, fichier XML) ? | F | — | `45` Q-FA3 |
| G-08 | Une adresse e-mail dédiée aux factures, par société ? | G | Oui | `45` Q-FA7 |
| G-09 | Les pièces commandées pour un autre projet : comment les refacturez-vous au bon projet ou au partenaire ? | G | — | `33` Q21 |

## H. Sous-traitants

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| H-01 | Quelles formes de sous-traitance (tout compris, fourniture par vous, pose seule, régie, forfait) ? La plus fréquente ? | G | — | `28` Q-ST-01, `21` Q30, `SUBCONTRACT-MODEL` Q1 |
| H-02 | Contrat ou bon de commande écrit pour chaque ST ? Prix par article ou forfait ? Planning par mois ? | G | — | `07` Q10, `16` Q-ST1, `28` Q-ST-09 |
| H-03 | Le prix du ST : « prix du marché − X % » fixe, ou négocié ligne par ligne ? | G | — | `26` Q35, `28` Q-ST-02 |
| H-04 | Le ST est payé quand : après l'attachement, « payé quand payé », date fixe ? Par étapes, au mètre ou aux quantités, qui choisit ? | G | — | `26` Q36, `28` Q-ST-03, `33` Q18 |
| H-05 | Qui valide l'attachement du ST avant paiement ? | G | — | `28` Q-ST-04 |
| H-06 | Retenue de garantie du ST : taux, durée, libération ? Avance avant le début : montant, remboursement ? | G | — | `16` Q-ST2/ST3, `28` Q-ST-05/06, `SUBCONTRACT-MODEL` Q4 |
| H-07 | Ce que vous fournissez au ST (matériaux, gasoil, engins, logement) : déduit au coût, avec marge, offert ? À quel prix pour le gasoil ? | G, I | Selon le contrat | `28` Q-ST-07, `32` Q11, `49` Q1, `51` P-13 |
| H-08 | Le ST qui n'avance pas : que faites-vous ? Pénalité de retard, plafond ? | G | — | `28` Q-ST-08/10 |
| H-09 | Comment payez-vous le ST (virement, chèque, mandat, espèces) ? | F | — | `28` Q-ST-12 |
| H-10 | Clauses type (minimum de jours d'engin, congés, présence par mauvais temps) dans tous les contrats ? | G | — | `32` Q10 |
| H-11 | Les ST sont-ils autorisés par écrit par l'acheteur public ? Ont-ils donné la garantie de 20 % et leurs déclarations CNSS ? | G, A | — | `49` Q5, `51` P-15, PRJ-B |
| H-12 | Après la loi 2025-9 : payez-vous encore les ouvriers du tâcheron ? Votre conseiller a-t-il changé vos contrats ? | G, A | — | `28` Q-ST-13, `SUBCONTRACT-MODEL` Q2 |
| H-13 | Le ST accepterait-il d'être payé seulement sur les quantités saisies et vérifiées ? Voudrait-il voir sur son téléphone ce qu'on lui doit ? | G | — | `37` Q39, `38` Q42 |
| H-15 | (Voir aussi K-22.) Retenue à la source sur les paiements aux ST : quel taux appliquez-vous (1,5 %, 1 %, 0,5 %) et à partir de quel montant ? Sur le TTC ? Qui fait le certificat ? | A | — | T24d, `tunisia-rules` |
| H-16 | Pour un chantier déjà commencé, voulez-vous aussi saisir ses coûts d'avant HYDRA en un seul montant, pour avoir la marge depuis le début des travaux ? | G | Non : la marge commence après la situation de départ | T55, D190, `situation-de-depart` §9 |
| H-14 | Un compte HYDRA gratuit pour le ST, ou le chef d'équipe déclare pour lui ? Voit-il les prix du client ? Portail ST plus tard ? | G | Pas de prix client | `terrain-mobile` Q4, `SUBCONTRACT-MODEL` Q3/Q5, `16` Q-ST4 |

## I. Stock, matériel, engins, carburant

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| I-01 | Magasin ou dépôt central, ou tout acheté pour un chantier ? Matériel réutilisable, et comment savez-vous où il est ? | G | — | `16` Q-SK1, `42` Q2 |
| I-02 | Pourquoi faire entrer en stock ce qui est livré sur chantier (loi, comptable, coût, inventaire, contrôle) ? Peut-on demander au comptable ? | G, C | — | `28` Q-STK-01 |
| I-03 | Matériaux livrés pas encore posés : comptés à l'inventaire ? Inventaire du reste sur chantier : chaque mois, fin de chantier, jamais ? Livré > posé : comment le noter ? | G, C | — | `28` Q-STK-02/03/04 |
| I-04 | Valorisation du stock : coût moyen ou dernier prix ? Quels articles suivis en quantité dès le début (tubes, ciment, gasoil) ? | C | Coût moyen | `07` Q12/Q27, `15` Q27 |
| I-05 | Matériel du dépôt prêté à un chantier : facturé (location interne) ? Engins de la société : coût horaire interne ? | G | Oui (V2) | `42` Q3, `46` Q-IM6 |
| I-06 | Historique des pannes et du gasoil par engin ? Engins loués : qui suit la date de fin ? Jours d'engin payés inutilement ? | G | — | `42` Q4, `38` Q41 |
| I-07 | Un engin du partenaire partagé entre deux projets : qui pointe, qui paie quoi ? Notez-vous pour qui travaille un engin ? | G, CC | — | `33` Q22, `51` S-06 |

## J. Marché client : attachements, décomptes, avenants, encaissements

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| J-01 | Attachements signés chaque mois avec le client ? Sur quel modèle ? Le bureau de contrôle valide-t-il chaque attachement ? | I | — | `07` Q02, `28` Q-DEC-02 |
| J-02 | Le décompte est-il préparé par vous ou par le client ? Pourquoi son numéro diffère de l'attachement (toujours +1) ? | I | Deux numéros liés | `07` Q03, `32` Q1 |
| J-03 | Pièces obligatoires d'un dossier d'attachement (liste écrite du client) ? Combien de refus avant acceptation, pourquoi ? Heures par mois pour le préparer ? | I | — | `32` Q2/Q3/Q15 |
| J-04 | Délai réel entre dépôt du décompte et argent reçu, par client ? Étape la plus lente ? | G | — | `07` Q21, `28` Q-DEC-03, `32` Q4, `51` CP-04 |
| J-05 | Dépassement de quantité : avenant, ordre de service, tolérance en % ? À partir de quel écart prévenir le client ? | I | — | `26` Q37, `28` Q-DEC-01, `32` Q7 |
| J-06 | Travaux en plus avant l'accord écrit : qui décide, comment c'est tracé ? | G | — | `32` Q8 |
| J-07 | Le client paie-t-il la pose, l'essai et le remblai séparément, ou un prix global ? Par client ? | I | — | `21` Q31, `PROGRESS-AND-METRE` Q1 |
| J-08 | Qui mesure l'attachement final (topographe, client, métreur) ? Écart GPS / déclaré acceptable ? | I | — | `PROGRESS-AND-METRE` Q2/Q4 |
| J-09 | Délai consommé compté comme le client (ordres de service) ? Litige déjà eu ? Délai du CCAP et pénalités ? | I | — | `33` Q25, `41` Q8 |
| J-10 | Réserves du PV provisoire : qui les lève, en combien de temps, comment le client confirme ? | I | — | `32` Q12 |
| J-11 | Combien de marchés en cours, combien financés par un bailleur (TVA suspendue) ? | G | — | `07` Q05, `16` Q-H3 |
| J-12 | Compte avec le titulaire : qui le signe chaque mois, et quand un mois est-il fermé pour les deux sociétés ? | G | Fermé quand les deux l'ont accepté | `modules/market/titulaire.md` TL8 |

## K. Impôts et taxes (à faire confirmer par le comptable)

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| K-01 | Espèces : non-déductibilité et amende à partir de 5 000 TND ; plusieurs paiements en espèces sur la même facture comptés ensemble ? Avance d'un autre entrepreneur reçue en espèces : risque ? | C | Comptés ensemble ; HYDRA bloque avant l'envoi | `07` Q24, `15` Q24, `51` C-04/C-05 |
| K-02 | Vos clients publics retiennent-ils 25 % de la TVA et 1 % ou 1,5 % ? Sur le TTC ? Taux d'IS ? Crédits de RS récupérés ou accumulés ? | C | — | `07` Q15, `16` Q-H1/H4/H5 |
| K-03 | Retenue de garantie client sur le HT ou le TTC ? | C | Selon le marché | `16` Q-H2 |
| K-04 | Arrondi des taxes : par ligne ou sur le total ? | C | — | `07` Q04 |
| K-05 | (Détaillé en K-19 à K-24 ; HYDRA calcule au paiement, T101.) RS fournisseurs : calculée à la facture ou au paiement ? Taux ? Qui produit les certificats sur TEJ, à partir de quoi ? | C | — | `51` C-03, `45` Q-FA5 |
| K-06 | La ligne « HTVA » à 8 % dans les décomptes ST : quelle taxe, quel taux, quelle base ? Le ST donne-t-il une facture ? | C | — | `49` Q2, `51` C-07, PRJ-B |
| K-07 | Vos décomptes à l'État doivent-ils passer par El Fatoora ? Les travaux sont-ils des « services » au sens de la LF 2026 ? | C | Fichiers préparés, dépôt manuel | `45` Q-FA1 |
| K-08 | Mentions obligatoires de vos factures et décomptes (droit de timbre, TVA suspendue) ? | C | — | `45` Q-FA4 |
| K-09 | Dates réelles : déclaration mensuelle, CNSS, acomptes, déclaration employeur ? | C | — | `51` C-02 |
| K-10 | Numérotation des factures émises : une seule série par société, recommencée chaque année ? Les avoirs ont-ils leur propre série ? | C | Une série par société et par année ; avoirs à part | `core/FIELD-LESSONS.md` B2, B3 |
| K-11 | La facture doit-elle montrer la retenue à la source et un « Net à payer », ou seulement le TTC ? Droit de timbre 1 DT sur chaque facture ? | C | TTC seul ; timbre 1 DT | `core/FIELD-LESSONS.md` B5 |
| K-12 | Droit de timbre sur les factures aux clients publics : dû ou non ? Le client le paie-t-il en plus du décompte ? | C | 1 DT sur la facture, à part, pas ajouté au compte du marché | `modules/sales/spec.md` IF11 |
| K-13 | Le décompte signé vaut-il facture, ou faut-il une facture séparée ? | C | Facture séparée | `modules/sales/spec.md` §13 |
| K-14 | L'avance de démarrage demande-t-elle une facture, avec TVA ? | C | Rien avant la réponse | `modules/sales/spec.md` §13 |
| K-15 | Notre part chez un titulaire : la TVA se calcule-t-elle avant ou après la retenue de garantie ? Le titulaire nous retient-il la RS, à quel taux et sur quel montant ? | C | TVA après la garantie ; RS 1 % du TTC (un cas réel) | `modules/market/titulaire.md` TL1 |
| K-16 | Facturons-nous au titulaire toute notre part, et lui ses fournitures (deux factures), ou seulement le net ? | C | Deux factures, aucune compensation dans la TVA | `modules/market/titulaire.md` §11 |
| K-17 | Un associé paie un fournisseur à notre place : quel compte et quel papier faut-il ? Peut-il arriver que l'associé doive de l'argent à la société, et qu'est-ce que cela coûte ? | G, C | Compte courant d'associé ; HYDRA avertit si l'associé devient débiteur | `docs/modules/cash/compte-courant.md` CC5 |
| K-18 | Taxes d'une facture d'achat : la FODEC est-elle une charge du chantier (non récupérée) ? Entre-t-elle toujours dans la base de la TVA ? Le timbre du fournisseur est-il 1 DT ? | C | FODEC 1 % dans la base de la TVA, timbre 1 DT, coût du chantier au HT seul | `modules/purchase/taxes-achat.md` |
| K-19 | Retenue sur nos paiements : le taux suit-il le régime du **fournisseur** (1 % société à 20 %, 1,5 % personne ou société à 35/40 %, 0,5 % société à 10 %) ? Où lire son régime : une attestation, sa facture, TEJ ? | C | Oui, selon la note commune 6/2025 ; la règle est choisie une fois sur la fiche du tiers | `modules/cash/retenue-a-la-source.md` RS1, RS3 |
| K-20 | Le minimum de 1 000 DT TTC se regarde sur la facture, sur chaque paiement, ou sur le total de plusieurs factures payées ensemble ? | C | Sur le total de la facture ; sans facture, sur le paiement | RS6 |
| K-21 | Le timbre (1 DT) est-il exclu de la base de la retenue ? Existe-t-il un seuil pour le timbre d'une facture de travaux ? | C | Timbre exclu ; pas de seuil trouvé, sauf les grandes surfaces depuis le 01/01/2026 | RS5 |
| K-22 | Sous-traitants et tâcherons : même retenue que les fournisseurs ? Et quand il n'y a pas de facture ? | C | Même liste de règles ; sans facture, HYDRA n'écrit la retenue que si le payeur la choisit | RS6, H-15 |
| K-23 | Quels fournisseurs sont exonérés (auto-entrepreneurs au 01/01/2027, attestation de non-retenue, sociétés exportatrices), et quel papier garder ? | C | « Sans retenue » sur la fiche du tiers, avec le motif | RS3 |
| K-24 | Qui fait les attestations sur TEJ, une par paiement ou une par mois ? Avant quelle date les remettre ? La déclaration est-elle bien le 28 ? | C | Une par fournisseur et par mois, avant la fin du mois suivant ; déclaration le 28 (réglable) | RS10, RS11 |

## L. Comptable externe : export, clôture, conservation

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| L-01 | Que vous faut-il chaque mois, dans quel format, pour quel jour ? Quel logiciel ? Que devez-vous redemander chaque mois ? | C | — | `07` Q11, `16` Q-C1, `51` C-01/C-08 |
| L-02 | Compte d'attente pour les transferts entre nos comptes (transit) ? Compte des écarts de caisse (charge ou produit) ? Limite d'auto-validation par rôle ? | C | — | `51` C-06, `tresorerie.md` §13, `07` Q24 |
| L-03 | Conservation des pièces : 10 ans ? Papier ou scan ? Où gardez-vous les décharges ? | C, G | Scan dans HYDRA | `31` §7, `07` Q24, `28` Q-DOC-02 |
| L-04 | Clôture : caisses chaque semaine et tout chaque mois ? | F | Oui | `16` Q-C2 |
| L-05 | Date de « nouveau départ » pour les contrôles de pièces ? | G | Début du mois d'essai | `07` Q28, `15` Q28 |

## M. Coût, marge, imputation, estimation

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| M-01 | Quand un chantier « gagne », que regardez-vous ? La finance suit-elle la marge par article aujourd'hui ? | G | « Encaissé − payé », jamais « bénéfice » avant T27 | `51` P-06, `35` Q33 |
| M-02 | Frais du bureau partagés entre chantiers ? Comment ? | G | À part, dans « Siège » | `51` P-07 |
| M-03 | Un chantier peut-il prendre l'argent d'un autre ? Faut-il noter qu'il doit le rendre ? | G | Oui, noté | `51` P-08 |
| M-04 | Comment savez-vous qu'une dépense est pour un chantier ou pour le bureau ? Comment classez-vous une dépense aujourd'hui ? | G, F | — | `46` Q-IM1, `51` F-12 |
| M-05 | Le chef de chantier peut-il dire pour quel ouvrage est un achat ? Qui connaît le mieux l'article ? Quand vous commandez du gravier, savez-vous pour quel lot ? | I | Liste courte d'ouvrages | `46` Q-IM2/IM3, `35` Q31 |
| M-06 | Au démarrage, exiger seulement le lot pour tous les projets ? | G | Oui, puis monter | `46` Q-IM4 |
| M-07 | Dépenses communes (gasoil, camion, gardien) : répartir par jours, par litres, à parts fixes ? | G | Par bons de gasoil ou jours, sinon parts fixes | `46` Q-IM5 |
| M-08 | Quel dépassement voulez-vous connaître avant qu'il arrive (quantité, prix, carburant, ST, main-d'œuvre) ? Le chef de projet sait-il le reste à dépenser ? | I | — | `51` CP-01/02/03/06 |
| M-09 | Sous-détails de prix et rendements connus par article ? Bordereaux de vos offres passées (gagnées et perdues) avec vos prix ? | G | — | `07` Q20, `40` Q2/Q3, `42` Q1 |
| M-10 | Études de prix dans HYDRA, ou elles restent dans Excel ? Le site des bordereaux est-il TUNEPS, en PDF texte ? | G | — | `07` Q13, `40` Q1 |
| M-11 | Questions de l'offre lot 2 (ratio coffrage, poses à 0 DT, carrière, engins, ouvriers, eau d'essai, métallerie) | G, I | — | `40` Q4/Q5, `41` Q1–Q7 |
| M-12 | Pour un appel d'offres : le bordereau arrive-t-il toujours en Word (TUNEPS) ? Qui prépare les prix, combien d'heures par offre ? Gardez-vous les prix des concurrents lus à l'ouverture des plis ? | G, I | Import Word ; prix des concurrents gardés | `core/FIELD-LESSONS.md` C1, C10 |
| M-13 | Combien d'appels d'offres préparez-vous par an ? Combien de jours par offre ? | G | Module à construire à partir d'une offre par mois environ | `modules/tender/spec.md` §11 |
| M-14 | Après un rabais, le marché signé contient-il des prix réduits un par un, ou le rabais est-il retiré sur chaque décompte ? | G, C | Demandé à la création du chantier | `modules/tender/spec.md` TD10 |

## N. Trésorerie et prévision

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| N-01 | Plancher par compte et par caisse en dessous duquel vous voulez une alerte ? | G | Pas d'alerte de minimum | `07` Q26, `16` Q-T1, `51` P-03 |
| N-02 | Jour de mise à jour de la prévision à 13 semaines ? Comment savez-vous aujourd'hui combien vous avez partout ? | G | Lundi | `07` Q26, `51` P-02 |
| N-03 | Cautions : presque toutes chez Banque 1 en garanties, ou souvent en argent bloqué ou chèque certifié ? Suivez-vous les commissions ? | G | — | `07` Q09/Q25, `15` Q25 |
| N-04 | Quelles alertes voulez-vous recevoir vous-même (trois au plus) ? | G | Compte sous le minimum, écart de banque | `51` P-11 |
| N-05 | Le récap du lundi : dans HYDRA, PDF, e-mail ? En français ou en arabe ? À quelle heure ? | G | Dans HYDRA, français ; par e-mail le lundi aux personnes choisies, à activer (T61, D209) | `51` P-12, `30` §8 |
| N-06 | Une facture fournisseur sans date d'échéance : à combien de jours la payez-vous en général ? (la prévision la place aujourd'hui à 30 jours) | F | 30 jours, « échéance supposée » | `prevision-13-semaines.md` PV3 |

## O. Documents et courrier

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| O-01 | Qui numérote aujourd'hui les documents ? Le client impose-t-il un format ? | I | — | `34` Q27 |
| O-02 | Comment envoyez-vous les documents au client et au BET ? Gardez-vous une preuve ? Accepteriez-vous que chaque document montre « chez qui » il est et depuis combien de jours ? | G, I | Oui | `34` Q29, `32` Q14 |
| O-03 | Un plan ou un profil modifié : gardez-vous l'ancienne version ? Quelle version est la bonne (« nouveau », « VF », « actualisé ») ? Qui décide ? | I | Versions A, B, C | `34` Q30, `32` Q13 |
| O-04 | Lettres en arabe : modèles Word ? Peut-on avoir les modèles vides ? | G | — | `26` Q38, `28` Q-DOC-01 |

## P. Terrain, mobile, notifications, cartes

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| P-01 | Les chefs de chantier et ST ont-ils un téléphone Android récent ? iPhone aussi ? Qui le paie ? Réseau sur les chantiers ? | G | Android d'abord | `21` Q29, `37` Q38, `terrain-mobile` Q3 |
| P-02 | Combien de ST et d'équipes sur un chantier en même temps ? | G | — | `37` Q37 |
| P-03 | Libellés en arabe pour le terrain ? | G | Arabe d'abord sur la face Terrain | `21` Q34 |
| P-04 | WhatsApp professionnel au nom de la société (vérification Meta) pour les notifications ? | G | Non au début | `21` Q33, `30` §8 |
| P-05 | Quels événements doivent vous réveiller la nuit ? Qui est le suivant si le chef de chantier ne répond pas en 15 minutes ? | G | — | `30` §8 |
| P-06 | Votre rapport journalier de chantier : qui le lit, pour quelle décision ? | CC | — | `33` Q23 |
| P-07 | Une photo reçue au bureau : qu'est-ce qui manque le plus (netteté, endroit, échelle) ? | F, I | — | `38` Q40 |
| P-08 | Tracés en KML ou DXF, ou plans papier ? Plans des concessionnaires en numérique ? Le client voit-il une carte en lecture ? | I | — | `21` Q32, `PROGRESS-AND-METRE` Q3, `PROJECT-MAP` Q2/Q3 |
| P-09 | Fonds de carte : source gratuite pour le pilote, puis payante ou hébergée avant de vendre ? | G | Gratuite pour le pilote | `terrain-mobile` Q5, `PROJECT-MAP` Q1 |

## Q. Plateforme, sécurité, dépôt

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| Q-01 | Le dépôt doit-il rester public ? | G | Privé avant le mois d'essai | `AUDIT` §7 |
| Q-02 | Le projet Supabase de test peut-il être coupé ? | G | — | `AUDIT` §7 |
| Q-03 | Pousser le dernier code de l'application terrain (l'ancien dossier a des commits absents de GitHub) | G | — | `terrain-mobile` Q1 |
| Q-04 | Accepteriez-vous un code (SMS ou application) à chaque connexion depuis un nouvel appareil ? | G | — | `36` Q35 |
| Q-05 | Délai d'escalade d'une alerte non traitée (J+2, J+5) ? Résumé par e-mail chaque jour ? | G | — | revue socle du 19/12 |

## R. Pays et avenir

| # | Question | Qui | Par défaut | Sources |
|---|---|---|---|---|
| R-01 | L'Afrique : quel pays en premier, et quand ? Mobile money ou chantiers hors de Tunisie ? | G | — | `16` Q-P1/P2 |

## U. Réseau, mesure par tronçon et ordre du plan (23/12/2026)

Questions du plan `docs/product/planning-2026-12-22/11-REAL-SITE-FILE-AND-PLAN.md`. **Aucune n'arrête tout le travail** : sans réponse, on applique « Par défaut ».
« Changer plus tard » dit le prix d'une autre réponse : **petit** = un réglage ou une étape déplacée ; **moyen** = une branche ; **grand** = données déjà saisies à reprendre.

| # | Question | Qui | Par défaut | Nécessaire avant | Changer plus tard |
|---|---|---|---|---|---|
| U-01 | Le chantier d'essai (A-04) est-il payé par le client, ou par un titulaire ? | G | Un chantier payé par le client | Le mois d'essai (T12). Titulaire : T26 passe avant | Petit : l'ordre change, pas le code |
| U-02 | Quand un avenant change un prix, le travail déjà facturé garde-t-il l'ancien prix ? | G, I | Oui ; le nouveau prix compte seulement pour la suite (fait, T86) | Le premier avenant réel | Grand après des décomptes réels |
| U-03 | Vos marchés ont-ils une révision de prix ? Avec quelle formule ? | G, I | Non : HYDRA ne la calcule pas | Le mois d'essai, si oui | Moyen : une ligne de plus au décompte |
| U-04 | Dates de dépôt et de paiement des cinq derniers décomptes clients ? (complète J-04) | G, F | Aucun délai inventé : la prévision dit « date inconnue » | T65 | Petit |
| U-05 | Si deux articles ont presque le même nom, qui dit que c'est le même ? | I | HYDRA propose, l'ingénieur confirme ; jamais de fusion automatique | Aucun arrêt ; fait ainsi (T87, D210) | Grand après une mauvaise fusion : d'où la confirmation |
| U-06 | Qui signe la mesure finale avec l'ingénieur du client ? (complète J-08) | G, I | Le métreur, sinon le chef de projet | N2 | Petit : un droit à donner |
| U-07 | Tranchée : profondeur mesurée, ou profondeur du marché ? | I | Celle du marché | N2 | Moyen |
| U-08 | Le client signe 390 m sur 400 m posés : que deviennent les 10 m ? | G, I | Ils restent « à facturer » et reviennent au décompte suivant | N2 | Petit |
| U-09 | Avant d'accepter un travail, quelqu'un du bureau doit-il l'avoir vu sur place ? | G | Non, mais son absence est écrite | N2 | Petit : un réglage |
| U-10 | Sur le chantier, dit-on « du point 1 au point 35 » ou « de R3 à R4 » ? | CC, I | Les points du profil en long | M0 et le téléphone (F2) | Petit : deux noms pour la même place |
| U-11 | Fourniture du tuyau : facturée après le PV de constat ? Qui doit le signer ? | G, I | Oui, avec un PV signé par le client | N3 | Petit |
| U-12 | Reste de tuyau (livré − posé − compté) : à partir de quel écart faut-il une alerte ? | G, I | L'écart est montré, sans alerte | N3 | Petit : un réglage |
| U-13 | Essai de pression ou de béton absent : HYDRA bloque-t-il le décompte ? | G | Non, il avertit (fait, T96) | Aucun arrêt | Petit : « Entreprise », « Contrôles » |
| U-14 | Quel chantier et quel chef d'équipe pour l'essai sur papier (M0) ? Le dessinateur peut-il donner les profils en Excel ? | G | Celui du mois d'essai ; sinon saisie depuis le PDF | M0, N1 | Petit |

Fait depuis : T87, T79, T88, T85, T65. Accords encore demandés : T89 (corriger la spécification des tracés), T106 étape 1 (une demande garde son circuit). L'état est dans `TASKS.md`.

## V. Délai du marché, arrêts, courriers et argent à réclamer (23/12/2026)

**Rien n'est bloqué** : sans réponse, HYDRA applique « Par défaut ». Chaque défaut est un réglage ou un champ : le changer ne demande pas de code.

| # | Question | Qui | Par défaut | Où le changer |
|---|---|---|---|---|
| V-01 | Sous combien de jours vos CCAP demandent-ils de signaler un arrêt au client ? Aucune règle générale sûre trouvée dans le décret | G, I | 15 jours après le premier jour d'arrêt | « Arrêts » → « Règles », et la fiche contrat |
| V-02 | Sous combien de jours écrire des réserves sur un ordre de service ? | G, I | 15 jours après la réception | Les mêmes |
| V-03 | La pénalité de retard se compte-t-elle sur le montant HT ou TTC, initial ou après avenants ? | G, C | Montant HT du marché actuel | Fiche contrat, « Montant de base » |
| V-04 | Un ordre de service seul suffit-il chez vos clients pour ajouter des jours, ou faut-il toujours un avenant ? (décret 2014-1039, art. 83 : avenant) | G | HYDRA accepte les deux papiers et garde lequel | Rien à changer |
| V-05 | Une demande sans preuve doit-elle être bloquée ? | G | Non, HYDRA avertit | « Règles », « Demande sans preuve » |
| V-06 | Comment écrivez-vous vos numéros de courrier, et quel est le dernier numéro de cette année ? Une série par société ou par chantier ? | G | `COU-2026-0001`, une série par société et par année | « Courriers » → « Règles ». Une série par chantier demande du code |
| V-07 | Qui signe les courriers, et qui rapporte la copie avec le cachet ? Sous combien de jours ? | G | « Le Gérant » ; 3 jours | « Règles » |
| V-08 | Pouvez-vous donner vos lettres habituelles (sans vrais noms) pour remplacer nos modèles ? Certaines sont-elles en arabe ? | G | Sept modèles en français, à relire ; l'arabe s'imprime de droite à gauche | « Règles », « Modèles de courrier » |
| V-09 | Quel taux d'intérêt de retard utilisez-vous, à partir de quelles dates, et sur 360 ou 365 jours ? | G + comptable | Aucun taux dans HYDRA ; 365 jours, intérêts simples | « À réclamer » → « Règles et taux » |
| V-10 | Demandez-vous l'avance d'habitude ? Se calcule-t-elle sur le montant HT ou TTC ? | G | Proposée si la fiche contrat dit un pourcentage ; estimée sur le HT, montant modifiable | Fiche contrat |
| V-11 | Quelle formule d'actualisation des prix écrivent vos marchés, et avec quels indices ? | G + études | Après 120 jours, HYDRA propose ; le montant est saisi par une personne | « Règles et taux » pour les jours ; la formule demande du code |
| V-12 | Qui suit ces réclamations : le chef de projet ou la finance ? | G | Les deux peuvent décider | Rôles |
| V-13 | Réclamez-vous vraiment les intérêts à un client public, ou seulement à partir d'un certain montant ? | G | Proposés à partir de 100 TND ; « Ne pas réclamer » garde la raison | « Règles et taux » |

## W. Contrôles avant d'agir (T96, T97, T103)

Tout se règle dans « Entreprise », onglet « Contrôles ». Sans réponse, HYDRA garde la valeur par défaut.

| # | Question | Qui | Par défaut | Où le changer |
|---|---|---|---|---|
| W-01 | Quels essais vos clients demandent-ils, pour quels articles ? Un essai de pression par quelle longueur ? | I, G | Pression, étanchéité, désinfection, béton 28 jours, compactage ; une personne confirme article par article | « Contrôles », liste « Essais » |
| W-02 | Le chef de chantier saisit-il lui-même les PV d'essai ? | G | Non : conducteur, chef de projet, finance ou achats | Rôles et accès |
| W-03 | Le client signe-t-il un cumul ou seulement la quantité du mois ? | I | Le cumul ; un article absent du papier garde son cumul d'avant | Code (petit) |
| W-04 | Peut-on émettre un décompte sans attachement signé ? Ou avec une quantité différente ? | G | Oui, avec un avertissement | « Contrôles » |
| W-05 | Pour quels marchés l'acheteur doit-il accepter le sous-traitant par écrit ? (complète H-11) | G, I | HYDRA demande la réponse sur chaque contrat | Contrat, onglet « Contrat » |
| W-06 | Quelles clauses doivent toujours être dans un contrat de sous-traitance ? (complète H-10) | G | Fournitures, déductions, retenue de garantie, pénalités, assurances | « Contrôles », liste des clauses |
| W-07 | Un associé ou un salarié payé comme sous-traitant : qui certifie son travail ? | G | Une autre personne, sinon HYDRA bloque | « Contrôles » |
| W-08 | Prix du sous-traitant : « marché moins combien » ? Quel écart acceptez-vous ? | G | Pas de règle : HYDRA prévient au-dessus du prix du client | Contrat, et « Contrôles » |
| W-09 | « Au-dessus de 1 000 TND il faut quelque chose comme ça » : pensiez-vous au timbre, à la retenue à la source ou à un visa ? | G | Retenue : T100 à T102. Commande sans visa : avertissement dès 1 000 TND | « Contrôles », « Taux » |
| W-10 | Quel numéro voulez-vous sur vos bons de commande ? | G, A | BC-2026-0001 | « Contrôles » |
| W-11 | Quelle perte acceptez-vous sur le tuyau et le béton (2 %, 5 %) ? À partir de quand une commande est-elle « en double » ? | I, A | 0 % de dépassement ; 30 jours | « Contrôles » |

## X. Rôles, fiche du jour et page d'un article (T59, T110 à T115, 23/12/2026)

| # | Question | Qui | Par défaut | Où le changer |
|---|---|---|---|---|
| X-01 | L'acheteur et l'ingénieur doivent-ils voir les prix du client ? | G | Non | Rôles, « Voir les prix du client » |
| X-02 | Le métreur peut-il accepter les saisies du chantier ? | G | Oui, sur ses chantiers | Rôles, « Vérifier les saisies de terrain » |
| X-03 | Combien coûte une heure de chaque métier et de chaque engin pour l'entreprise ? | G, F | Vide : heures comptées, aucun montant | « Fiches du jour », « Métiers et engins » |
| X-04 | Faut-il le nom de chaque ouvrier (pointage, paie) ? | G | Non : un nombre par métier | Étape RH |
| X-05 | Qui a fait le travail : le chef de chantier peut-il le dire lui-même ? | G | Non : la personne qui vérifie | Code (petit) |
| X-06 | Une fiche peut-elle être changée après le mois clôturé ? | G | Oui, avec son historique : elle ne porte aucun montant | Code (petit) |

## Y. Erreurs de saisie et contrôles (T120, 24/12/2026)

| # | Question | Qui | Par défaut | Où le changer |
|---|---|---|---|---|
| Y-01 | À partir de quel dépassement du bordereau faut-il un motif, sur le chantier et au décompte ? | G, C | 20 % | « Contrôles » |
| Y-02 | Un numéro de chèque déjà utilisé : prévenir, demander un motif ou bloquer ? | G, F | Demander un motif | « Contrôles » |
| Y-03 | Qui peut annuler une réception : le magasinier seul, ou avec le bureau ? | G | Celui qui reçoit, avec un motif | Rôles, « Saisir un mouvement de stock » |
| Y-04 | Une facture fournisseur datée d'un mois clôturé doit-elle être signalée ? | G, F | Oui : prévenir, pendant la saisie et avant la validation (D253) | « Contrôles » |
| Y-05 | Après combien de mois une voix du chantier peut-elle, ou doit-elle, être supprimée ? Une voix à l'origine d'un paiement doit-elle rester aussi longtemps que la facture ? (T186) | G, avocat, comptable | Jamais supprimée tant que rien n'est choisi | « À écouter », « Qui écoute ? » |
| Y-06 | La personne qui a parlé doit-elle être prévenue quand sa voix est masquée ou supprimée ? (T186) | G, avocat | Non : elle voit la ligne sur son message | Code (petit) |
| Y-07 | Les délais d'un contrat de sous-traitance se comptent-ils en jours du calendrier ou en jours ouvrés ? (T177) | G, avocat | Jours du calendrier, comme sur le papier étudié | Code (petit : `ContractClock`) |
| Y-08 | Des paliers de retard : une part de la garantie, ou du contrat ? Que se passe-t-il au-delà du dernier palier ? (T177) | G, avocat | Part de la garantie ; le dernier palier reste | Code (petit) |
| Y-09 | Peut-on déduire un retard, promettre des ouvriers payés pendant notre retard, ou ne payer qu'après le client ? (T177) | Avocat | HYDRA calcule et prévient ; une personne décide ; aucune règle de droit n'est affirmée | « Contrôles » |
| Y-10 | Un message reçu le vendredi soir : le délai pour apporter commence-t-il le vendredi ou le jour ouvré suivant ? (T178) | Gérant | Le vendredi : le jour où il a parlé | le contrat du sous-traitant |
| Y-11 | Une saisie refusée que personne ne renvoie jamais : la voix du refus est-elle gardée sans fin, ou supprimée après le délai ? (T197) | Gérant, avocat | Gardée : la saisie est encore « À corriger » | la protection des données |
| Y-12 | Une relance envoyée par e-mail ou WhatsApp est-elle une preuve face à un client, un fournisseur ou un juge ? Faut-il aussi un envoi recommandé, et quand ? (T191) | Avocat | HYDRA garde la lettre, qui a dit l'avoir envoyée, quand et comment ; la copie avec cachet reste possible | la force des relances |
| Y-13 | Lire les quatre textes de départ des contrats de sous-traitance, en français et en arabe : que manque-t-il, qu'est-ce qui est faux ? Quand le contrat est dans les deux langues, laquelle compte ? (T179) | Avocat | « à faire lire par votre avocat » reste sur chaque page ; le français compte, un réglage | les textes, et la langue qui compte |
| Y-14 | Combien de litres par heure pour chaque engin ? Un écart de 20 % est-il le bon chiffre avant de demander une explication ? (T41) | Gérant, mécanicien | chaque engin est comparé avec ses six mois d'avant ; 20 %, un réglage | un chiffre par engin, et le pourcentage |
| Y-15 | Quand une entreprise arrête HYDRA : combien de temps garder ses données, qui demande l'effacement, et que faut-il garder pour les impôts ou la CNSS ? (T201) | Gérant, avocat | HYDRA n'efface rien ; l'entreprise peut tout emporter elle-même | une durée, et qui signe la demande |
| Y-16 | Au 31 décembre, quelle méthode pour la valeur du matériel non posé : dernier prix d'achat, ou prix moyen ? (T145) | Expert-comptable | dernier prix d'achat connu ce jour-là, écrit sur la page et dans l'Excel | le nom de la méthode |
| Y-17 | Qui, sur un chantier, relit les mots en arabe de HYDRA ? Personne ne l'a encore fait. (T230, T248) | Gérant | les mots arabes sont éteints au départ ; chacun les allume sur son téléphone | le nom d'une personne, et les mots à corriger |
| Y-18 | Faut-il montrer les avances données à un ouvrier à côté de ses jours travaillés ? Ce n'est jamais une paie. (T225) | Gérant | rien n'est montré | oui ou non, et qui peut le voir |
| Y-19 | Qui a le droit de voir ce qu'un problème a coûté ? Le sous-traitant concerné doit-il le savoir ? (T268) | Gérant | ceux qui voient déjà les coûts, et la personne qui a écrit le chiffre ; le sous-traitant n'a pas de compte | des noms ou des fonctions |
| Y-20 | Les listes de départ sont-elles bonnes : sortes de problème, endroits difficiles, choses à préparer ? (T267, T271) | Ingénieur, chef de chantier | 14 sortes de problème et 8 endroits difficiles, écrits d'après des guides de pose, à corriger dans Entreprise, Contrôles | des mots à changer, ajouter ou retirer |
| Y-21 | Chez vous, l'essai de pression se fait-il avant ou après le remblai, et sur quelle longueur ? (T265, T272) | Ingénieur | essai avant remblai ; HYDRA prévient, sans jamais bloquer | l'ordre réel, et la règle : rien, prévenir, demander pourquoi |

## Z. Déjà répondu ou mis de côté

| Question | Réponse | Source |
|---|---|---|
| Socle complet avant le métier | Décidé par le gérant le 12/12/2026 | `07` D20 |
| Structure « partie argent seulement » avant le moteur d'argent | Demandé par le gérant | `07` D44 |
| Le serveur se connecte-t-il avec `hydra_app` ? | Oui | `AUDIT` §7 Q1 |
| Les données de l'application terrain sont-elles réelles ? | Données de test seulement | `terrain-mobile` Q2 |
| Spec v1.0 et projet finance épinglé à partager | Remplacés par les docs 15–51 et le dossier de l'ancien outil sur le PC du gérant | `07` Q01, Q16 |
| Notes vocales utilisées pour apprendre le darija au système ; lecture automatique (OCR) des factures et des bons scannés | **Mis de côté par D160** : aucun modèle d'IA pour l'instant | `38` Q43, `45` A3, `32` F12 |
| Lire les pièces par un service d'IA externe ? (rapport « finance sans effort ») | **Non** pour l'instant (D160) | Gérant, 20/12/2026 |
