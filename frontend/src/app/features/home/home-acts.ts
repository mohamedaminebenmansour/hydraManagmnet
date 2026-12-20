import { PERM } from '@app/core/permissions';
import { IconName } from '@app/shared/ui/icons';

/** T19: what a person can start from the home page. Chosen by rights, never by a role name. */
export interface Act {
  label: string;
  /** Short word for the big tiles of the phone. */
  short: string;
  icon: IconName;
  link: string;
  params?: Record<string, string>;
  perm: string;
}

const ACT: Record<'money' | 'order' | 'invoice' | 'receive' | 'move' | 'work' | 'problem', Act> = {
  money: { label: 'Nouvelle opération', short: 'Opération', icon: 'money', link: '/tresorerie/operations/new', perm: PERM.CASH_DRAFT },
  order: { label: 'Nouvelle commande', short: 'Commande', icon: 'buy', link: '/stock/commandes/new', perm: PERM.PURCHASE_WRITE },
  invoice: { label: 'Nouvelle facture', short: 'Facture', icon: 'document', link: '/stock/factures/new', perm: PERM.INVOICE_WRITE },
  receive: { label: 'Réceptionner', short: 'Réception', icon: 'delivery', link: '/stock/receptions/new', perm: PERM.STOCK_MOVE },
  move: { label: 'Mouvement de matériel', short: 'Matériel', icon: 'stock', link: '/stock/mouvements/new', perm: PERM.STOCK_MOVE },
  work: { label: 'Travail réalisé', short: 'Travail', icon: 'work', link: '/terrain', params: { nouveau: 'WORK' }, perm: PERM.FIELD_CREATE },
  problem: { label: 'Signaler un problème', short: 'Problème', icon: 'problem', link: '/tickets/new', perm: PERM.TICKET_READ },
};

/** `main`: the one button of the page. `all`: up to four acts, the main one included (a tile on a phone, the button elsewhere). */
export function actsFor(can: (perm: string) => boolean): { main: Act | null; all: Act[] } {
  const companyMoney = can(PERM.BANK_READ) && can(PERM.CASH_DRAFT);
  const order = companyMoney || can(PERM.PURCHASE_WRITE)
    ? [ACT.money, ACT.order, ACT.invoice, ACT.receive, ACT.problem, ACT.work]
    : [ACT.work, ACT.problem, ACT.move, ACT.receive, ACT.money];
  const main = companyMoney ? ACT.money : [ACT.order, ACT.receive, ACT.problem].find(a => can(a.perm)) ?? null;
  return { main, all: order.filter(a => can(a.perm)).slice(0, 4) };
}
