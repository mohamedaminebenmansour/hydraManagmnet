/**
 * ============================================================================
 *  LANGAGE VISUEL CHANTIER — source unique de vérité (icônes + couleurs)
 * ============================================================================
 *  Principe UX (leçon Odoo) : l'utilisateur doit COMPRENDRE SANS LIRE.
 *  - Chaque type de chantier = 1 couleur + 1 icône, partout (liste, détail, filtres)
 *  - Chaque statut = 1 feu tricolore (point de couleur + icône)
 *  - Chaque type de document = 1 icône métier reconnaissable
 *  - Les mots restent présents (accessibilité) mais ne portent pas seuls le sens.
 * ============================================================================
 */

export interface TypeVisual {
  icon: string;       // classe PrimeIcons
  color: string;      // couleur principale (bandes, icônes, chips)
  soft: string;       // fond très clair (disques, tags doux)
  gradient: string;   // dégradé pour les héros / en-têtes
  label: string;      // libellé FR court
}

/** Identité visuelle par type de chantier. */
export const CHANTIER_TYPE_VISUAL: Record<string, TypeVisual> = {
  RESERVOIR: {
    icon: 'pi-database', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Réservoir'
  },
  RESEAU: {
    icon: 'pi-sitemap', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)',
    gradient: 'var(--hy-info)',
    label: 'Réseau'
  },
  BRANCHEMENTS: {
    icon: 'pi-share-alt', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Branchements'
  },
  MIXTE: {
    icon: 'pi-th-large', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)',
    gradient: 'var(--hy-info)',
    label: 'Mixte'
  },
  AUTRE: {
    icon: 'pi-folder', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)',
    gradient: 'var(--hy-ink-2)',
    label: 'Autre'
  },
  // ── natures métier hydraulique (miroir du backend ProjectType) ─────────
  ADDUCTION: {
    icon: 'pi-compass', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Adduction'
  },
  IRRIGATION: {
    icon: 'pi-sun', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',
    gradient: 'var(--hy-wait)',
    label: 'Irrigation'
  },
  VANNE: {
    icon: 'pi-sliders-h', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Chambre de vanne'
  },
  FORAGE: {
    icon: 'pi-angle-double-down', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',
    gradient: 'var(--hy-wait)',
    label: 'Forage'
  },
  POMPAGE: {
    icon: 'pi-cog', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',
    gradient: 'var(--hy-wait)',
    label: 'Station de pompage'
  },
  ASSAINISSEMENT: {
    icon: 'pi-filter', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)',
    gradient: 'var(--hy-ok)',
    label: 'Assainissement'
  },
  REHABILITATION: {
    icon: 'pi-refresh', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)',
    gradient: 'var(--hy-info)',
    label: 'Réhabilitation'
  },
  BASSIN: {
    icon: 'pi-inbox', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    gradient: 'var(--hy-brand)',
    label: 'Bassin'
  }
};

export function typeVisual(t: string | null | undefined): TypeVisual {
  return (t && CHANTIER_TYPE_VISUAL[t]) || CHANTIER_TYPE_VISUAL['AUTRE'];
}

export interface StatusVisual {
  icon: string;
  color: string;   // couleur du point / icône
  soft: string;    // fond doux du chip
  label: string;
}

/** Feu tricolore du cycle de vie du chantier. */
export const CHANTIER_STATUS_VISUAL: Record<string, StatusVisual> = {
  ACTIF:   { icon: 'pi-play',         color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', label: 'En cours' },
  CLOTURE: { icon: 'pi-lock',         color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Clôturé' }
};

export function statusVisual(s: string | null | undefined): StatusVisual {
  return (s && CHANTIER_STATUS_VISUAL[s]) || CHANTIER_STATUS_VISUAL['ACTIF'];
}

export interface DocTypeVisual {
  icon: string;
  color: string;
  soft: string;
}

/** Icône métier par type de document — reconnaissable au premier regard. */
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

export interface DocStatusVisual {
  icon: string;
  color: string;
  soft: string;
  label: string;
}

/** Cycle de vie documentaire : brouillon → revue → approuvé / rejeté / obsolète. */
export const DOC_STATUS_VISUAL: Record<string, DocStatusVisual> = {
  DRAFT:      { icon: 'pi-pencil',       color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Brouillon' },
  IN_REVIEW:  { icon: 'pi-clock',        color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'En revue' },
  APPROVED:   { icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)', label: 'Approuvé' },
  REJECTED:   { icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Rejeté' },
  SUPERSEDED: { icon: 'pi-history',      color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Obsolète' },
  ARCHIVED:   { icon: 'pi-folder',      color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Archivé' }
};

export function docStatusVisual(s: string | null | undefined): DocStatusVisual {
  return (s && DOC_STATUS_VISUAL[s]) || DOC_STATUS_VISUAL['DRAFT'];
}

/**
 * Icône de dossier déduite du nom (heuristique métier BTP/hydraulique) :
 * "Plans" → carte, "Photos" → appareil, "PV" → vérifié, etc.
 */
export function folderIcon(name: string | null | undefined): string {
  const n = (name ?? '').toLowerCase();
  if (/(plan|dessin|drawing|dwg)/.test(n)) { return 'pi-map'; }
  if (/(photo|image|cran)/.test(n)) { return 'pi-camera'; }
  if (/\bpv\b|réception|reception|épreuve|epreuve|qualité|qualite/.test(n)) { return 'pi-verified'; }
  if (/(facture|situation|paiement|finance|comptabilit)/.test(n)) { return 'pi-euro'; }
  if (/(marché|marche|contract|contrat)/.test(n)) { return 'pi-briefcase'; }
  if (/(hse|sécurité|securite|hygi|environnement)/.test(n)) { return 'pi-shield'; }
  if (/(rapport|compte rendu|cr\b)/.test(n)) { return 'pi-file-edit'; }
  if (/(correspondance|courrier|lettre|mail|administrat)/.test(n)) { return 'pi-envelope'; }
  if (/(étude|etude|note de calcul|synthèse|technique)/.test(n)) { return 'pi-book'; }
  if (/(livraison|approvisionnement|achat)/.test(n)) { return 'pi-truck'; }
  if (/(exécution|execution|travaux|chantier)/.test(n)) { return 'pi-wrench'; }
  return 'pi-folder';
}
