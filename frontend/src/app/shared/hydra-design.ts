/**
 * ============================================================================
 *  HYDRA DESIGN SYSTEM — source unique de vérité visuelle
 * ============================================================================
 *  Inspiré de la recherche UX :
 *    - Odoo/SAP échouent : trop de champs inutiles, navigation confuse,
 *      pensée "database-centric" (les écrans reflètent les tables SQL,
 *      pas les tâches utilisateur), absence de hiérarchie visuelle.
 *    - Instagram/TikTok/Facebook réussissent : hiérarchie visuelle forte
 *      (le plus important = le plus gros), couleur+icône portent le sens
 *      (pas la déco), feedback micro-interactif, personnalisation
 *      ("montre-moi ce qui est à MOI d'abord"), gestalt (groupes visuels).
 *
 *  Principes appliqués à Hydra (BTP hydraulique Tunisie) :
 *    1. ONE-SCREEN-ONE-PURPOSE — chaque écran dit ce qu'il fait en 1 regard
 *    2. COLOR + ICON = SENS — pas déco. Le rouge = danger/bloqué,
 *       le vert = OK, l'orange = en attente, le gris = inactif
 *    3. PROGRESSIVE DISCLOSURE — montrer ce qui est utile maintenant,
 *       révéler le reste au clic
 *    4. PERSONALISATION — "Mes tâches" avant "Toutes les tâches"
 *    5. VISUAL HIERARCHY — le bouton principal gros + coloré, le
 *       secondaire petit + outline
 *    6. ROLE-BADGE PARTOUT — quand on voit une personne, on voit
 *       IMMÉDIATEMENT son rôle métier (couleur + icône)
 * ============================================================================
 */

// ============================================================================
//  1. RÔLES MÉTIERS — couleur + icône + libellé FR
// ============================================================================

export interface RoleVisual {
  icon: string;
  color: string;
  soft: string;
  label: string;
  description?: string;
}

/**
 * Couleurs dérivées d'une palette BTP cohérente :
 *   - OWNER = or (gérant, autorité)
 *   - DIRECTION/CHEF_PROJET = indigo (stratégie)
 *   - INGENIEUR/BUREAU = bleu (technique)
 *   - QA = vert (qualité)
 *   - ACHAT = ambre (transactions)
 *   - FINANCE = cyan (argent)
 *   - CHEF_CHANTIER = rouge (terrain, urgence)
 *   - HSE = orange (sécurité)
 *   - SOUS_TRAITANT = jaune (externe, accès restreint)
 */
export const ROLE_VISUAL: Record<string, RoleVisual> = {
  OWNER: {
    icon: 'pi-crown', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',
    label: 'Gérant', description: 'Propriétaire de l\'entreprise'
  },
  DIRECTION: {
    icon: 'pi-briefcase', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)',
    label: 'Direction', description: 'DG / Direction générale'
  },
  CHEF_PROJET: {
    icon: 'pi-briefcase', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)',
    label: 'Chef de projet', description: 'Pilote les chantiers'
  },
  CONDUCTEUR: {
    icon: 'pi-compass', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)',
    label: 'Conducteur', description: 'Conducteur de travaux'
  },
  INGENIEUR: {
    icon: 'pi-calculator', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    label: 'Ingénieur', description: 'Bureau d\'études'
  },
  BUREAU: {
    icon: 'pi-pencil', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    label: 'Bureau d\'études', description: 'Études techniques'
  },
  QA: {
    icon: 'pi-verified', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)',
    label: 'Qualité', description: 'Contrôle qualité / réception'
  },
  DOC_CTRL: {
    icon: 'pi-file-edit', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    label: 'Contrôle doc.', description: 'Documentation'
  },
  ACHAT: {
    icon: 'pi-shopping-cart', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',
    label: 'Achat', description: 'Achats / fournisseurs'
  },
  FINANCE: {
    icon: 'pi-wallet', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    label: 'Finance', description: 'Comptabilité / paiements'
  },
  CHEF_CHANTIER: {
    icon: 'pi-hammer', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)',
    label: 'Chef de chantier', description: 'Team leader terrain'
  },
  HSE: {
    icon: 'pi-shield', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',
    label: 'HSE', description: 'Sécurité / environnement'
  },
  SOUS_TRAITANT: {
    icon: 'pi-truck', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',
    label: 'Sous-traitant', description: 'Accès restreint externe'
  },
};

/** Retourne la visualisation d'un rôle métier, ou un fallback neutre. */
export function roleVisual(role: string | null | undefined): RoleVisual {
  if (!role) return { icon: 'pi-user', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: '—' };
  return ROLE_VISUAL[role.toUpperCase()] || {
    icon: 'pi-user', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: role
  };
}

/** Liste ordonnée pour les selects du builder (13 rôles actifs). */
export const ROLE_OPTIONS = Object.keys(ROLE_VISUAL).map(code => ({
  code,
  label: ROLE_VISUAL[code].label,
  icon: ROLE_VISUAL[code].icon,
  color: ROLE_VISUAL[code].color,
  soft: ROLE_VISUAL[code].soft,
  description: ROLE_VISUAL[code].description,
}));

// ============================================================================
//  2. PROJECT ROLES (permission level — pas business role)
//     ADMIN/MANAGER/ENGINEER/VIEWER sur project_member
// ============================================================================

export interface ProjectRoleVisual {
  icon: string;
  color: string;
  soft: string;
  label: string;
}

export const PROJECT_ROLE_VISUAL: Record<string, ProjectRoleVisual> = {
  ADMIN:    { icon: 'pi-shield', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Admin projet' },
  MANAGER:  { icon: 'pi-briefcase', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'Gestionnaire' },
  ENGINEER: { icon: 'pi-cog', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Ingénieur projet' },
  VIEWER:   { icon: 'pi-eye', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Lecture seule' },
};

export function projectRoleVisual(role: string | null | undefined): ProjectRoleVisual {
  if (!role) return { icon: 'pi-eye', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Lecture' };
  return PROJECT_ROLE_VISUAL[role.toUpperCase()] || PROJECT_ROLE_VISUAL['VIEWER'];
}

// ============================================================================
//  3. STATUTS PROCESSUS & ÉTAPES — feu tricolore
// ============================================================================

export interface StatusVisual {
  icon: string;
  color: string;
  soft: string;
  label: string;
}

export const PROCESS_STATUS_VISUAL: Record<string, StatusVisual> = {
  RUNNING:   { icon: 'pi-play',         color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',  label: 'En cours' },
  COMPLETED: { icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', label: 'Terminé' },
  REJECTED:  { icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Refusé' },
  CANCELLED: { icon: 'pi-ban',          color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Annulé' },
};

export function processStatusVisual(s: string | null | undefined): StatusVisual {
  return (s && PROCESS_STATUS_VISUAL[s.toUpperCase()]) || PROCESS_STATUS_VISUAL['RUNNING'];
}

export const STEP_STATUS_VISUAL: Record<string, StatusVisual> = {
  PENDING:  { icon: 'pi-clock',         color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'En attente' },
  DONE:     { icon: 'pi-check-circle',  color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', label: 'Terminé' },
  REJECTED: { icon: 'pi-times-circle',  color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Refusé' },
  SKIPPED:  { icon: 'pi-minus-circle',  color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Passé' },
};

export function stepStatusVisual(s: string | null | undefined): StatusVisual {
  return (s && STEP_STATUS_VISUAL[s.toUpperCase()]) || STEP_STATUS_VISUAL['PENDING'];
}

// ============================================================================
//  4. TYPES DE CHANTIERS — couleur + dégradé + icône
// ============================================================================
// Single source of truth is chantier-visual.ts (extended with the hydraulic
// domain types ADDUCTION/IRRIGATION/VANNE/FORAGE/POMPAGE/ASSAINISSEMENT/
// REHABILITATION/BASSIN). Re-exported here so legacy imports keep working.
export {
  CHANTIER_TYPE_VISUAL, typeVisual,
  CHANTIER_STATUS_VISUAL, statusVisual
} from './chantier-visual';

// ============================================================================
//  5. TYPES DE PROCESSUS — par catégorie métier
// ============================================================================

export interface ProcessTypeVisual {
  icon: string;
  color: string;
  soft: string;
  gradient: string;
  label: string;
  description: string;
}

export const PROCESS_TYPE_VISUAL: Record<string, ProcessTypeVisual> = {
  PAYMENT:    { icon: 'pi-wallet', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', gradient: 'var(--hy-brand)', label: 'Paiement', description: 'Approbation et décaissement' },
  MATERIAL:   { icon: 'pi-shopping-cart', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', gradient: 'var(--hy-wait)', label: 'Achat matière', description: 'Besoin stock → BC → BL → facture' },
  SUBCONTRACT:{ icon: 'pi-users', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)', gradient: 'var(--hy-info)', label: 'Sous-traitance', description: 'Commande et réception sous-traitant' },
  SITE:       { icon: 'pi-briefcase', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', gradient: 'var(--hy-brand)', label: 'Réception chantier', description: 'PV de réception d\'ouvrage' },
  HSE:        { icon: 'pi-shield', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', gradient: 'var(--hy-wait)', label: 'HSE', description: 'Inspection sécurité / environnement' },
  DOC:        { icon: 'pi-file-edit', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', gradient: 'var(--hy-brand)', label: 'Documentaire', description: 'Cycle de vie documentaire' },
  OTHER:      { icon: 'pi-sitemap', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', gradient: 'var(--hy-ink-2)', label: 'Autre', description: 'Processus personnalisé' }
};

export function processTypeVisual(templateKey: string | null | undefined): ProcessTypeVisual {
  if (!templateKey) return PROCESS_TYPE_VISUAL['OTHER'];
  const prefix = templateKey.split('_')[0].toUpperCase();
  return PROCESS_TYPE_VISUAL[prefix] || PROCESS_TYPE_VISUAL['OTHER'];
}

// ============================================================================
//  6. TYPES DE DOCUMENTS — icône métier reconnaissable
// ============================================================================

export interface DocTypeVisual {
  icon: string;
  color: string;
  soft: string;
}

export const DOC_TYPE_VISUAL: Record<string, DocTypeVisual> = {
  APD:           { icon: 'pi-file',        color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  ETUDE:         { icon: 'pi-book',        color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)' },
  PLAN:          { icon: 'pi-map',         color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  PV_RECEPTION:  { icon: 'pi-verified',    color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  MARCHE:        { icon: 'pi-briefcase',   color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  FACTURE:       { icon: 'pi-euro',        color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  SITUATION:     { icon: 'pi-chart-line',  color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)' },
  BON_LIVRAISON: { icon: 'pi-truck',       color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  BON_PAIEMENT:  { icon: 'pi-receipt',     color: 'var(--hy-brand-strong)', soft: 'var(--hy-brand-soft)' },
  RAPPORT:       { icon: 'pi-file-edit',   color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  PHOTO:         { icon: 'pi-camera',      color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  HSE:           { icon: 'pi-shield',      color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  AUTRE:         { icon: 'pi-file',        color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' }
};

export function docTypeVisual(t: string | null | undefined): DocTypeVisual {
  return (t && DOC_TYPE_VISUAL[t]) || DOC_TYPE_VISUAL['AUTRE'];
}

export const DOC_STATUS_VISUAL: Record<string, StatusVisual> = {
  DRAFT:      { icon: 'pi-pencil',       color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)',  label: 'Brouillon' },
  IN_REVIEW:  { icon: 'pi-clock',        color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',  label: 'En revue' },
  APPROVED:   { icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)',  label: 'Approuvé' },
  REJECTED:   { icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)',  label: 'Rejeté' },
  SUPERSEDED: { icon: 'pi-history',      color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)',  label: 'Obsolète' },
  ARCHIVED:   { icon: 'pi-folder',      color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)',  label: 'Archivé' }
};

export function docStatusVisual(s: string | null | undefined): StatusVisual {
  return (s && DOC_STATUS_VISUAL[s]) || DOC_STATUS_VISUAL['DRAFT'];
}

// ============================================================================
//  7. ACTIONS — couleur sémantique pour boutons et CTA
// ============================================================================

export type ActionTone = 'primary' | 'success' | 'warn' | 'danger' | 'info' | 'muted';

export interface ActionToneVisual {
  color: string;
  soft: string;
  icon: string;
  label: string;
}

export const ACTION_TONE_VISUAL: Record<ActionTone, ActionToneVisual> = {
  primary: { color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', icon: 'pi-bolt',       label: 'Principal' },
  success: { color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', icon: 'pi-check',      label: 'Confirmer' },
  warn:    { color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', icon: 'pi-clock',      label: 'En attente' },
  danger:  { color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', icon: 'pi-times',      label: 'Refuser' },
  info:    { color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', icon: 'pi-info-circle', label: 'Info' },
  muted:   { color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', icon: 'pi-minus',      label: 'Neutre' },
};

// ============================================================================
//  8. HEURISTIQUES — déduction d'icône pour dossiers (BTP)
// ============================================================================

/**
 * Heuristique métier BTP/hydraulique :
 *   "Plans" → carte, "Photos" → appareil, "PV" → vérifié, etc.
 */
export function folderIcon(name: string | null | undefined): string {
  const n = (name ?? '').toLowerCase();
  if (/(plan|dessin|drawing|dwg)/.test(n)) return 'pi-map';
  if (/(photo|image|cran)/.test(n)) return 'pi-camera';
  if (/\bpv\b|réception|reception|épreuve|epreuve|qualité|qualite/.test(n)) return 'pi-verified';
  if (/(facture|situation|paiement|finance|comptabilit)/.test(n)) return 'pi-euro';
  if (/(marché|marche|contract|contrat)/.test(n)) return 'pi-briefcase';
  if (/(hse|sécurité|securite|hygi|environnement)/.test(n)) return 'pi-shield';
  if (/(rapport|compte rendu|cr\b)/.test(n)) return 'pi-file-edit';
  if (/(correspondance|courrier|lettre|mail|administrat)/.test(n)) return 'pi-envelope';
  if (/(étude|etude|note de calcul|synthèse|technique)/.test(n)) return 'pi-book';
  if (/(livraison|approvisionnement|achat)/.test(n)) return 'pi-truck';
  if (/(exécution|execution|travaux|chantier)/.test(n)) return 'pi-wrench';
  return 'pi-folder';
}

// ============================================================================
//  9. AVATAR — dégradé déterministe depuis un UUID
// ============================================================================

/** The colour behind the initials of a person: always the same one for the same person, among the calm colours of the tokens. */
export function avatarGradient(seed: string | null | undefined): string {
  if (!seed) return 'var(--hy-ink-2)';
  const colors = ['var(--hy-brand)', 'var(--hy-ok)', 'var(--hy-info)', 'var(--hy-wait)'];
  let hash = 0;
  for (let i = 0; i < seed.length; i++) hash = (hash * 31 + seed.charCodeAt(i)) & 0x7fffffff;
  return colors[hash % colors.length];
}

/** Initiales d'un nom (max 2 lettres). */
export function initials(name: string | null | undefined): string {
  if (!name) return '?';
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return '?';
  if (parts.length === 1) return parts[0].substring(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}
