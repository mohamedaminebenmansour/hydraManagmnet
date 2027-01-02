import { dateText } from '@app/shared/forms/date-text';
import { moneyText } from '@app/shared/ui/money.component';
import { IconName } from '@app/shared/ui/icons';
import { CompanyStartLine, StartLineCode, StartNeed } from './start.api';

export interface NeedView { icon: IconName; title: string; detail: string; link?: string; /** not needed for the first payment */ later?: boolean; params?: Record<string, string> }

export const LINES: Record<StartLineCode, { title: string; why: string; ready: (n: number) => string; none: string }> = {
  COMPANY: { title: 'L\'entreprise et ses taux', why: 'Imprimés sur vos bons, décomptes et factures.', ready: () => 'Fiche complète, taux relus.', none: '' },
  PEOPLE: { title: 'La taille et les personnes', why: 'Qui décide, qui achète, qui paie.', ready: n => `${n} rôles tenus par une personne.`, none: '' },
  MONEY: { title: 'Les comptes et les caisses', why: 'Avec le solde du jour, pour partir d\'un chiffre juste.', ready: n => n > 1 ? `${n} comptes avec leur solde.` : 'Compte avec son solde.', none: 'Rien à reprendre' },
  SITE: { title: 'Le chantier et son bordereau', why: 'Sans prix : ni avancement, ni décompte.', ready: n => n > 1 ? `${n} chantiers avec leur bordereau.` : 'Chantier avec son bordereau.', none: 'Pas de chantier' },
  CONTRACTS: { title: 'Les contrats déjà en cours', why: 'Ce qui est déjà facturé et payé avant HYDRA.', ready: n => n > 1 ? `${n} contrats à jour.` : 'Contrat à jour.', none: 'Rien à reprendre' },
  SUPPLIERS: { title: 'Les fournisseurs', why: 'Votre liste Excel, vue ligne par ligne avant d\'entrer.', ready: n => n > 1 ? `${n} fournisseurs.` : '1 fournisseur.', none: 'Rien à reprendre' },
};

const list = (names: string[]) => names.length > 4 ? `${names.slice(0, 3).join(', ')} et ${names.length - 3} autres` : names.join(', ');

/** What is missing and where to do it. No link: it is done on this page. */
export function needView(n: StartNeed): NeedView { return { ...viewOf(n), later: isLater(n) }; }

/** T454 (ME-14): what the first payment does not need. The raison sociale is the only fact of the card that the size asks for. */
export function isLater(n: StartNeed): boolean {
  return !(['SIZE', 'ROLE', 'BANK_NONE', 'SITE_NONE'].includes(n.code) || n.code === 'PROFILE' && n.names.includes('raison sociale'));
}

function viewOf(n: StartNeed): NeedView {
  switch (n.code) {
    case 'PROFILE': return { icon: 'site', title: 'Compléter la fiche de l\'entreprise', detail: `Manque : ${list(n.names)}.`, link: '/entreprise' };
    case 'RATES': return { icon: 'taxes', title: 'Relire les taux avec votre comptable', detail: 'TVA et retenues : HYDRA propose, votre comptable confirme.', link: '/entreprise', params: { onglet: 'taux' } };
    case 'SIZE': return { icon: 'team', title: 'Choisir la taille de l\'entreprise', detail: '' };
    case 'ROLE': return { icon: 'person', title: `Ajouter une personne : ${n.names[0]}`, detail: 'Personne ne tient ce rôle.', link: '/users', params: { creer: n.names[1] } };
    case 'BANK_NONE': return { icon: 'bank', title: 'Ajouter le compte bancaire', detail: 'Avec son solde d\'aujourd\'hui.', link: '/tresorerie/caisses', params: { ajouter: 'banque' } };
    case 'BANK_BALANCE': return { icon: 'bank', title: 'Importer le premier relevé', detail: `${list(n.names)} : pas encore de solde de la banque.`, link: n.target ? '/tresorerie/caisses/' + n.target : '/tresorerie/caisses' };
    case 'BANK_OPENING': return { icon: 'bank', title: `Reprendre le solde de départ : ${moneyText(Number(n.names[1]))} TND`, detail: `${n.names[0]}, au ${dateText(n.names[2])}, selon le premier relevé. Sans lui, HYDRA part de zéro.` };
    case 'BOX_COUNT': return { icon: 'count', title: 'Compter la caisse', detail: `${list(n.names)} : jamais comptée. Le premier comptage donne le solde de départ.`,
      link: n.target ? '/tresorerie/caisses/' + n.target : '/tresorerie/caisses', params: n.target ? { compter: '1' } : undefined };
    case 'SITE_NONE': return { icon: 'add', title: 'Créer le premier chantier', detail: 'Son nom suffit pour commencer.', link: '/projects', params: { creer: '1' } };
    case 'SITE_BORDEREAU': return { icon: 'document', title: 'Importer le bordereau', detail: `${list(n.names)} : pas encore de prix.`, link: n.target ? '/projects/' + n.target : '/projects', params: n.target ? { onglet: 'bordereau' } : undefined };
    case 'CONTRACT_NONE': return { icon: 'market', title: 'Écrire les contrats en cours', detail: 'Marché du client et sous-traitants, avec ce qui est déjà payé.', link: '/marches' };
    case 'MARKET_OPENING': return { icon: 'history', title: 'Saisir la situation de départ du marché', detail: `${list(n.names)} : commencé avant HYDRA.`, link: n.target ? '/marches/' + n.target : '/marches' };
    case 'SUB_OPENING': return { icon: 'history', title: 'Saisir la situation de départ des sous-traitants', detail: `${list(n.names)} : signé avant HYDRA.`, link: n.target ? '/sous-traitants/' + n.target : '/sous-traitants' };
    case 'SUPPLIER_NONE': return { icon: 'upload', title: 'Importer la liste des fournisseurs', detail: 'Depuis Excel, ou un par un à la première commande.', link: '/tresorerie/parties/importer' };
  }
}

/** The line open when the page opens: the first one with something to do. */
export function firstToDo(lines: CompanyStartLine[]): StartLineCode | null { return (lines.find(l => l.needs.some(n => !isLater(n))) ?? lines.find(l => l.state === 'TODO'))?.code ?? null; }

/** What still stands before the first payment. */
export function beforePaying(lines: CompanyStartLine[]): number { return lines.filter(l => l.needs.some(n => !isLater(n))).length; }
