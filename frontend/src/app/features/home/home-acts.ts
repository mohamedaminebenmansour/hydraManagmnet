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

const ACT: Record<'money' | 'order' | 'invoice' | 'receive' | 'move' | 'day' | 'work' | 'problem' | 'photoReceive', Act> = {
  money: { label: 'Nouvelle opération', short: 'Opération', icon: 'money', link: '/tresorerie/operations/new', perm: PERM.CASH_DRAFT },
  order: { label: 'Nouvelle commande', short: 'Commande', icon: 'buy', link: '/stock/commandes/new', perm: PERM.PURCHASE_WRITE },
  invoice: { label: 'Nouvelle facture', short: 'Facture', icon: 'document', link: '/stock/factures/new', perm: PERM.INVOICE_WRITE },
  receive: { label: 'Réceptionner', short: 'Réception', icon: 'delivery', link: '/stock/receptions/new', perm: PERM.STOCK_MOVE },
  /** T117: what leaves the store, for which article. An entry has its own act: « Réceptionner ». */
  move: { label: 'Sortir du matériel', short: 'Sortie', icon: 'stock', link: '/stock/sorties/new', perm: PERM.STOCK_MOVE },
  /** T59: people, machines, quantity and photos of the day in one form; it replaces « Travail réalisé » for who works on site. */
  day: { label: 'Fiche du jour', short: 'Fiche du jour', icon: 'work', link: '/fiches', params: { nouveau: '1' }, perm: PERM.SITE_DAY_READ },
  work: { label: 'Travail réalisé', short: 'Travail', icon: 'work', link: '/terrain', params: { nouveau: 'WORK' }, perm: PERM.FIELD_CREATE },
  problem: { label: 'Signaler un problème', short: 'Problème', icon: 'problem', link: '/tickets/new', params: { type: 'PROBLEME' }, perm: PERM.TICKET_WRITE },
  /** On site: a photo of the delivery note, the office matches it with the order (DESIGN-RULES §2, « Réception »). */
  photoReceive: { label: 'Photo d\'une livraison', short: 'Réception', icon: 'delivery', link: '/terrain', params: { nouveau: 'RECEPTION' }, perm: PERM.FIELD_CREATE },
};

const CASH_TICKET: Act = { label: 'Bon de caisse', short: 'Bon de caisse', icon: 'ticket', link: '/terrain', params: { nouveau: 'CASH' }, perm: PERM.FIELD_CREATE };

const runsMoney = (can: (perm: string) => boolean) => can(PERM.BANK_READ) && can(PERM.CASH_DRAFT);
const isOffice = (can: (perm: string) => boolean) => runsMoney(can) || can(PERM.PURCHASE_WRITE);

/**
 * T67: « Bon de caisse », above the tiles of who works on site: may write a field entry, and runs neither the purchases nor the
 * company money. It opens the form of « Saisies de terrain » on « Bon de caisse »: there is one way to record a ticket.
 */
export function cashTicketFor(can: (perm: string) => boolean): Act | null {
  return can(PERM.FIELD_CREATE) && !isOffice(can) ? CASH_TICKET : null;
}

/**
 * T127: the tiles of who works on site, the most used first and wide. Everything stays one press away, only the order follows the work:
 * the storekeeper receives; who fills the sheet of the day begins with it; for the others « Bon de caisse » stays first (T67).
 */
export function siteTiles(can: (perm: string) => boolean): { first: Act; others: Act[] } | null {
  const ticket = cashTicketFor(can), acts = actsFor(can).all;
  if (!ticket) return null;
  if (can(PERM.STOCK_ADMIN)) {
    const [first, ...others] = acts.filter(a => a !== ACT.work);
    return first ? { first, others: [...others, ticket] } : { first: ticket, others: acts };
  }
  return acts[0] === ACT.day ? { first: ACT.day, others: [ticket, ...acts.slice(1)] } : { first: ticket, others: acts };
}

const LESS_OFTEN: Act[] = [
  { label: 'Arrêt de chantier', short: 'Arrêt', icon: 'waiting', link: '/arrets', params: { nouveau: '1' }, perm: PERM.STOP_DECLARE },
  { label: 'Travail en plus', short: 'Travail en plus', icon: 'add', link: '/travaux-en-plus', params: { nouveau: '1' }, perm: PERM.EXTRA_WRITE },
  { label: 'Essai du chantier', short: 'Essai', icon: 'count', link: '/essais-chantier', params: { nouveau: '1' }, perm: PERM.TEST_NOTE },
];

/** T127: what the site does now and then. Before, only the menu and the sheet of a day led there. Nothing for the office. */
export function rareActs(can: (perm: string) => boolean): Act[] {
  return cashTicketFor(can) ? LESS_OFTEN.filter(a => can(a.perm)) : [];
}

/** `main`: the one button of the page. `all`: up to four acts, the main one included (a tile on a phone, the button elsewhere). */
export function actsFor(can: (perm: string) => boolean): { main: Act | null; all: Act[] } {
  const companyMoney = runsMoney(can);
  const office = isOffice(can);
  // Who sees no order receives with a photo; the office matches it with the order. The storekeeper counts and receives in the stock (T127).
  const receive = !office && !can(PERM.STOCK_ADMIN) && can(PERM.FIELD_CREATE) && !can(PERM.PURCHASE_READ) ? ACT.photoReceive : ACT.receive;
  const order = office
    ? [ACT.money, ACT.order, ACT.invoice, ACT.receive, ACT.problem, ACT.work]
    : can(PERM.STOCK_ADMIN) ? [receive, ACT.move, ACT.problem, ACT.work]     // the storekeeper
    : [can(PERM.FIELD_CREATE) && can(PERM.SITE_DAY_READ) ? ACT.day : ACT.work, ACT.problem, ACT.move, receive, ACT.money];
  const main = companyMoney ? ACT.money : [ACT.order, receive, ACT.problem].find(a => can(a.perm)) ?? null;
  return { main, all: order.filter(a => can(a.perm)).slice(0, 4) };
}
