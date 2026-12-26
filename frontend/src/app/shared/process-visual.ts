/**
 * ============================================================================
 *  LANGAGE VISUEL PROCESS — source unique de vérité (icônes + couleurs)
 * ============================================================================
 *  Cohérent avec chantier-visual.ts : l'utilisateur COMPREND SANS LIRE.
 *  - Chaque type de processus métier = 1 couleur + 1 icône (paiement, achat,
 *    sous-traitance, réception, HSE, etc.) — déduite de la clé template.
 *  - Chaque rôle métier = 1 couleur + 1 icône (avatar assigné).
 *  - Chaque statut d'étape = 1 feu tricolore.
 *  - Une étape = une carte connectée à la suivante par une flèche.
 * ============================================================================
 */

export interface ProcessTypeVisual {
  icon: string;       // classe PrimeIcons
  color: string;      // couleur principale (bandes, icônes, chips)
  soft: string;       // fond très clair (disques, tags doux)
  gradient: string;   // dégradé pour les en-têtes / héros
  label: string;       // libellé FR court
  description: string; // description FR courte
}

/**
 * Identité visuelle par type de processus métier.
 * La clé est le préfixe du templateKey (avant le _).
 */
export const PROCESS_TYPE_VISUAL: Record<string, ProcessTypeVisual> = {
  PAYMENT: {
    icon: 'pi-wallet',
    color: 'var(--hy-brand)',
    soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Paiement',
    description: 'Approbation et décaissement (sous-traitant, fournisseur, etc.)'
  },
  MATERIAL: {
    icon: 'pi-shopping-cart',
    color: 'var(--hy-wait)',
    soft: 'var(--hy-wait-soft)',
    gradient: 'var(--hy-wait)',
    label: 'Achat matière',
    description: 'Besoin stock → BC → BL → facture'
  },
  SUBCONTRACT: {
    icon: 'pi-users',
    color: 'var(--hy-info)',
    soft: 'var(--hy-info-soft)',
    gradient: 'var(--hy-info)',
    label: 'Sous-traitance',
    description: 'Commande et réception d\'un lot sous-traitant'
  },
  SITE: {
    icon: 'pi-briefcase',
    color: 'var(--hy-brand)',
    soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Réception chantier',
    description: 'Réception d\'ouvrage / PV de réception'
  },
  HSE: {
    icon: 'pi-shield',
    color: 'var(--hy-wait)',
    soft: 'var(--hy-wait-soft)',
    gradient: 'var(--hy-wait)',
    label: 'HSE',
    description: 'Inspection sécurité / environnement'
  },
  DOC: {
    icon: 'pi-file-edit',
    color: 'var(--hy-brand)',
    soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Documentaire',
    description: 'Cycle de vie documentaire (revue / approbation)'
  },
  OTHER: {
    icon: 'pi-sitemap',
    color: 'var(--hy-ink-2)',
    soft: 'var(--hy-ground)',
    gradient: 'var(--hy-ink-2)',
    label: 'Autre',
    description: 'Processus métier personnalisé'
  }
};

/**
 * Déduit la catégorie visuelle à partir d'un templateKey.
 * PAYMENT_APPROVAL → PAYMENT ; MATERIAL_PURCHASE → MATERIAL ; etc.
 */
export function processTypeVisual(templateKey: string | null | undefined): ProcessTypeVisual {
  if (!templateKey) return PROCESS_TYPE_VISUAL['OTHER'];
  const prefix = templateKey.split('_')[0].toUpperCase();
  return PROCESS_TYPE_VISUAL[prefix] || PROCESS_TYPE_VISUAL['OTHER'];
}

export interface RoleVisual {
  icon: string;
  color: string;   // couleur de l'avatar / du chip
  soft: string;    // fond doux
  label: string;   // libellé FR
}

/**
 * Icône + couleur par rôle métier — dérive du système de rôles Hydra.
 * Calé sur l'identité visuelle des chantiers (financier bleu, HSE orange,
 * qualité vert, ingénieur indigo, etc.).
 */
export const ROLE_VISUAL: Record<string, RoleVisual> = {
  OWNER:        { icon: 'pi-crown',      color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'Gérant' },
  DIRECTION:    { icon: 'pi-briefcase',  color: 'var(--hy-info)', soft: 'var(--hy-info-soft)', label: 'Direction' },
  CHEF_PROJET:  { icon: 'pi-briefcase',  color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Chef de projet' },
  CONDUCTEUR:   { icon: 'pi-compass',    color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Conducteur' },
  INGENIEUR:    { icon: 'pi-calculator', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)', label: 'Ingénieur' },
  BUREAU:       { icon: 'pi-pencil',     color: 'var(--hy-info)', soft: 'var(--hy-info-soft)', label: 'Bureau d\'études' },
  QA:           { icon: 'pi-verified',   color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', label: 'Qualité' },
  DOC_CTRL:     { icon: 'pi-file-edit',  color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Contrôle doc.' },
  ACHAT:        { icon: 'pi-shopping-cart', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'Achat' },
  FINANCE:      { icon: 'pi-wallet',     color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Finance' },
  CHEF_CHANTIER:{ icon: 'pi-hammer',     color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Chef de chantier' },
  TEAM_LEAD:    { icon: 'pi-users',      color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Chef d\'équipe' },
  MECHANIC:     { icon: 'pi-wrench',     color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Mécanicien' },
  HSE:          { icon: 'pi-shield',     color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'HSE' },
  SOUS_TRAITANT:{ icon: 'pi-truck',      color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'Sous-traitant' }
};

export function roleVisual(role: string | null | undefined): RoleVisual {
  if (!role) return { icon: 'pi-user', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: role || '—' };
  const v = ROLE_VISUAL[role.toUpperCase()];
  return v || { icon: 'pi-user', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: role };
}

/** Tous les rôles actifs (pour les selects du builder). */
export const ROLE_OPTIONS = Object.keys(ROLE_VISUAL).map(code => ({
  code,
  label: ROLE_VISUAL[code].label,
  icon: ROLE_VISUAL[code].icon,
  color: ROLE_VISUAL[code].color
}));

export interface StepStatusVisual {
  icon: string;
  color: string;
  soft: string;
  label: string;
}

export const STEP_STATUS_VISUAL: Record<string, StepStatusVisual> = {
  PENDING:  { icon: 'pi-clock',         color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'En attente' },
  DONE:     { icon: 'pi-check-circle',  color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', label: 'Terminé' },
  REJECTED: { icon: 'pi-times-circle',  color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Refusé' },
  SKIPPED:  { icon: 'pi-minus-circle',  color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Passé' },
  RUNNING:  { icon: 'pi-play',          color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'En cours' },
  COMPLETED:{ icon: 'pi-check-circle',  color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', label: 'Clôturé' },
  CANCELLED:{ icon: 'pi-ban',           color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Annulé' }
};

export function stepStatusVisual(s: string | null | undefined): StepStatusVisual {
  return (s && STEP_STATUS_VISUAL[s.toUpperCase()]) || STEP_STATUS_VISUAL['PENDING'];
}
