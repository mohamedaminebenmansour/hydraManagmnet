export const PERM = {
  TICKET_READ: 'TICKET_READ',
  TICKET_WRITE: 'TICKET_WRITE',
  TICKET_ASSIGN: 'TICKET_ASSIGN',
  USER_CREATE: 'USER_CREATE',
  USER_UPDATE: 'USER_UPDATE',
  USER_DEACTIVATE: 'USER_DEACTIVATE',
  ROLE_ASSIGN: 'ROLE_ASSIGN',
  ROLE_MANAGE: 'ROLE_MANAGE',
  PROJECT_READ: 'PROJECT_READ',
  PROJECT_WRITE: 'PROJECT_WRITE',
  PROJECT_ASSIGN: 'PROJECT_ASSIGN',
  PROJECT_MANAGE: 'PROJECT_MANAGE',
  PROJECT_ADMIN: 'PROJECT_ADMIN',
  DOCUMENT_READ: 'DOCUMENT_READ',
  DOCUMENT_UPLOAD: 'DOCUMENT_UPLOAD',
  DOCUMENT_DOWNLOAD: 'DOCUMENT_DOWNLOAD',
  DOCUMENT_DELETE: 'DOCUMENT_DELETE',
  DOCUMENT_APPROVE: 'DOCUMENT_APPROVE',
  AUDIT_VIEW: 'AUDIT_VIEW',
  FOLDER_MANAGE: 'FOLDER_MANAGE',
  FOLDER_GRANT: 'FOLDER_GRANT',
  // Trésorerie (backend: V22__cash_permissions.sql)
  CASH_READ: 'CASH_READ',
  CASH_DRAFT: 'CASH_DRAFT',
  CASH_SUBMIT: 'CASH_SUBMIT',
  CASH_POST: 'CASH_POST',
  CASH_VOID: 'CASH_VOID',
  PARTY_MANAGE: 'PARTY_MANAGE',
  // Contrôle de trésorerie — archive of the company's cash Excel (backend: V55__controle_tresorerie.sql)
  CTL_READ: 'CTL_READ',
  CTL_JUSTIFY: 'CTL_JUSTIFY',
  CTL_IMPORT: 'CTL_IMPORT',
  // Stock & matériel (backend: V30__stock_virtual_v1.sql)
  STOCK_VIEW: 'STOCK_VIEW',
  STOCK_MOVE: 'STOCK_MOVE',
  STOCK_ADMIN: 'STOCK_ADMIN',
  // T16 (V78): one right per job
  PURCHASE_READ: 'PURCHASE_READ',
  PURCHASE_WRITE: 'PURCHASE_WRITE',
  INVOICE_READ: 'INVOICE_READ',
  INVOICE_WRITE: 'INVOICE_WRITE',
  BANK_READ: 'BANK_READ',
  ORG_SETTINGS: 'ORG_SETTINGS',
  // F5 (V63): replace the checks by role name
  PROCESS_ADMIN: 'PROCESS_ADMIN',
  PARTY_ADMIN: 'PARTY_ADMIN',
  // F8 (V65): month closing
  PERIOD_CLOSE: 'PERIOD_CLOSE',
  PERIOD_REOPEN: 'PERIOD_REOPEN',
  // V1.1 (V66): bank accounts, full RIB, holder of a cash box
  CASH_POT_MANAGE: 'CASH_POT_MANAGE',
  CASH_GAP_DECIDE: 'CASH_GAP_DECIDE',
  RIB_APPROVE: 'RIB_APPROVE',
  // V1.2 (V67): bank statements and « à expliquer »
  BANK_RECONCILE: 'BANK_RECONCILE',
  // V1.7 (V75): costs by lot
  COST_READ: 'COST_READ',
  COST_ASSIGN: 'COST_ASSIGN',
  // V1.8 (V76): field entries
  FIELD_CREATE: 'FIELD_CREATE',
  FIELD_CHECK: 'FIELD_CHECK'
} as const;

export const PERM_LABELS: Record<string, string> = {
  USER_CREATE: 'Ajouter des utilisateurs',
  PROCESS_ADMIN: "Configurer les circuits d'approbation",
  PARTY_ADMIN: 'Voir les doublons de tiers et les fusionner',
  PERIOD_CLOSE: 'Clôturer un mois',
  PERIOD_REOPEN: 'Rouvrir un mois clôturé',
  CASH_POT_MANAGE: 'Gérer les comptes bancaires et les détenteurs de caisse',
  CASH_GAP_DECIDE: 'Décider des écarts de caisse',
  COST_READ: 'Voir les coûts par lot',
  COST_ASSIGN: 'Imputer les dépenses à un lot',
  FIELD_CREATE: 'Enregistrer une saisie de terrain',
  FIELD_CHECK: 'Vérifier les saisies de terrain',
  RIB_APPROVE: 'Valider le RIB d\'un fournisseur ou sous-traitant',
  BANK_RECONCILE: 'Importer les relevés bancaires et rapprocher les lignes',
  USER_UPDATE: 'Modifier des utilisateurs',
  USER_DEACTIVATE: 'Désactiver des utilisateurs',
  ROLE_ASSIGN: 'Attribuer les rôles',
  ROLE_MANAGE: 'Créer des rôles',
  PROJECT_READ: 'Voir les projets',
  PROJECT_WRITE: 'Créer et modifier les projets',
  PROJECT_ASSIGN: 'Affecter des utilisateurs aux projets',
  PROJECT_MANAGE: 'Gérer les projets',
  PROJECT_ADMIN: 'Administrer les projets (membres + ACL)',
  DOCUMENT_READ: 'Voir les documents',
  DOCUMENT_UPLOAD: 'Ajouter des documents',
  DOCUMENT_DOWNLOAD: 'Télécharger les documents',
  DOCUMENT_DELETE: 'Supprimer les documents',
  DOCUMENT_APPROVE: 'Approuver les documents',
  AUDIT_VIEW: "Voir le rapport d'activité",
  TICKET_READ: 'Voir les tickets',
  TICKET_WRITE: 'Créer et fermer les tickets',
  TICKET_ASSIGN: 'Assigner les tickets',
  FOLDER_MANAGE: 'Configurer les accès aux dossiers',
  FOLDER_GRANT: "Attribuer/retirer l'accès à un dossier",
  CASH_READ: 'Voir les caisses et les opérations de ses chantiers',
  BANK_READ: 'Voir les comptes bancaires et la caisse centrale',
  CASH_DRAFT: 'Créer et modifier les brouillons',
  CASH_SUBMIT: 'Soumettre pour approbation',
  CASH_POST: 'Comptabiliser les opérations',
  CASH_VOID: 'Annuler les opérations',
  PARTY_MANAGE: 'Gérer les sous-traitants',
  CTL_READ: 'Consulter le contrôle de trésorerie',
  CTL_JUSTIFY: 'Saisir justificatifs et validations',
  CTL_IMPORT: 'Importer le fichier de caisse',
  PURCHASE_READ: 'Voir les bons de commande et leurs prix',
  PURCHASE_WRITE: 'Créer et valider les bons de commande',
  INVOICE_READ: 'Voir les factures fournisseurs',
  INVOICE_WRITE: 'Saisir et valider les factures fournisseurs',
  STOCK_VIEW: 'Voir le stock',
  STOCK_MOVE: 'Saisir les mouvements de stock',
  STOCK_ADMIN: 'Administrer les articles et emplacements',
  ORG_SETTINGS: 'Profil de l\'entreprise',
};

/**
 * U5 — one French sentence per permission (full sentence, not just a label).
 * Used in the role detail page's permission cards.
 */
export const PERM_SENTENCES: Record<string, string> = {
  TICKET_READ: 'Peut voir les signalements',
  TICKET_WRITE: 'Peut créer et fermer les signalements',
  TICKET_ASSIGN: 'Peut assigner les signalements',
  USER_CREATE: 'Peut ajouter des utilisateurs',
  USER_UPDATE: 'Peut modifier les utilisateurs',
  USER_DEACTIVATE: 'Peut désactiver des utilisateurs',
  ROLE_ASSIGN: 'Peut attribuer les rôles',
  ROLE_MANAGE: 'Peut créer et gérer les rôles',
  PROJECT_READ: 'Peut voir les chantiers',
  PROJECT_WRITE: 'Peut créer et modifier les chantiers',
  PROJECT_ASSIGN: 'Peut affecter des utilisateurs aux chantiers',
  PROJECT_MANAGE: 'Peut gérer les chantiers',
  PROJECT_ADMIN: 'Peut administrer les chantiers (membres + dossiers)',
  DOCUMENT_READ: 'Peut voir les documents',
  DOCUMENT_UPLOAD: 'Peut ajouter des documents',
  DOCUMENT_DOWNLOAD: 'Peut télécharger les documents',
  DOCUMENT_DELETE: 'Peut supprimer les documents',
  DOCUMENT_APPROVE: 'Peut approuver les documents',
  AUDIT_VIEW: "Peut voir le rapport d'activité",
  FOLDER_MANAGE: 'Peut configurer les accès aux dossiers',
  FOLDER_GRANT: "Peut attribuer ou retirer l'accès à un dossier",
  CASH_READ: 'Peut voir les caisses et les opérations de ses chantiers',
  BANK_READ: 'Peut voir les comptes bancaires, leur solde et la caisse centrale',
  CASH_DRAFT: 'Peut créer et modifier les brouillons',
  CASH_SUBMIT: 'Peut soumettre pour approbation',
  CASH_POST: 'Peut comptabiliser les opérations',
  CASH_VOID: 'Peut annuler les opérations',
  PARTY_MANAGE: 'Peut gérer les sous-traitants',
  CTL_READ: 'Peut consulter le contrôle de trésorerie',
  CTL_JUSTIFY: 'Peut saisir les justificatifs et les validations du contrôle',
  CTL_IMPORT: 'Peut importer le fichier de caisse dans le contrôle',
  COST_READ: 'Peut voir les coûts par lot des chantiers',
  COST_ASSIGN: 'Peut imputer les dépenses (lot, article, nature)',
  FIELD_CREATE: 'Peut enregistrer une saisie de terrain (livraison, travaux, bon de caisse)',
  FIELD_CHECK: 'Peut accepter ou refuser les saisies de terrain de ses chantiers',
  PURCHASE_READ: 'Peut voir les bons de commande et leurs prix',
  PURCHASE_WRITE: 'Peut créer, valider et clôturer les bons de commande',
  INVOICE_READ: 'Peut voir les factures fournisseurs',
  INVOICE_WRITE: 'Peut saisir et valider les factures fournisseurs',
  STOCK_VIEW: 'Peut voir le stock',
  STOCK_MOVE: 'Peut saisir les mouvements de stock',
  STOCK_ADMIN: 'Peut administrer les articles et emplacements',
  ORG_SETTINGS: 'Peut modifier le profil de l\'entreprise et les groupements',
};

export const PERM_GROUPS: { key: string; icon: string; title: string; ids: string[] }[] = [
  { key: 'tickets',    icon: 'pi pi-exclamation-triangle', title: 'Signalements',
    ids: ['TICKET_READ','TICKET_WRITE','TICKET_ASSIGN'] },
  { key: 'projects',   icon: 'pi pi-briefcase', title: 'Chantiers',
    ids: ['PROJECT_READ','PROJECT_WRITE','PROJECT_ASSIGN','PROJECT_MANAGE','PROJECT_ADMIN'] },
  { key: 'documents',  icon: 'pi pi-file', title: 'Documents',
    ids: ['DOCUMENT_READ','DOCUMENT_UPLOAD','DOCUMENT_DOWNLOAD','DOCUMENT_DELETE','DOCUMENT_APPROVE','FOLDER_MANAGE','FOLDER_GRANT'] },
  { key: 'cash',       icon: 'pi pi-wallet', title: 'Trésorerie',
    ids: ['CASH_READ','BANK_READ','CASH_DRAFT','CASH_SUBMIT','CASH_POST','CASH_VOID','CASH_POT_MANAGE','CASH_GAP_DECIDE','RIB_APPROVE','BANK_RECONCILE','COST_READ','COST_ASSIGN','FIELD_CREATE','FIELD_CHECK','PARTY_MANAGE',
           'CTL_READ','CTL_JUSTIFY','CTL_IMPORT'] },
  { key: 'stock',      icon: 'pi pi-box', title: 'Stock et achats',
    ids: ['PURCHASE_READ','PURCHASE_WRITE','INVOICE_READ','INVOICE_WRITE','STOCK_VIEW','STOCK_MOVE','STOCK_ADMIN'] },
  { key: 'admin',      icon: 'pi pi-shield', title: 'Administration',
    ids: ['USER_CREATE','USER_UPDATE','USER_DEACTIVATE','ROLE_ASSIGN','ROLE_MANAGE','AUDIT_VIEW','ORG_SETTINGS',
          'PERIOD_CLOSE','PERIOD_REOPEN'] },
];

/**
 * Orphan codes reported: none after the fix. Every permission code in the DB
 * (30 codes) now belongs to exactly one PERM_GROUPS group.
 *
 * Codes that were missing from the PERM constant (now added):
 *   - PROJECT_ADMIN (V14)
 *   - FOLDER_GRANT (V14)
 *   - DOCUMENT_APPROVE (V11)
 *
 * Code that was in PERM but not in any group (now in 'documents'):
 *   - FOLDER_MANAGE
 */
