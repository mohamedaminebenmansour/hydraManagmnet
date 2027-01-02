import { PERM } from '@app/core/permissions';
import { IconName } from '@app/shared/ui/icons';
import { PictureName } from '@app/shared/ui/picture.component';

/** T19: what a person can start from the home page. Chosen by rights, never by a role name. */
export interface Act {
  label: string;
  /** Short word for the big tiles of the phone. */
  short: string;
  icon: IconName;
  /** The drawing of the big button, the same as in the phone app: one drawing, one meaning. */
  picture: PictureName;
  link: string;
  params?: Record<string, string>;
  perm: string;
}

const ACT: Record<'money' | 'order' | 'invoice' | 'receive' | 'move' | 'day' | 'work' | 'problem' | 'photoReceive', Act> = {
  money: { label: 'Nouvelle opération', short: 'Opération', icon: 'money', picture: 'transfer', link: '/tresorerie/operations/new', perm: PERM.CASH_DRAFT },
  order: { label: 'Nouvelle commande', short: 'Commande', icon: 'buy', picture: 'order', link: '/stock/commandes/new', perm: PERM.PURCHASE_WRITE },
  invoice: { label: 'Nouvelle facture', short: 'Facture', icon: 'document', picture: 'invoice', link: '/stock/factures/new', perm: PERM.INVOICE_WRITE },
  receive: { label: 'Réceptionner', short: 'Réception', icon: 'delivery', picture: 'delivery', link: '/stock/receptions/new', perm: PERM.STOCK_MOVE },
  /** T117: what leaves the store, for which article. An entry has its own act: « Réceptionner ». */
  move: { label: 'Sortir du matériel', short: 'Sortie', icon: 'stock', picture: 'stockout', link: '/stock/sorties/new', perm: PERM.STOCK_MOVE },
  /** T59: people, machines, quantity and photos of the day in one form; it replaces « Travail réalisé » for who works on site. */
  day: { label: 'Fiche du jour', short: 'Fiche du jour', icon: 'work', picture: 'work', link: '/fiches', params: { nouveau: '1' }, perm: PERM.SITE_DAY_READ },
  work: { label: 'Travail réalisé', short: 'Travail', icon: 'work', picture: 'labour', link: '/terrain', params: { nouveau: 'WORK' }, perm: PERM.FIELD_CREATE },
  problem: { label: 'Signaler un problème', short: 'Problème', icon: 'problem', picture: 'problem', link: '/tickets/new', params: { type: 'PROBLEME' }, perm: PERM.TICKET_WRITE },
  /** On site: a photo of the delivery note, the office matches it with the order (DESIGN-RULES §2, « Réception »). */
  photoReceive: { label: 'Photo d\'une livraison', short: 'Réception', icon: 'delivery', picture: 'bl', link: '/terrain', params: { nouveau: 'RECEPTION' }, perm: PERM.FIELD_CREATE },
};

const CASH_TICKET: Act = { label: 'Bon de caisse', short: 'Bon de caisse', icon: 'ticket', picture: 'receipt', link: '/terrain', params: { nouveau: 'CASH' }, perm: PERM.FIELD_CREATE };

/** T164: one door for everything a chantier asks for. HYDRA finds who decides. */
const NEED: Act = { label: 'J\'ai besoin de…', short: 'J\'ai besoin de…', icon: 'send', picture: 'order', link: '/besoins', params: { nouveau: '1' }, perm: PERM.FIELD_CREATE };
/** T176: speak, send. The person who listens writes the request: for who works on site it comes before the form. */
const SAY: Act = { label: 'Dire', short: 'Dire', icon: 'voice', picture: 'say', link: '/a-ecouter', params: { nouveau: '1' }, perm: PERM.FIELD_CREATE };
const CALL: Act = { label: 'Noter un appel', short: 'Appel', icon: 'person', picture: 'say', link: '/a-ecouter', params: { nouveau: 'appel' }, perm: PERM.VOICE_LISTEN };
const MY_NEEDS: Act = { label: 'Mes demandes', short: 'Mes demandes', icon: 'todo', picture: 'order', link: '/besoins', params: { view: 'mine' }, perm: PERM.FIELD_CREATE };

/** T148: the photo of a paper. Who sends nothing else begins with it, and finds under it what the papers became. */
const PAPER: Act = { label: 'Déposer un papier', short: 'Déposer un papier', icon: 'photo', picture: 'paper', link: '/terrain', params: { nouveau: 'PAPER' }, perm: PERM.PAPER_SEND };
const MY_PAPERS: Act = { label: 'Mes papiers', short: 'Mes papiers', icon: 'document', picture: 'paper', link: '/terrain', params: { source: 'mine' }, perm: PERM.PAPER_SEND };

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
  const ticket = cashTicketFor(can), acts = actsFor(can);
  if (!ticket) return null;
  if (can(PERM.STOCK_ADMIN)) {
    const [first, ...others] = acts.filter(a => a !== ACT.work);
    return first ? { first, others: [...others, ticket] } : { first: ticket, others: acts };
  }
  return acts[0] === ACT.day ? { first: ACT.day, others: [ticket, ...acts.slice(1)] } : { first: ticket, others: acts };
}

/** T171: a machine stops: said from the phone, the mechanic reads it. */
const MACHINE: Act = { label: 'Engin en panne', short: 'Engin en panne', icon: 'problem', picture: 'digger', link: '/engins', params: { panne: '1' }, perm: PERM.MACHINE_READ };
const MACHINES: Act = { label: 'Engins à réparer', short: 'Engins', icon: 'work', picture: 'digger', link: '/engins', perm: PERM.MACHINE_REPAIR };

const LESS_OFTEN: Act[] = [
  /** T437: a subcontractor brings material back. The storekeeper opens his name, not « Stock, Plus, Chez qui ». */
  { label: 'Matériel rendu', short: 'Matériel rendu', icon: 'stock', picture: 'stockout', link: '/stock/chez-qui', perm: PERM.STOCK_ADMIN },
  MACHINE,
  { label: 'Arrêt de chantier', short: 'Arrêt', icon: 'waiting', picture: 'clock', link: '/arrets', params: { nouveau: '1' }, perm: PERM.STOP_DECLARE },
  { label: 'Travail en plus', short: 'Travail en plus', icon: 'add', picture: 'labour', link: '/travaux-en-plus', params: { nouveau: '1' }, perm: PERM.EXTRA_WRITE },
  { label: 'Essai du chantier', short: 'Essai', icon: 'test', picture: 'count', link: '/essais-chantier', params: { nouveau: '1' }, perm: PERM.TEST_NOTE },
];

/** T127: what the site does now and then. Before, only the menu and the sheet of a day led there. Nothing for the office. */
export function rareActs(can: (perm: string) => boolean): Act[] {
  return cashTicketFor(can) ? LESS_OFTEN.filter(a => can(a.perm)) : [];
}

/** Up to four acts this person can start. */
export function actsFor(can: (perm: string) => boolean): Act[] {
  const office = isOffice(can);
  // Who sees no order receives with a photo; the office matches it with the order. The storekeeper counts and receives in the stock (T127).
  const receive = !office && !can(PERM.STOCK_ADMIN) && can(PERM.FIELD_CREATE) && !can(PERM.PURCHASE_READ) ? ACT.photoReceive : ACT.receive;
  const order = office
    ? [ACT.money, ACT.order, ACT.invoice, ACT.receive, ACT.problem, ACT.work]
    : can(PERM.STOCK_ADMIN) ? [receive, ACT.move, ACT.problem, ACT.work]     // the storekeeper
    : [can(PERM.FIELD_CREATE) && can(PERM.SITE_DAY_READ) ? ACT.day : ACT.work, ACT.problem, ACT.move, receive, ACT.money];
  return order.filter(a => can(a.perm)).slice(0, 4);
}

/** Pages the office opens every day. The words say what is done there. */
const GO: Record<'pay' | 'collect' | 'bank' | 'decide' | 'money' | 'sites' | 'stuck' | 'markets' | 'costs' | 'papers', Act> = {
  pay: { label: 'Payer', short: 'Payer', icon: 'pay', picture: 'pay', link: '/tresorerie/operations/new', params: { type: 'OUT' }, perm: PERM.CASH_DRAFT },
  collect: { label: 'Encaisser', short: 'Encaisser', icon: 'receive', picture: 'collect', link: '/tresorerie/operations/new', params: { type: 'IN' }, perm: PERM.CASH_DRAFT },
  bank: { label: 'Banque à expliquer', short: 'Banque', icon: 'bank', picture: 'bank', link: '/tresorerie/a-expliquer', perm: PERM.BANK_RECONCILE },
  decide: { label: 'Décider', short: 'Décider', icon: 'approve', picture: 'approve', link: '/mes-actions', perm: '' },
  money: { label: 'Argent', short: 'Argent', icon: 'money', picture: 'money', link: '/tresorerie/ou-va-argent', perm: PERM.CASH_READ },
  sites: { label: 'Chantiers', short: 'Chantiers', icon: 'site', picture: 'site', link: '/projects', perm: PERM.PROJECT_READ },
  stuck: { label: 'Qui bloque quoi', short: 'Blocages', icon: 'waiting', picture: 'clock', link: '/qui-bloque', perm: '' },
  markets: { label: 'Marchés et décomptes', short: 'Décomptes', icon: 'document', picture: 'bill', link: '/marches', perm: PERM.MARKET_READ },
  costs: { label: 'Coûts des chantiers', short: 'Coûts', icon: 'board', picture: 'count', link: '/couts', perm: PERM.COST_READ },
  papers: { label: 'Bons de paiement', short: 'Papiers', icon: 'document', picture: 'paper', link: '/tresorerie/bons', perm: PERM.CASH_READ },
};

const TILES = 4;

/**
 * T162: who writes the day of a team and nothing of the office, the store or the checks (the ready role « Chef d'équipe »): the day, a paper,
 * a problem, and « Dire » (T176), which took the place of « J'ai besoin de » (T164): the request and the ticket are under them.
 */
/** T171: the ready role « Mécanicien »: repairs, and neither the days, the store nor the office. */
const repairs = (can: (perm: string) => boolean) => can(PERM.MACHINE_REPAIR) && ![PERM.SITE_DAY_READ, PERM.STOCK_MOVE, PERM.PURCHASE_READ, PERM.CASH_READ].some(can);

const leadsTeam = (can: (perm: string) => boolean) => can(PERM.FIELD_CREATE) && can(PERM.SITE_DAY_READ) && can(PERM.PAPER_SEND)
  && ![PERM.STOCK_MOVE, PERM.FIELD_CHECK, PERM.PURCHASE_READ, PERM.CASH_READ].some(can);

/**
 * T138: the four big buttons of the home page, by right (the gérant is the owner of the account, not a role). What does not fit is one
 * press away under them, so nothing that was there is lost. Who works on site keeps the order of T127.
 */
export function homeTiles(can: (perm: string) => boolean, owner = false): { tiles: Act[]; rest: Act[] } {
  if (!owner && repairs(can)) return { tiles: [MACHINES, SAY, PAPER, ACT.problem].filter(a => can(a.perm)), rest: [NEED, CASH_TICKET, MY_NEEDS, MY_PAPERS].filter(a => can(a.perm)) };
  if (!owner && leadsTeam(can)) return { tiles: [{ ...ACT.day, label: 'La journée', short: 'La journée' }, PAPER, ACT.problem, SAY].filter(a => can(a.perm)), rest: [NEED, CASH_TICKET, MY_NEEDS, MY_PAPERS, ...rareActs(can)].filter(a => can(a.perm)) };
  const site = siteTiles(can), acts = actsFor(can);
  const onlyPapers = !owner && can(PERM.PAPER_SEND) && !can(PERM.FIELD_CREATE);
  const usual = onlyPapers ? [PAPER, ...acts]
    : site ? [site.first, ...site.others]
    : owner ? [GO.decide, GO.money, GO.sites, GO.stuck]
    : runsMoney(can) ? [GO.pay, GO.collect, ACT.invoice, GO.bank, GO.papers]
    : can(PERM.PURCHASE_WRITE) && !can(PERM.INVOICE_WRITE) ? [ACT.order, GO.markets, GO.costs, ACT.receive]
    : acts;
  // « Payer » and « Encaisser » are « Nouvelle opération »: not a third way to the same form.
  const all = [...usual, ...acts.filter(a => !(a === ACT.money && usual.includes(GO.pay)))].filter((a, i, l) => (!a.perm || can(a.perm)) && l.indexOf(a) === i);
  if (onlyPapers) return { tiles: all.slice(0, TILES), rest: [...all.slice(TILES), MY_PAPERS] };
  return { tiles: all.slice(0, TILES), rest: [...(site ? [SAY, NEED] : can(CALL.perm) && !owner ? [CALL] : []), ...all.slice(TILES), ...(can(PAPER.perm) ? [PAPER] : []), ...rareActs(can)] };
}
