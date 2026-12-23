import { CtlAccount, CtlLine, CtlRecap } from '@app/core/services/controle.service';
import { slug } from './controle-format';

/**
 * Constants of the « Synthèse » page: groupements, account sources, facture
 * levels, recap rubriques and famille order.
 */

// ── Groupements ──────────────────────────────────────────────────────────────

/** A partner and the projects done with them, or the projects done without a partner. */
export interface Groupement {
  key: string;
  label: string;
  /** null = projects without a partner. */
  partner: string | null;
  /** null = every project that is in no other groupement. */
  projects: string[] | null;
}

/** From the boxes of the partners in the imported file: the partner with the most projects first. */
export function groupementsOf(accounts: CtlAccount[]): Groupement[] {
  const byOwner = new Map<string, string[]>();
  for (const a of accounts) {
    if (a.kind !== 'partenaire' || !a.owner || !a.project) continue;
    const projects = byOwner.get(a.owner) ?? [];
    if (!projects.includes(a.project)) projects.push(a.project);
    byOwner.set(a.owner, projects);
  }
  const partners = [...byOwner.entries()]
    .sort((a, b) => b[1].length - a[1].length || a[0].localeCompare(b[0], 'fr'))
    .map(([partner, projects]) => ({ key: slug(partner), label: 'Avec ' + partner, partner, projects }));
  return [...partners, { key: 'sans-partenaire', label: 'Sans partenaire', partner: null, projects: null }];
}

/** Projects of a groupement, in its own order (without a partner: alphabetical among {@code allProjects}). */
export function projectsOf(g: Groupement, all: Groupement[], allProjects: Iterable<string>): string[] {
  if (g.projects) return [...g.projects];
  const named = new Set(all.flatMap(x => x.projects ?? []));
  return [...new Set(allProjects)].filter(p => p && !named.has(p)).sort((a, b) => a.localeCompare(b, 'fr'));
}

// ── Account sources ──────────────────────────────────────────────────────────

export function sourceOf(a: CtlAccount): string {
  switch (a.kind) {
    case 'banque': return 'Banques (Caisse Central)';
    case 'especes': return 'Caisse du bureau';
    case 'partenaire': return 'Caisses ' + a.owner;
    case 'chantier': return 'Caisses chantier';
    case 'echeance': return 'Paiements à échéance';
    default: return 'Autres comptes';
  }
}

/** Source titles, in display order. */
export function sourcesOf(groupements: Groupement[]): string[] {
  return ['Banques (Caisse Central)', 'Caisse du bureau',
    ...groupements.filter(g => g.partner).map(g => 'Caisses ' + g.partner),
    'Caisses chantier', 'Paiements à échéance', 'Autres comptes'];
}

// ── Facture level ────────────────────────────────────────────────────────────

export const FACTURE_LEVELS = ['Facture', 'Bon', 'Bon signé (S)', 'Non facturée'] as const;
export type FactureLevel = typeof FACTURE_LEVELS[number];

/** Facture if a N° de facture, else Bon signé (S), else Bon, else Non facturée. */
export function factureLevel(l: Pick<CtlLine, 'fct' | 'bon'>): FactureLevel {
  const f = (l.fct ?? '').trim();
  const b = (l.bon ?? '').trim();
  if (f && f !== '-') return 'Facture';
  if (b === 'S' || b === 's') return 'Bon signé (S)';
  if (b && b !== '-') return 'Bon';
  return 'Non facturée';
}

/** Facturée = Facture + Bon + Bon signé (S). */
export function isFacturee(level: FactureLevel): boolean {
  return level !== 'Non facturée';
}

// ── Recap rubriques and familles ─────────────────────────────────────────────

const RECAP_WORKS = [
  'Abri Forage', 'Charge sur marché', 'Conduite en PEHD', 'Conduite en Fonte',
  'Piéces spéciales', 'piéces des niches', 'RSP', 'Clôture', 'BC', 'Local GDA',
  'RSE 500', 'RSE 150 D', 'RSE 100 M', 'Station de Surpresseur', 'Travaux GC', 'Travaux Divers',
];
const RECAP_LABOUR = ['MO RSP', 'MO RSE 500', 'MO RSE 150', 'MO RSE 100'];

/** Headers of the Excel « Récap des dépenses par projet »: works, subcontractors of the file, labour. */
export function recapRubriques(recap: CtlRecap[]): string[] {
  const st = new Set(recap.map(r => r.rubrique).filter(r => r.startsWith('ST ')));
  return [...RECAP_WORKS, ...[...st].sort((a, b) => a.localeCompare(b, 'fr')), ...RECAP_LABOUR];
}

export const MOUVEMENTS_INTERNES = 'Mouvements internes';

/** Famille order in the « Dépenses par famille » table; Mouvements internes last. */
export const FAMILLE_ORDER = [
  'Sous-traitance', "Main-d'œuvre", 'Fournitures et conduites', 'Ouvrages', 'Travaux',
  'Charges', 'Non classé', MOUVEMENTS_INTERNES,
];

/** Familles whose rubriques open one row per project. */
export const FAMILLES_PAR_PROJET = new Set(['Sous-traitance', "Main-d'œuvre"]);
