import { IconName } from '@app/shared/ui/icons';

export type StartCode = 'IDENTITY' | 'TEAM' | 'VISAS' | 'BORDEREAU' | 'MARKET' | 'OPENING_MARKET' | 'OPENING_SUB' | 'CASH';
export interface StartMissing { code: StartCode; names: string[]; target: string | null }
export interface StartSkipped { code: StartCode; reason: string; by: string; on: string }
export interface StartFile { missing: StartMissing[]; skipped: StartSkipped[]; done: StartCode[] }

/** One line to complete. No link: the form of the chantier opens. */
export interface StartLine { code: StartCode; icon: IconName; title: string; detail: string; link?: string; params?: Record<string, string> }

export const START_NAMES: Record<StartCode, string> = {
  IDENTITY: 'Fiche du chantier', TEAM: 'Responsable', VISAS: 'Visas', BORDEREAU: 'Bordereau', MARKET: 'Marché client',
  OPENING_MARKET: 'Départ du marché', OPENING_SUB: 'Départ des sous-traitants', CASH: 'Détenteur de la caisse',
};
const FIELDS: Record<string, string> = { CLIENT: 'client', START: 'date de début', END: 'date de fin prévue', AMOUNT: 'montant du marché' };
const list = (names: string[]) => names.length > 4 ? `${names.slice(0, 3).join(', ')} et ${names.length - 3} autres` : names.join(', ');

/** What is missing, why it matters, and where to do it (docs/modules/project/dossier-de-depart.md DD1). priced: the chantier has an active bordereau. */
export function startLine(m: StartMissing, siteId: string, siteName: string, priced = true): StartLine {
  const page = '/projects/' + siteId;
  switch (m.code) {
    case 'IDENTITY': return { code: m.code, icon: 'site', title: 'Compléter la fiche du chantier', detail: `Manque : ${list(m.names.map(n => FIELDS[n]))}.` };
    case 'TEAM': return { code: m.code, icon: 'person', title: 'Choisir le responsable du chantier', detail: 'Aucun chef de projet ni conducteur dans l\'équipe.', link: page, params: { onglet: 'equipe' } };
    case 'VISAS': return { code: m.code, icon: 'sign', title: 'Choisir qui donne les visas', detail: `Personne n'a ici le rôle : ${list(m.names)}. Seul le gérant pourrait débloquer ces demandes.`, link: page, params: { onglet: 'equipe' } };
    case 'BORDEREAU': return { code: m.code, icon: 'document', title: m.target ? 'Activer le bordereau' : 'Importer le bordereau',
      detail: m.target ? `« ${m.names[0]} » est encore un brouillon.` : 'Sans prix, ni avancement ni décompte.', link: page, params: { onglet: 'bordereau' } };
    case 'MARKET': return { code: m.code, icon: 'work', title: 'Créer le marché client', detail: priced ? 'Sans marché : pas de décompte, pas de marge.' : 'Après le bordereau : le marché prend ses prix.', link: '/marches' };
    case 'OPENING_MARKET': return { code: m.code, icon: 'history', title: 'Saisir la situation de départ du marché',
      detail: `${list(m.names)} : le chantier a commencé avant HYDRA, le cumul partirait de zéro.`, ...opening('/marches', m, siteName) };
    case 'OPENING_SUB': return { code: m.code, icon: 'history', title: 'Saisir la situation de départ des sous-traitants',
      detail: `${list(m.names)} : signé avant HYDRA, ce qui est déjà payé n'est pas compté.`, ...opening('/sous-traitants', m, siteName) };
    case 'CASH': return { code: m.code, icon: 'money', title: 'Dire qui tient la caisse', detail: 'La caisse du chantier n\'a pas de détenteur.',
      link: m.target ? '/tresorerie/caisses/' + m.target : '/tresorerie/caisses' };
  }
}

/** One record: its page. Several: the list, on this chantier. */
function opening(base: string, m: StartMissing, siteName: string): Pick<StartLine, 'link' | 'params'> {
  return m.target ? { link: `${base}/${m.target}` } : { link: base, params: { project: siteName } };
}
