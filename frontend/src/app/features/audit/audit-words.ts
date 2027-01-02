import { formatAmount } from '@app/core/models/cash.model';

/**
 * The words of the « Journal d'activité »: every code the server writes in `event_log`, in French. Pure; tested in audit-words.spec.ts.
 * The server test `AuditWordsTest` reads this file and fails when a new code of the backend has no words here.
 */
export interface Look { icon: string; color: string; soft: string; label: string }

const tone = (name: 'ok' | 'wait' | 'bad' | 'info') => ({ color: `var(--hy-${name})`, soft: `var(--hy-${name}-soft)` });
const PLAIN = { color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };

export const ACTIONS: Record<string, string> = {
  // connexion et comptes
  LOGIN_SUCCESS: 'Connexion', LOGIN_FAILURE: 'Connexion refusée', LOGOUT: 'Déconnexion',
  FORGOT_PASSWORD_REQUESTED: 'Mot de passe oublié : lien demandé', RESET_LINK_SENT: 'Lien de réinitialisation envoyé', INVITATION_RESENT: 'Invitation renvoyée',
  PASSWORD_CHANGED: 'Mot de passe changé', PASSWORD_RESET: 'Mot de passe réinitialisé', PASSWORD_RESET_BY_TOKEN: 'Mot de passe réinitialisé par lien',
  SECOND_STEP_ON: 'Connexion en deux étapes activée', SECOND_STEP_OFF: 'Connexion en deux étapes arrêtée', SECOND_STEP_RESET: 'Connexion en deux étapes remise à zéro par un responsable',
  PHONE_SIGN_IN: 'Connexion sur un téléphone', PHONE_STOPPED: 'Téléphone arrêté', PHONE_CODE: 'Code pour connecter un téléphone', PHONE_SETTING: 'Règles des téléphones modifiées',
  SUB_DOOR_OPENED: 'Accès au téléphone ouvert pour les sous-traitants', SUB_DOOR_CLOSED: 'Accès au téléphone fermé pour les sous-traitants', SUB_ACCESS_OPENED: 'Accès donné à un sous-traitant', SUB_ACCESS_CLOSED: 'Accès d\'un sous-traitant fermé', SUB_PROPOSAL_ACCEPTED: 'Envoi d\'un sous-traitant confirmé', SUB_PROPOSAL_REFUSED: 'Envoi d\'un sous-traitant refusé',
  SECOND_STEP_CODES: 'Nouveaux codes de secours', SECOND_STEP_PAPER: 'Connexion avec un code de secours', SECOND_STEP_FAILURE: 'Code de connexion refusé', SECOND_STEP_RULE: 'Règle de la connexion en deux étapes modifiée',
  ACCOUNT_ACTIVATED: 'Compte activé', PROFILE_UPDATED: 'Profil modifié',
  USER_CREATED: 'Utilisateur créé', USER_UPDATED: 'Utilisateur modifié', USER_ROLES_UPDATED: 'Rôles modifiés', USER_ABSENCE_SET: 'Absence enregistrée',
  USER_DEACTIVATED: 'Utilisateur désactivé', USER_REACTIVATED: 'Utilisateur réactivé', USER_LEFT_WITH_MONEY: "Personne partie avec de l'argent à rendre", TOXIC_PAIR_OVERRIDDEN: 'Cumul de droits accepté',
  ROLE_CREATED: 'Rôle créé', ROLE_DUPLICATED: 'Rôle copié', ROLE_UPDATED: 'Rôle modifié',
  // entreprise
  ORG_BOOTSTRAPPED: 'Entreprise ouverte dans HYDRA', COMPANY_PROFILE_UPDATED: "Fiche de l'entreprise modifiée",
  NOTICE_SETTINGS_CHANGED: "Réglage de l'e-mail du matin modifié", COMPANY_LOGO_UPDATED: 'Logo changé', COMPANY_LOGO_REMOVED: 'Logo supprimé',
  GROUPEMENT_CREATED: 'Groupement créé', GROUPEMENT_UPDATED: 'Groupement modifié', GROUPEMENT_ARCHIVED: 'Groupement archivé',
  PERIOD_CLOSED: 'Mois clôturé', PERIOD_REOPENED: 'Mois rouvert', CHECK_RULES_CHANGED: 'Réglages des contrôles modifiés',
  // chantiers
  PROJECT_CREATED: 'Chantier créé', PROJECT_UPDATED: 'Chantier modifié', PROJECT_CLOSED: 'Chantier clôturé', PROJECT_REOPENED: 'Chantier rouvert', PROJECT_DELETED: 'Chantier supprimé', PROJECT_FOLDERS_ENSURED: 'Dossiers du chantier préparés',
  PROJECT_MEMBER_ADDED: "Personne ajoutée à l'équipe", PROJECT_MEMBER_UPDATED: "Rôle dans l'équipe modifié", PROJECT_MEMBER_REMOVED: "Personne retirée de l'équipe",
  PROJECT_ROLE_ASSIGNED: 'Rôle du circuit attribué', PROJECT_ROLE_UNASSIGNED: 'Rôle du circuit retiré',
  OUVRAGE_CREATED: 'Ouvrage créé', OUVRAGE_UPDATED: 'Ouvrage modifié', OUVRAGE_DELETED: 'Ouvrage supprimé',
  BORDEREAU_IMPORTED: 'Bordereau importé', BORDEREAU_VERSION_CREATED: 'Version du bordereau créée', BORDEREAU_VERSION_ACTIVATED: 'Version du bordereau activée',
  LIST_IMPORTED: 'Liste Excel importée', LIST_IMPORT_UNDONE: 'Import Excel annulé',
  BANK_OPENING_TYPED: 'Solde de départ d\'un compte écrit à la main',
  BANK_OPENING_TAKEN: 'Solde de départ d\'un compte repris', COMPANY_SIZE_STARTED: 'Mise en route : taille de l\'entreprise choisie', COMPANY_START_MARKED: 'Mise en route : ligne répondue', COMPANY_START_UNMARKED: 'Mise en route : ligne remise',
  SITE_START_SKIPPED: 'Dossier de départ : ligne pas nécessaire', SITE_START_RESTORED: 'Dossier de départ : ligne remise',
  BORDEREAU_ARTICLES_ANSWERED: 'Articles du bordereau confirmés',
  BORDEREAU_ARTICLES_ADDED: 'Articles ajoutés à la main',
  BORDEREAU_ARTICLE_REMOVED: 'Article retiré du bordereau',
  BORDEREAU_ARTICLE_PRICED: 'Prix d\'un article changé',
  BORDEREAU_ARTICLE_STOPPED: 'Article arrêté',
  BORDEREAU_ARTICLE_RESUMED: 'Article repris',
  ARTICLE_PICTURE_CHOSEN: 'Image d\'un article choisie',
  BORDEREAU_LIMIT_CHANGED: 'Alerte avenant changée',
  BORDEREAU_LINE_UPDATED: 'Ligne du bordereau modifiée', BORDEREAU_LINES_OUVRAGE_ASSIGNED: 'Lignes du bordereau rangées par ouvrage',
  STARTING_BALANCE_CHECKED: 'Solde de départ vérifié', STARTING_BALANCE_UNCHECKED: 'Solde de départ remis « non vérifié »',
  STOCK_EXIT_CREATED: 'Sortie de matériel écrite', FUEL_EXIT_CONFIRMED: 'Gasoil sorti du dépôt confirmé', FUEL_EXIT_REFUSED: 'Gasoil pas sorti du dépôt', FUEL_TICKET_ADDED: 'Ticket de gasoil joint', SITE_DAY_CREATED: 'Fiche du jour écrite', SITE_DAY_CHANGED: 'Fiche du jour modifiée', SITE_RESOURCE_CHANGED: 'Métier ou engin modifié',
  MACHINE_DOWN: 'Engin en panne', MACHINE_MISSING: 'Pièce manquante notée', MACHINE_REPAIRED: 'Engin réparé', MACHINE_NAMED: 'Engin nommé sur un papier',
  DATA_TAKEOUT_ASKED: 'Téléchargement de toutes les données demandé', DATA_TAKEN_OUT: 'Toutes les données emportées',
  SUPPORT_OPENED: 'Accès du support ouvert', SUPPORT_ENTERED: 'Support entré', SUPPORT_CLOSED: 'Accès du support fermé', SUPPORT_CLOSED_ALONE: 'Accès du support fermé tout seul, à l’heure',
  FUEL_EXPLAINED: 'Écart de gasoil expliqué', MACHINE_BURNS: 'Litres par heure d’un engin écrits',
  SITE_RESOURCE_ADDED: 'Métier ou engin ajouté', SITE_CONDITION_ADDED: 'Condition de chantier ajoutée', SITE_CONDITION_ARCHIVED: 'Condition de chantier retirée',
  CREW_NAMES_ON: 'Noms des employés activés', CREW_NAMES_OFF: 'Noms des employés cachés', CREW_PEOPLE_IMPORTED: 'Nos gens : liste importée', CREW_PERSON_ADDED: 'Employé ajouté', CREW_PERSON_CHANGED: 'Employé modifié', CREW_NAME_ERASED: 'Nom d\'employé effacé',
  SITE_TEAM_CREATED: 'Équipe de chantier créée', SITE_TEAM_CHANGED: 'Équipe de chantier changée', SITE_TEAM_ARCHIVED: 'Équipe de chantier retirée',
  SITE_REQUEST_ASKED: 'Demande du chantier envoyée', SITE_REQUEST_ACCEPTED: 'Demande du chantier acceptée', SITE_REQUEST_REFUSED: 'Demande du chantier refusée',
  SITE_REQUEST_CANCELLED: 'Demande du chantier retirée', SITE_REQUEST_EXPLAINED: 'Demande urgente expliquée', SITE_REQUEST_TO_BUY: 'Demande du chantier passée aux achats', SITE_REQUEST_SERVED: 'Demande du chantier servie',
  VOICE_RECEIVED: 'Message du chantier reçu', VOICE_TAKEN: 'Message du chantier pris en main', VOICE_TURNED: 'Demande ou problème fait d\'un message', VOICE_ASKED: 'Question posée sur un message',
  TROUBLE_ANSWERED: 'Souci lu par le gérant', TRIAL_LIMITS: 'Limites de l\'essai changées', TRIAL_ARABIC: 'Texte arabe des fiches : relu, ou à relire',
  VOICE_REPLIED: 'Réponse à une question ajoutée', VOICE_ENDED: 'Message du chantier terminé', VOICE_REOPENED: 'Message du chantier rouvert', VOICE_CORRECTED: 'Message du chantier corrigé', VOICE_GIVEN: 'Message du chantier confié à une personne', VOICE_SETTING: 'Personne qui écoute changée', VOICE_HIDDEN: 'Son masqué : message privé', VOICE_SHOWN: 'Son remis', VOICE_ERASED: 'Son supprimé pour toujours', VOICE_KEEP_SETTING: 'Durée de garde des sons changée',
  SITE_PAPER_CHANGED: 'Type d\'un papier changé',
  SITE_ENTRY_CREATED: 'Saisie de terrain envoyée', SITE_ENTRY_ACCEPTED: 'Saisie de terrain acceptée', SITE_ENTRY_REFUSED: 'Saisie de terrain refusée', SITE_ENTRY_CANCELLED: 'Quantité du terrain annulée',
  // documents
  DOCUMENT_CREATED: 'Document créé', DOCUMENT_UPLOADED: 'Document déposé', DOCUMENT_REVISION_UPLOADED: 'Nouvelle révision déposée', DOCUMENT_BACK_TO_DRAFT: 'Document remis en brouillon : nouvelle révision à valider',
  DOCUMENT_UPDATED: 'Document modifié',
  DOCUMENT_DELETED: 'Document supprimé', DOCUMENT_TICKET_LINKED: 'Document lié à un signalement', DOCUMENT_ATTACHED_TO_MOVEMENT: 'Pièce jointe à une opération',
  FOLDER_ACCESS_SEEDED: 'Accès aux dossiers préparés', FOLDER_ACCESS_GRANTED: 'Accès à un dossier accordé', FOLDER_ACCESS_REVOKED: 'Accès à un dossier retiré',
  FINANCE_FOLDER_CREATED: 'Dossier Finance créé', STOCK_FOLDER_CREATED: 'Dossier Stock créé', TAG_CREATED: 'Étiquette créée', TAG_DELETED: 'Étiquette supprimée',
  // signalements
  TICKET_CREATED: 'Signalement créé', TICKET_UPDATED: 'Signalement modifié', TICKET_STATUS_CHANGED: 'Signalement : état changé', TICKET_CLOSED: 'Signalement fermé',
  TICKET_APPROVED_BY_PROCESS: 'Signalement approuvé par le circuit',
  // circuits de visa
  PROCESS_TEMPLATE_CREATED: 'Modèle de circuit créé', PROCESS_TEMPLATE_COPIED: 'Modèle de circuit copié', PROCESS_TEMPLATE_UPDATED: 'Modèle de circuit modifié',
  PROCESS_TEMPLATE_DELETED: 'Modèle de circuit supprimé', PROCESS_TEMPLATE_ASSIGNED: 'Circuit attribué à un chantier', PROCESS_STEP_ADDED: 'Étape ajoutée au modèle',
  PROCESS_STEP_UPDATED: 'Étape du modèle modifiée', PROCESS_STEP_DELETED: 'Étape du modèle supprimée', PROCESS_STEPS_REORDERED: 'Étapes du modèle remises en ordre',
  STEP_BACK_TO_GERANT: 'Étape revenue au gérant',
  PROCESS_STARTED: 'Circuit démarré', PROCESS_COMPLETED: 'Circuit terminé', PROCESS_REJECTED: 'Circuit refusé', PROCESS_CANCELLED: 'Circuit annulé',
  PROCESS_STEP_REASSIGNED: 'Étape confiée à une autre personne', STEP_STARTED: 'Étape commencée', STEP_COMPLETED: 'Étape validée', STEP_REJECTED: 'Étape refusée',
  STEP_PARTIAL_APPROVAL: "Un des visas de l'étape donné", STEP_COMPLETED_BY_SUBSTITUTE: 'Étape validée par le remplaçant', STEP_OWNER_OVERRIDE: 'Étape validée par le gérant à la place',
  STEP_PASSED_OVER: 'Niveau passé : personne, ou la personne qui demande', STEP_REMINDED: 'Rappel : une étape sans réponse', STEP_TO_REPLACEMENT: 'Étape confiée au remplaçant, sans réponse', STEP_CLIMBED: 'Étape montée au-dessus, sans réponse',
  SIZE_CIRCUIT_CHOSEN: 'Choix de qui décide des commandes',
  // argent
  CASH_POT_CREATED: 'Caisse créée', CASH_BANK_POT_CREATED: 'Compte bancaire créé', CASH_CURRENT_CREATED: 'Compte courant créé', CASH_POT_HOLDER_SET: 'Responsable de caisse désigné', CASH_BOX_SETTINGS: 'Réglages de la caisse modifiés',
  CASH_SETTINGS_CHANGED: 'Réglages de la trésorerie modifiés', PAY_CIRCUIT_CHOSEN: 'Choix de qui valide les paiements', USUAL_CONDITIONS_CHANGED: 'Conditions habituelles des contrats modifiées', PAYMENT_SETTINGS_SAVED: 'Réglages des paiements modifiés',
  CASH_MOVEMENT_CREATED: 'Opération créée', CASH_MOVEMENT_SUBMITTED: 'Opération envoyée au visa', CASH_MOVEMENT_POSTED: 'Opération comptabilisée',
  CASH_MOVEMENT_WITHDRAWN: 'Demande reprise par son auteur', CASH_MOVEMENT_REJECTED: 'Opération refusée', CASH_MOVEMENT_REVERSED: 'Opération contre-passée', CASH_MOVEMENT_VOIDED: 'Opération annulée',
  CASH_VOID_REQUESTED: 'Annulation demandée', CASH_DRAFT_CANCELLED: 'Brouillon annulé', CASH_TRANSIT_CONFIRMED: 'Argent reçu confirmé',
  CASH_COUNTED: 'Caisse comptée', CASH_COUNT_SIGNED: 'Comptage signé', CASH_HANDOVER_SIGNED: 'Passation de caisse signée', CASH_GAP_EXPLAINED: 'Écart de caisse expliqué',
  MONEY_REQUESTED: 'Argent demandé par le chantier', MONEY_REQUEST_GRANTED: 'Demande d\'argent acceptée', MONEY_REQUEST_REFUSED: 'Demande d\'argent refusée',
  CASH_GAP_DECIDED: 'Écart de caisse décidé', CASH_SURPRISE_ASKED: 'Comptage surprise demandé', CASH_SURPRISE_CANCELLED: 'Comptage surprise annulé',
  CASH_BATCH_CREATED: 'Relevé de caisse créé', CASH_BATCH_FILES: 'Pièces du relevé de caisse changées', CASH_BATCH_VALIDATED: 'Relevé de caisse validé',
  CASH_BATCH_REFILL_SENT: 'Réapprovisionnement envoyé', CASH_BATCH_CANCELLED: 'Relevé de caisse annulé',
  PAYMENT_VOUCHER_OPENED: 'Bon pour paiement ouvert', PAYMENT_VOUCHER_PROOF: 'Preuve du bon pour paiement jointe', PAYMENT_REASON_WRITTEN: 'Raison écrite pour un paiement sans document', PAYMENT_SOURCE_ATTACHED: 'Document ajouté à un paiement', PAYMENT_LINKED_TO_FACTURE: 'Paiement lié à une facture',
  MONEY_ALERT_RULES_CHANGED: "Règles d'alerte modifiées", TAX_CALENDAR_CHANGED: 'Échéances fiscales modifiées',
  FORECAST_ITEM_ADDED: 'Prévision ajoutée', FORECAST_ITEM_CHANGED: 'Prévision modifiée', FORECAST_ITEM_REMOVED: 'Prévision supprimée',
  // banque
  BANK_STATEMENT_IMPORTED: 'Relevé bancaire importé', BANK_LINE_MATCHED: 'Ligne de banque rapprochée', BANK_LINE_UNMATCHED: 'Rapprochement défait',
  BANK_LINE_REVIEWED: 'Ligne de banque revue', BANK_LINE_MOVEMENT_PROPOSED: 'Opération proposée depuis la banque', BANK_LINE_MOVEMENT_CREATED: 'Opération créée depuis la banque',
  BANK_LINE_NOT_ENTERED_CONFIRMED: 'Ligne de banque non saisie confirmée', BANK_LINE_PROPOSAL_APPROVED: 'Proposition de la banque acceptée',
  BANK_LINE_PROPOSAL_DROPPED: 'Proposition de la banque abandonnée',
  // tiers
  PARTY_CREATED: 'Tiers créé', PARTY_TERMS_CHANGED: 'Conditions du tiers modifiées', PARTY_BLOCKED: 'Tiers bloqué', PARTY_UNBLOCKED: 'Tiers débloqué', PARTY_COMPLETED: 'Fiche du tiers complétée',
  PARTY_ADDRESS_CHANGED: 'Adresse du tiers modifiée', PARTY_MERGED: 'Tiers fusionnés',
  PARTY_RIB_PROPOSED: 'RIB proposé', PARTY_RIB_APPROVED: 'RIB validé', PAYMENT_ACCOUNT_CHECKED: 'Compte d\'un virement vérifié', PARTY_RIB_REFUSED: 'RIB refusé', PARTY_RIB_CANCELLED: 'RIB annulé',
  // achats
  STOCK_BC_CREATED: 'Commande créée', STOCK_BC_UPDATED: 'Commande modifiée', STOCK_BC_LINE_ADDED: 'Ligne de commande ajoutée', STOCK_BC_LINE_UPDATED: 'Ligne de commande modifiée',
  STOCK_BC_LINE_REMOVED: 'Ligne de commande supprimée', STOCK_BC_SUBMITTED: 'Commande envoyée au visa', STOCK_BC_VISA_WITHDRAWN: 'Commande retirée du visa',
  STOCK_BC_APPROVED: 'Commande approuvée', STOCK_BC_REJECTED: 'Commande refusée', STOCK_BC_PRICE_TO_APPROVE: 'Nouveau prix de commande à approuver', STOCK_BC_PRICE_APPROVED: 'Nouveau prix de commande approuvé',
  STOCK_BC_PRICE_REJECTED: 'Nouveau prix de commande refusé', STOCK_BC_CONFIRMED: 'Commande confirmée', STOCK_BC_CORRECTED: 'Commande corrigée',
  STOCK_BC_CLOSED: 'Commande soldée', STOCK_BC_CANCELLED: 'Commande annulée', STOCK_BC_DOCUMENT_LINKED: 'Document lié à la commande',
  STOCK_BL_CREATED: 'Réception créée', STOCK_BL_LINE_ADDED: 'Ligne de réception ajoutée', STOCK_BL_LINE_UPDATED: 'Ligne de réception modifiée',
  STOCK_BL_LINE_REMOVED: 'Ligne de réception supprimée', STOCK_BL_POSTED: 'Réception validée', STOCK_BL_CANCELLED: 'Réception annulée',
  STOCK_HOLDER_ACT: 'Matériel rendu ou expliqué', STOCK_HOLDER_ACT_CANCELLED: 'Matériel rendu ou expliqué : annulé',
  STOCK_BL_CONFIRMED: 'Livraison confirmée', STOCK_BL_CLAIMED: 'Manque réclamé au fournisseur',
  STOCK_BL_SURPLUS_KEEP: 'Livré en trop : gardé', STOCK_BL_SURPLUS_RETURN: 'Livré en trop : à rendre', STOCK_BL_SURPLUS_GONE: 'Livré en trop : reparti chez le fournisseur',
  STOCK_BL_DOCUMENT_LINKED: 'Document lié à la réception', PURCHASE_DELIVERY_PRICED: 'Livraison valorisée',
  STOCK_FACTURE_CREATED: 'Facture créée', STOCK_FACTURE_UPDATED: 'Facture modifiée', STOCK_FACTURE_LINE_UPDATED: 'Ligne de facture modifiée',
  STOCK_FACTURE_LINE_REMOVED: 'Ligne de facture supprimée', STOCK_FACTURE_VALIDATED: 'Facture validée', STOCK_FACTURE_CREDITED: 'Avoir du fournisseur écrit', STOCK_FACTURE_CORRECTED: 'Facture corrigée', STOCK_FACTURE_GAP_ACCEPTED: 'Écart de facture accepté',
  STOCK_FACTURE_CANCELLED: 'Facture annulée', STOCK_FACTURE_DOCUMENT_LINKED: 'Document lié à la facture', INVOICE_MATCH_RULE_CHANGED: 'Règle de contrôle des factures modifiée',
  // stock et coûts
  STOCK_ITEM_CREATED: 'Article créé', STOCK_ITEM_UPDATED: 'Article modifié', STOCK_ITEM_ALIAS_CREATED: "Autre nom d'article ajouté", STOCK_ITEM_ALIAS_DELETED: "Autre nom d'article supprimé",
  ITEM_CODE_CHANGED: "Code d'article corrigé", ITEM_STOPPED: 'Article retiré', ITEM_RESUMED: 'Article remis', ITEM_FAMILY_CREATED: "Famille d'articles ajoutée", ITEM_FAMILY_CHANGED: "Famille d'articles modifiée",
  STOCK_LOCATION_CREATED: 'Lieu de stock créé', STOCK_MOVE_CREATED: 'Mouvement de stock créé', STOCK_MOVE_REVERSED: 'Mouvement de stock annulé',
  STOCK_MOVE_DOCUMENT_LINKED: 'Document lié au mouvement de stock', COST_KEY_SAVED: 'Clé de répartition enregistrée',
  // marchés et sous-traitance
  MARKET_CREATED: 'Marché créé', MARKET_CHANGED: 'Marché modifié', MARKET_DECOMPTE_OPENED: 'Décompte ouvert', MARKET_DECOMPTE_CHANGED: 'Décompte modifié',
  MARKET_DECOMPTE_ISSUED: 'Décompte émis', MARKET_DECOMPTE_CANCELLED: 'Décompte émis repris en brouillon', MARKET_DECOMPTE_ABANDONED: 'Décompte abandonné',
  MARKET_EXPECTED_SET: 'Date d\'encaissement donnée', MARKET_EXPECTED_CLEARED: 'Date d\'encaissement retirée', MATERIAL_APPROVAL_ADDED: 'Agrément de matériel ajouté', MATERIAL_APPROVAL_CHANGED: 'Agrément de matériel changé', MATERIAL_APPROVAL_PAPER: 'Papier joint à un agrément', MATERIAL_APPROVAL_REMOVED: 'Agrément de matériel retiré', DATED_PAPER_ADDED: 'Papier à renouveler ajouté', DATED_PAPER_RENEWED: 'Papier renouvelé', DATED_PAPER_CHANGED: 'Papier à renouveler corrigé', DATED_PAPER_PAPER: 'Papier joint à sa ligne', DATED_PAPER_CLOSED: 'Papier plus suivi', MARKET_ACCEPTANCE_SAID: 'Marché : réceptions et garantie', MARKET_RETENTION_DATES: 'Dates de la retenue de garantie changées',
  MARKET_RETENTION_BACK: 'Retenue de garantie rendue', MARKET_RETENTION_UNMARKED: 'Encaissement rendu aux décomptes', MARKET_CAUTION_ADDED: 'Caution ajoutée', MARKET_CAUTION_CHANGED: 'Caution modifiée',
  DELAY_SETTINGS_CHANGED: 'Règles des délais et des arrêts changées', STOP_CAUSE_SAVED: 'Cause d\'arrêt enregistrée', CONTRACT_CARD_SAVED: 'Fiche contrat enregistrée',
  SERVICE_ORDER_ADDED: 'Ordre de service enregistré', SERVICE_ORDER_CANCELLED: 'Ordre de service annulé', SERVICE_ORDER_RESERVES: 'Réserves sur un ordre de service',
  EXTRA_NOTED: 'Travail en plus noté', EXTRA_CHANGED: 'Travail en plus modifié', EXTRA_FILE_ADDED: 'Photo ou ordre joint à un travail en plus', EXTRA_PRICED: 'Prix d\'un travail en plus',
  EXTRA_DROPPED: 'Travail en plus non demandé au client', EXTRA_TAKEN_BACK: 'Travail en plus à demander de nouveau', EXTRA_CANCELLED: 'Travail en plus annulé', EXTRA_SETTINGS_CHANGED: 'Règles des travaux en plus modifiées',
  STOP_DECLARED: 'Arrêt de chantier déclaré', STOP_CHANGED: 'Arrêt de chantier modifié', STOP_ENDED: 'Fin d\'un arrêt de chantier', STOP_CANCELLED: 'Arrêt de chantier annulé',
  STOP_FILE_ADDED: 'Fichier ajouté à un arrêt', STOP_FILE_REMOVED: 'Fichier retiré d\'un arrêt', STOP_REQUESTED: 'Arrêt demandé au client', STOP_REFUSED: 'Arrêt refusé par le client',
  STOP_STEP_UNDONE: 'Étape d\'un arrêt annulée',
  CLAIM_CREATED: 'Réclamation décidée', CLAIM_DROPPED: 'Réclamation abandonnée', CLAIM_CHANGED: 'Réclamation modifiée', CLAIM_ASKED: 'Réclamation demandée au client', CLAIM_ACCEPTED: 'Réclamation acceptée par le client',
  CLAIM_REFUSED: 'Réclamation refusée par le client', CLAIM_STEP_CANCELLED: 'Étape d\'une réclamation annulée', CLAIM_CANCELLED: 'Réclamation annulée', CLAIM_SETTINGS_CHANGED: 'Règles des réclamations changées',
  INTEREST_RATE_ADDED: 'Taux d\'intérêt ajouté', INTEREST_RATE_REMOVED: 'Taux d\'intérêt retiré',
  LETTER_DRAFTED: 'Courrier écrit', LETTER_RECEIVED: 'Courrier reçu enregistré', LETTER_CHANGED: 'Courrier modifié', LETTER_ISSUED: 'Courrier numéroté', LETTER_STAMPED: 'Cachet joint à un courrier',
  LETTER_FILE_ADDED: 'Fichier ajouté à un courrier', LETTER_FILE_REMOVED: 'Fichier retiré d\'un courrier', LETTER_CLOSED: 'Courrier terminé', LETTER_REOPENED: 'Courrier rouvert', LETTER_CANCELLED: 'Courrier annulé',
  REMINDER_WRITTEN: 'Relance écrite', REMINDER_SENT: 'Relance dite envoyée',
  LETTER_MODEL_SAVED: 'Modèle de courrier enregistré', LETTER_SETTINGS_CHANGED: 'Règles des courriers changées',
  MARKET_CAUTION_RELEASED: 'Caution récupérée', MARKET_CAUTION_REMOVED: 'Caution retirée',
  TAX_RATE_ADDED: 'Taux légal enregistré', TAX_RATE_CANCELLED: 'Taux légal annulé',
  QUOTE_CREATED: 'Devis fournisseur saisi', QUOTE_CHANGED: 'Devis fournisseur modifié', QUOTE_CHECKED: 'Devis fournisseur vérifié', QUOTE_CORRECTED: 'Correction de devis ouverte',
  QUOTE_CANCELLED: 'Devis fournisseur annulé', QUOTE_LINE_LINKED: 'Ligne de devis reliée à un article', QUOTE_PAPER_ADDED: 'Papier du devis ajouté',
  PRICE_REQUEST_CREATED: 'Besoin à comparer créé', PRICE_REQUEST_CHANGED: 'Besoin à comparer modifié', PRICE_REQUEST_CANCELLED: 'Besoin à comparer annulé',
  PURCHASE_TAX_ADDED: 'Taxe sur les achats ajoutée', PURCHASE_TAX_CHANGED: 'Taxe sur les achats changée', PURCHASE_TAX_CANCELLED: "Valeur d'une taxe annulée",
  WITHHOLDING_SKIPPED: 'Retenue à la source changée à la main', WITHHOLDING_SETTLED: "Retenues versées à l'État", WITHHOLDING_UNSETTLED: "Versement à l'État délié",
  CERTIFICATE_GIVEN: 'Attestation de retenue faite', CERTIFICATE_RECEIVED: 'Attestation de retenue reçue', CERTIFICATE_CANCELLED: 'Attestation de retenue annulée',
  PURCHASE_TAX_STOPPED: 'Taxe sur les achats arrêtée', PURCHASE_TAX_RESUMED: 'Taxe sur les achats proposée de nouveau',
  MARKET_BILL_FILED: 'Décompte déposé', MARKET_BILL_SHORT: 'Décompte payé en partie : raison écrite', MARKET_BILL_RETURNED: 'Décompte renvoyé par le client', MARKET_BILL_ACCEPTED: 'Décompte accepté par le client',
  MARKET_BILL_SENT: 'Décompte envoyé au paiement', MARKET_BILL_STEP_CANCELLED: 'Étape d\'un décompte annulée', MARKET_RECEIPT_PLACED: 'Encaissement placé sur des décomptes',
  MARKET_RECEIPT_AUTO: 'Encaissement rendu au calcul automatique', MARKET_DELAYS_CHANGED: 'Délais du client changés',
  MARKET_OPENING_RECORDED: 'Situation de départ du marché saisie', MARKET_OPENING_CORRECTED: 'Situation de départ du marché corrigée', MARKET_OPENING_REMOVED: 'Situation de départ du marché retirée',
  SUB_OPENING_RECORDED: 'Situation de départ du sous-traitant saisie', SUB_OPENING_CORRECTED: 'Situation de départ du sous-traitant corrigée', SUB_OPENING_REMOVED: 'Situation de départ du sous-traitant retirée',
  SUB_GUARANTEE_SAID: 'Garantie d\'un sous-traitant notée', SUB_WORKERS_PAID_SAID: 'Ouvriers d\'un sous-traitant : réponse notée',
  SUBCONTRACT_SUPPLY_CHANGED: 'Qui apporte quoi : contrat modifié', SUPPLY_RULE_CHANGED: 'Qui apporte quoi : règle modifiée',
  SUBCONTRACT_CREATED: 'Contrat de sous-traitance créé', SUBCONTRACT_CHANGED: 'Contrat de sous-traitance modifié', SUBCONTRACT_AMENDED: 'Avenant ajouté',
  SUBCONTRACT_RETENTION_ASKED: 'Retenue de garantie à rendre : demandé au gérant', SUBCONTRACT_RETENTION_REFUSED: 'Retenue de garantie gardée : demande refusée', SUBCONTRACT_RETENTION_WITHDRAWN: 'Demande de rendre la retenue retirée',
  SUBCONTRACT_RECEIVED: 'Travaux du sous-traitant réceptionnés', SUBCONTRACT_RECEPTION_UNDONE: 'Réception du sous-traitant annulée', SUBCONTRACT_ARCHIVED: 'Contrat de sous-traitance archivé',
  SUB_ATTACHMENT_OPENED: 'Attachement ouvert', SUB_ATTACHMENT_CHANGED: 'Attachement modifié', SUB_ATTACHMENT_VALIDATED: 'Attachement validé', SUB_ATTACHMENT_OVER_ASKED: 'Travail au-dessus du contrat : une deuxième personne demandée', SUB_ATTACHMENT_ABANDONED: 'Attachement abandonné',
  MONTH_COMPARED: 'Mois comparé à l\'Excel',
  SUB_STATEMENT_AGREED: 'Relevé : le sous-traitant est d\'accord', SUB_LINE_CONTESTED: 'Relevé : ligne contestée', SUB_DISPUTE_DECIDED: 'Relevé : ligne contestée décidée',
  SUB_ADVANCE_WAY: 'Reprise de l\'avance changée', SUB_ADVANCE_STEP: 'Avance reprise sur une situation',
  SUB_CHARGE_DECIDED: 'Charge du sous-traitant décidée', SUB_CHARGE_LINKED: 'Charge liée au sous-traitant',
  SUB_CHARGE_UNLINKED: 'Charge retirée du sous-traitant', SUB_INVOICE_ANSWERED: 'Facture du sous-traitant rattachée',
  // contrôles avant une action (docs/modules/platform/controles.md)
  CONTROL_RULE_CHANGED: 'Réglage d\'un contrôle modifié', CONTROL_SET_CHOSEN: 'Réglage prêt des contrôles choisi', FOLDER_DEFAULT_CHANGED: 'Accès aux dossiers de l\'entreprise modifié', REPORT_COLUMNS_CHANGED: 'Colonnes des rapports modifiées', DELIVERY_SETTING: 'Qui répond pour une livraison : réglage modifié', MODULE_OFF: 'Partie de HYDRA mise de côté', MODULE_ON: 'Partie de HYDRA remise', COMPANY_LIST_CHANGED: 'Liste de l\'entreprise modifiée',
  MARKET_ATTACHMENT_SIGNED: 'Attachement signé saisi', MARKET_ATTACHMENT_SIGNATURE_CANCELLED: 'Attachement signé annulé',
  SITE_TEST_NOTED: 'Essai noté sur le chantier', SITE_TEST_CHANGED: 'Essai du chantier modifié', SITE_TEST_RESULT: 'Résultat d\'un essai écrit', SITE_TEST_FILE_ADDED: 'Fichier joint à un essai',
  SITE_TEST_ACCEPTED: 'Essai du chantier devenu PV', SITE_TEST_GIVEN_BACK: 'Essai du chantier à corriger', SITE_TEST_CANCELLED: 'Essai du chantier annulé', SITE_TEST_SETTINGS_CHANGED: 'Règles des essais modifiées', SITE_TEST_KIND_CHANGED: 'Mesures d\'un essai modifiées',
  ARTICLE_TESTS_SAID: 'Essais demandés par article', QUALITY_TEST_RECORDED: 'PV d\'essai ajouté', QUALITY_TEST_CANCELLED: 'PV d\'essai annulé',
  SUBCONTRACT_FACTS_SAVED: 'Réponses du contrat recopiées', SUBCONTRACT_FACTS_READ: 'Réponses du contrat relues', SUBCONTRACT_FACT_CORRECTED: 'Réponse du contrat corrigée d\'après le papier',
  SUBCONTRACT_START_ORDER: 'Ordre de commencer noté', SUBCONTRACT_DAYS_ASKED: 'Jours à ajouter au contrat', SUBCONTRACT_DAYS_DECIDED: 'Jours à ajouter décidés', SUBCONTRACT_WAIT_DECIDED: 'Jours de notre retard décidés',
  CONTRACT_TEXT_MADE: 'Texte du contrat fait', CONTRACT_MODEL_SAVED: 'Modèle de contrat enregistré', CONTRACT_MODEL_STOPPED: 'Modèle de contrat plus proposé', CONTRACT_MODEL_BACK: 'Modèle de contrat proposé de nouveau',
  CONTRACT_MODEL_LAWYER: 'Modèle de contrat lu par l\'avocat', CONTRACT_TEXT_SETTING: 'Langue des contrats changée',
  SUBCONTRACT_LATE_PROPOSED: 'Retard proposé en déduction',
  SUBCONTRACT_PROOFS_CHANGED: 'Papiers du contrat modifiés', SUBCONTRACT_SIGNED: 'Contrat marqué signé', SUBCONTRACT_UNSIGNED: 'Signature du contrat retirée',
  ITEM_NEED_ADDED: 'Besoin du chantier ajouté', ITEM_NEED_REMOVED: 'Besoin du chantier retiré',
  SITE_WEEK_WRITTEN: 'Semaine : travail écrit', SITE_WEEK_ANSWERED: 'Semaine : réponse donnée', SITE_WEEK_REMOVED: 'Semaine : travail retiré', SITE_WEEK_COPIED: 'Semaine : travaux repris',
  SITE_MEETING_WRITTEN: 'Réunion : notes écrites', SITE_MEETING_DECIDED: 'Réunion : décision prise', SITE_MEETING_DECISION_DONE: 'Réunion : décision faite',
  STRETCH_ACCEPTED: 'Morceau de ligne accepté avec ses articles', STRETCH_CANCELLED: 'Morceau de ligne annulé', ROCK_PRICE_SAID: 'Prix du rocher dit pour un contrat', TRENCH_SETTING_CHANGED: 'Dimensions des tranchées modifiées', LINE_PLANNED: 'Ligne de travaux enregistrée', LINE_ARCHIVED: 'Ligne de travaux retirée', LINE_SEEN: 'Avancement dit sur une ligne', LINE_SEEN_CANCELLED: 'Avancement retiré', WORK_KEPT_WITHOUT_PLAN: 'Travail gardé sans plan', ROCK_MARKED: 'Début ou fin d\'un rocher dit sur la ligne', ROCK_MARK_REMOVED: 'Début ou fin d\'un rocher retiré', ROCK_MEASURED: 'Rocher mesuré', ROCK_ANSWERED: 'Réponse du client sur le rocher',
  PIECES_PLANNED: 'Morceaux d\'un ouvrage enregistrés', PIECE_STEP_DONE: 'Étape d\'un morceau terminée', PIECE_STEP_CANCELLED: 'Étape d\'un morceau retirée',
  PROBLEM_SAID: 'Problème signalé à son endroit', PROBLEM_SOLVED: 'Problème réglé', PROBLEM_COUNTED: 'Heures ou coût d\'un problème complétés',
  SPECIAL_PLANNED: 'Endroit difficile ajouté', SPECIAL_REMOVED: 'Endroit difficile retiré', SPECIAL_READY: 'Préparation d\'un endroit difficile cochée',
  PLACE_SETTING_CHANGED: 'Réglage de la carte changé', PROJECT_PLACED: 'Chantier placé sur la carte',
  CREW_WEEK_CHECKED: 'Semaine de pointage vérifiée',
  // contrôle Excel
  CONTROLE_IMPORTED: 'Excel de caisse importé', CONTROLE_JUSTIFIED: 'Ligne justifiée', CONTROLE_VALIDATED: 'Contrôle validé', CONTROLE_ARTICLE_CHANGED: 'Article du contrôle modifié',
};

export const ENTITIES: Record<string, { icon: string; label: string }> = {
  app_user: { icon: 'pi-user', label: 'Utilisateur' }, role: { icon: 'pi-id-card', label: 'Rôle' }, organization: { icon: 'pi-building', label: 'Entreprise' },
  second_step_setting: { icon: 'pi-shield', label: 'Connexion en deux étapes' }, notice_setting: { icon: 'pi-envelope', label: 'E-mail du matin' }, company_profile: { icon: 'pi-building', label: "Fiche de l'entreprise" }, groupement: { icon: 'pi-users', label: 'Groupement' }, period_close: { icon: 'pi-calendar', label: 'Clôture' },
  project: { icon: 'pi-briefcase', label: 'Chantier' }, project_role_assignee: { icon: 'pi-users', label: "Rôle dans l'équipe" }, project_process_template: { icon: 'pi-sitemap', label: 'Circuit du chantier' },
  project_article: { icon: 'pi-list', label: 'Article' }, ouvrage: { icon: 'pi-box', label: 'Ouvrage' }, bordereau_version: { icon: 'pi-list', label: 'Bordereau' }, bordereau_line: { icon: 'pi-list', label: 'Ligne du bordereau' },
  crew_setting: { icon: 'pi-users', label: 'Noms des employés' }, site_worker: { icon: 'pi-user', label: 'Employé' },
  site_entry: { icon: 'pi-camera', label: 'Saisie de terrain' }, site_request: { icon: 'pi-inbox', label: 'Demande du chantier' }, trouble: { icon: 'pi-info-circle', label: 'Souci dans HYDRA' }, data_takeout: { icon: 'pi-file-excel', label: 'Données emportées' }, support_access: { icon: 'pi-lock', label: 'Accès du support' }, site_message: { icon: 'pi-microphone', label: 'Message du chantier' }, voice_setting: { icon: 'pi-microphone', label: 'Qui écoute' }, site_day: { icon: 'pi-calendar', label: 'Fiche du jour' }, site_team: { icon: 'pi-users', label: 'Équipe de chantier' }, machine_breakdown: { icon: 'pi-wrench', label: 'Panne' }, site_resource: { icon: 'pi-truck', label: 'Métier ou engin' }, site_condition: { icon: 'pi-calendar', label: 'Condition de chantier' }, document: { icon: 'pi-file', label: 'Document' }, doc_folder: { icon: 'pi-folder', label: 'Dossier' },
  tag: { icon: 'pi-tag', label: 'Étiquette' }, ticket: { icon: 'pi-megaphone', label: 'Signalement' },
  site_meeting: { icon: 'pi-users', label: 'Réunion de chantier' },
  site_week_task: { icon: 'pi-list-check', label: 'Travail de la semaine' },
  lin_line: { icon: 'pi-arrows-h', label: 'Ligne de travaux' },
  lin_special: { icon: 'pi-flag', label: 'Endroit difficile' },
  lin_special_need: { icon: 'pi-check-square', label: 'À préparer' },
  lin_seen: { icon: 'pi-camera', label: 'Avancement d\'une ligne' },
  lin_rock_mark: { icon: 'pi-map-marker', label: 'Début ou fin d\'un rocher' },
  lin_check: { icon: 'pi-check-square', label: 'Morceau vérifié' }, lin_check_article: { icon: 'pi-check-square', label: "Article d'un morceau vérifié" }, lin_rock_price: { icon: 'pi-money-bill', label: 'Prix du rocher' }, lin_rock_paper: { icon: 'pi-file', label: 'Rocher sur un papier émis' }, lin_trench_setting: { icon: 'pi-cog', label: 'Dimensions des tranchées' }, lin_ground: { icon: 'pi-map-marker', label: 'Rocher mesuré' },
  wrk_step: { icon: 'pi-camera', label: 'Travail dit sans plan' },
  pce_plan: { icon: 'pi-th-large', label: 'Morceaux d\'un ouvrage' },
  pce_step: { icon: 'pi-check', label: 'Étape d\'un morceau' },
  place_setting: { icon: 'pi-map', label: 'Réglage de la carte' },
  crew_week_check: { icon: 'pi-calendar', label: 'Semaine vérifiée' },
  process_template: { icon: 'pi-sitemap', label: 'Modèle de circuit' }, process_template_step: { icon: 'pi-sitemap', label: 'Étape du modèle' },
  process_instance: { icon: 'pi-sitemap', label: 'Circuit' }, process_step_instance: { icon: 'pi-sitemap', label: 'Étape du circuit' },
  cash_pot: { icon: 'pi-wallet', label: 'Caisse ou compte' }, cash_movement: { icon: 'pi-wallet', label: 'Opération' }, cash_count: { icon: 'pi-calculator', label: 'Comptage' },
  money_request: { icon: 'pi-wallet', label: 'Demande d\'argent' },
  cash_gap: { icon: 'pi-calculator', label: 'Écart de caisse' }, cash_batch: { icon: 'pi-receipt', label: 'Relevé de caisse' }, cash_forecast_item: { icon: 'pi-chart-line', label: 'Prévision' },
  bank_statement: { icon: 'pi-credit-card', label: 'Relevé bancaire' }, bank_line: { icon: 'pi-credit-card', label: 'Ligne de banque' },
  party: { icon: 'pi-users', label: 'Tiers' }, party_id: { icon: 'pi-users', label: 'Tiers' },
  purchase_order: { icon: 'pi-shopping-cart', label: 'Commande' }, purchase_order_line: { icon: 'pi-shopping-cart', label: 'Ligne de commande' },
  supplier_quote: { icon: 'pi-file', label: 'Devis fournisseur' }, price_request: { icon: 'pi-shopping-cart', label: 'Besoin à comparer' },
  bon_livraison: { icon: 'pi-truck', label: 'Réception' }, bon_livraison_line: { icon: 'pi-truck', label: 'Ligne de réception' },
  facture: { icon: 'pi-file', label: 'Facture' }, facture_line: { icon: 'pi-file', label: 'Ligne de facture' },
  stock_item: { icon: 'pi-box', label: 'Article' }, item_family: { icon: 'pi-box', label: "Famille d'articles" }, stock_location: { icon: 'pi-map-marker', label: 'Lieu de stock' }, stock_move: { icon: 'pi-box', label: 'Mouvement de stock' }, starting_check: { icon: 'pi-check-circle', label: 'Solde de départ' }, stock_exit: { icon: 'pi-box', label: 'Sortie de matériel' },
  mkt_caution: { icon: 'pi-shield', label: 'Caution' },
  let_letter: { icon: 'pi-envelope', label: 'Courrier' }, let_model: { icon: 'pi-envelope', label: 'Modèle de courrier' }, sub_model: { icon: 'pi-file', label: 'Modèle de contrat' }, sub_text_setting: { icon: 'pi-cog', label: 'Langue des contrats' }, let_setting: { icon: 'pi-cog', label: 'Règles des courriers' },
  cost_key: { icon: 'pi-percentage', label: 'Clé de répartition' }, tax_rate: { icon: 'pi-percentage', label: 'Taux légal' }, purchase_tax: { icon: 'pi-percentage', label: 'Taxe sur les achats' }, withholding_certificate: { icon: 'pi-file', label: 'Attestation de retenue' }, mkt_market: { icon: 'pi-briefcase', label: 'Marché' }, mkt_decompte: { icon: 'pi-file', label: 'Décompte' },
  mkt_signed: { icon: 'pi-file', label: 'Attachement signé' }, quality_test: { icon: 'pi-check-circle', label: 'PV d\'essai' }, dated_paper: { icon: 'pi-file', label: 'Papier à renouveler' }, item_need: { icon: 'pi-list', label: 'Besoin du chantier' }, material_approval: { icon: 'pi-verified', label: 'Agrément de matériel' },
  sub_contract: { icon: 'pi-file', label: 'Contrat de sous-traitance' }, sub_attachment: { icon: 'pi-file', label: 'Attachement' }, sub_charge: { icon: 'pi-file', label: 'Charge du sous-traitant' },
  ctl_import: { icon: 'pi-file-excel', label: 'Contrôle : import' }, ctl_validation: { icon: 'pi-file-excel', label: 'Contrôle : validation' },
  mkt_claim: { icon: 'pi-wallet', label: 'Réclamation' }, mkt_claim_setting: { icon: 'pi-cog', label: 'Règles des réclamations' }, mkt_interest_rate: { icon: 'pi-percentage', label: 'Taux d\'intérêt de retard' },
  final_cost_word: { icon: 'pi-calculator', label: 'Coût à la fin, dit pour un mois' },
  warning_word: { icon: 'pi-bell', label: 'Alerte mise de côté' },
  sub_proposal: { icon: 'pi-send', label: 'Envoi d\'un sous-traitant' },
  sub_person: { icon: 'pi-mobile', label: 'Accès d\'un sous-traitant' },
  phone_code: { icon: 'pi-mobile', label: 'Code de téléphone' },
  mobile_phone: { icon: 'pi-mobile', label: 'Téléphone' }, mobile_phone_state: { icon: 'pi-mobile', label: 'État du téléphone' }, mobile_setting: { icon: 'pi-cog', label: 'Règles des téléphones' },
  site_test: { icon: 'pi-verified', label: 'Essai du chantier' }, site_test_setting: { icon: 'pi-cog', label: 'Règles des essais' },
  extra_work: { icon: 'pi-plus-circle', label: 'Travail en plus' }, extra_work_setting: { icon: 'pi-cog', label: 'Règles des travaux en plus' },
  mkt_stop: { icon: 'pi-pause', label: 'Arrêt de chantier' }, mkt_stop_cause: { icon: 'pi-pause', label: 'Cause d\'arrêt' }, site_report_setting: { icon: 'pi-cog', label: 'Colonnes des rapports' }, delivery_setting: { icon: 'pi-cog', label: 'Règle des livraisons' }, org_module: { icon: 'pi-cog', label: 'Parties de HYDRA utilisées' }, mkt_delay_setting: { icon: 'pi-cog', label: 'Règles des délais' },
  ctl_justification: { icon: 'pi-file-excel', label: 'Contrôle : justification' }, ctl_article_alias: { icon: 'pi-file-excel', label: 'Contrôle : article' },
};

/** The end of a code says what kind of act it is: same colour and same icon for the same act. First match wins. */
const KINDS: [RegExp, Pick<Look, 'icon' | 'color' | 'soft'>][] = [
  [/_(REJECTED|REFUSED|FAILURE|DELETED|REMOVED|CANCELLED|VOIDED|REVERSED|DEACTIVATED|REVOKED|ABANDONED|DROPPED|UNMATCHED|UNLINKED|UNASSIGNED)$/, { icon: 'pi-times-circle', ...tone('bad') }],
  [/^LOG(IN|OUT)/, { icon: 'pi-sign-in', ...tone('info') }],
  [/(APPROVED|VALIDATED|COMPLETED|ACCEPTED|CONFIRMED|POSTED|SIGNED|ISSUED|ACTIVATED|MATCHED|CLOSED|BY_SUBSTITUTE)$/, { icon: 'pi-check-circle', ...tone('ok') }],
  [/(REQUESTED|ASKED|SUBMITTED|PROPOSED|OVERRIDE|OVERRIDDEN|REOPENED|WITHDRAWN|UNDONE)$/, { icon: 'pi-exclamation-triangle', ...tone('wait') }],
  [/(CREATED|ADDED|IMPORTED|OPENED|UPLOADED|STARTED|LINKED|SEEDED|ENSURED|GRANTED|ASSIGNED)$/, { icon: 'pi-plus-circle', ...tone('info') }],
];

/** A code without words (an old line, a new act): « STOCK_NEW_ACT » → « Stock new act ». Never capitals and underscores on the screen. */
export function readable(code: string): string {
  const s = code.replace(/_/g, ' ').trim().toLowerCase();
  return s ? s[0].toUpperCase() + s.slice(1) : '—';
}

export const actionLabel = (code: string): string => ACTIONS[code] ?? readable(code);

export function actionLook(code: string | null | undefined): Look {
  if (!code || code === '—') return { icon: 'pi-info-circle', ...PLAIN, label: '—' };
  const kind = KINDS.find(([r]) => r.test(code))?.[1] ?? { icon: 'pi-pencil', ...PLAIN };
  return { ...kind, label: actionLabel(code) };
}

export function entityLook(type: string | null | undefined): Look {
  if (!type || type === '—') return { icon: 'pi-info-circle', ...PLAIN, label: '—' };
  return { ...(ENTITIES[type] ?? { icon: 'pi-info-circle', label: readable(type) }), ...PLAIN };
}

/** The facts worth reading in a line; a key that is not here (technical ids, flags) is not shown. */
const FACTS: Record<string, string> = {
  number: 'N°', voucherNo: 'N° du bon papier', reference: 'Réf.', name: 'Nom', nom: 'Nom', fullName: 'Nom', title: 'Titre', label: 'Libellé', email: 'E-mail', attemptedEmail: 'E-mail essayé',
  amount: 'Montant', claimedAmount: 'Montant demandé', assessedAmount: 'Montant retenu', received: 'Reçu', counted: 'Compté', expected: 'Attendu', gap: 'Écart', net: 'Net',
  reason: 'Motif', comment: 'Commentaire', note: 'Note', explanation: 'Explication', varianceReason: "Motif de l'écart", bank: 'Banque', month: 'Mois', absentUntil: "Absent jusqu'au",
  lineCount: 'Lignes', lines: 'Lignes', folders: 'Dossiers', grants: 'Accès donnés', matched: 'Lignes rapprochées', new: 'Nouvelles lignes', photos: 'Photos', files: 'Pièces',
  rev: 'Révision', versionNo: 'Version', alias: 'Autre nom', qty: 'Quantité', movements: 'Opérations', merged: 'Fusionnés', selfPostLimit: 'Limite sans visa', partnerTransferLimit: 'Limite vers un associé', approved: 'Déjà approuvé', withoutPrice: 'Sans prix',
};
const MONEY = new Set(['amount', 'claimedAmount', 'assessedAmount', 'received', 'counted', 'expected', 'gap', 'net', 'selfPostLimit', 'partnerTransferLimit', 'approved']);
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-/i;
const ISO = /^(\d{4})-(\d{2})-(\d{2})$/;

function fact(key: string, v: unknown): string | null {
  if ((typeof v !== 'string' && typeof v !== 'number') || v === '') return null;
  const text = String(v);
  if (UUID.test(text)) return null;
  if (MONEY.has(key) && !isNaN(Number(v))) return formatAmount(Number(v));
  if (text === 'process rejected') return 'refusé dans le circuit';
  const d = ISO.exec(text);
  return d ? `${d[3]}/${d[2]}/${d[1]}` : text;
}

/** The JSON of a line → « N° OP-2026-0001 · Montant : 1 200,000 TND ». Empty when nothing in it helps a person. */
export function detailText(raw: unknown): string {
  let v = raw;
  if (typeof raw === 'string') {
    const s = raw.trim();
    if (!s.startsWith('{') && !s.startsWith('[')) return s;
    try { v = JSON.parse(s); } catch { return ''; }
  }
  if (!v || typeof v !== 'object' || Array.isArray(v)) return '';
  const o = v as Record<string, unknown>;
  return Object.keys(FACTS).filter(k => k in o).map(k => {
    const text = fact(k, o[k]);
    return text == null ? null : FACTS[k].endsWith('n°') || FACTS[k] === 'N°' ? `${FACTS[k]} ${text}` : `${FACTS[k]} : ${text}`;
  }).filter(Boolean).join(' · ');
}

export const NOTHING_MORE = "Rien de plus n'est noté";
export const CLOSED = 'Le détail est réservé à qui ouvre la fiche';

/** T345: the facts, then what changed (three at most: the panel shows all). A line that has nothing to show says so. */
export function factsText(e: { details: unknown; changes?: string[]; closed?: boolean }): string {
  const changes = e.changes ?? [], more = changes.length - 3;
  return [detailText(e.details), ...changes.slice(0, 3), more > 0 ? `et ${more} autre${more > 1 ? 's' : ''}` : '', e.closed ? CLOSED : ''].filter(Boolean).join(' · ') || NOTHING_MORE;
}
