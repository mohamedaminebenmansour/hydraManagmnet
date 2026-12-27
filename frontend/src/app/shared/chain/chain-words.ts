import { NATURE_LABEL } from '@app/core/models/cash.model';
import { roleLabel } from '@app/core/models/process.model';
import type { ChainEffect, ChainStep } from '@app/core/services/chain.service';
import type { ChainLink } from '@app/shared/ui/chain.component';
import { moneyText } from '@app/shared/ui/money.component';

/** T71: the words and the page of each step and of each place where the money went. Tested in chain.spec.ts. */
const WORDS: Record<ChainStep['code'], { one: string; many: string; none: string; page?: string }> = {
  ORDER: { one: 'Commande', many: 'commandes', none: 'Pas de commande', page: '/stock/commandes/' },
  DELIVERY: { one: 'Livraison', many: 'livraisons', none: 'Pas de livraison', page: '/stock/receptions/' },
  INVOICE: { one: 'Facture', many: 'factures', none: 'Pas de facture', page: '/stock/factures/' },
  TICKET: { one: 'Ticket du chantier', many: 'tickets', none: '' },
  VISA: { one: 'Validation', many: 'validations', none: '' },
  PAYMENT: { one: 'Paiement', many: 'paiements', none: 'Pas encore payé', page: '/tresorerie/operations/' },
  RECEIVED: { one: 'Réception de l\'argent', many: '', none: '' },
  BANK: { one: 'Banque', many: '', none: '' },
};

const day = (iso: string | null) => (iso ? iso.split('-').reverse().join('/') : '');

/** `may`: which pages this person may open (the server already left out what they may not see). `self`: the record on the screen, not a link. */
export function stepLink(s: ChainStep, self = ''): ChainLink {
  const w = WORDS[s.code];
  if (s.state === 'NONE') return { title: w.none, detail: '', tone: 'none' };
  const who = s.person ?? roleLabel(s.role);
  const detail = s.code === 'VISA' ? (s.state === 'WAIT' ? `Attend ${who || 'un valideur'}` : [who, day(s.date)].filter(Boolean).join(', '))
    : s.code === 'RECEIVED' ? (s.state === 'WAIT' ? `Attend ${who}` : who)
    : s.code === 'BANK' ? (s.state === 'WAIT' ? 'Pas encore vue à la banque' : `Vue le ${day(s.date)}`)
    : s.code === 'PAYMENT' ? [s.state === 'WAIT' ? 'Pas encore parti' : day(s.date), s.amount == null ? '' : `${moneyText(s.amount)} TND`].filter(Boolean).join(' · ')
    : [day(s.date), s.state === 'WAIT' ? 'à valider' : ''].filter(Boolean).join(' · ');
  const title = s.count > 1 ? `${s.count} ${w.many}` : s.ref ? `${w.one} ${s.ref}` : w.one;
  const open = s.count <= 1 && s.id && s.id !== self;
  return {
    title, detail, tone: s.state === 'DONE' ? 'ok' : s.state === 'REFUSED' ? 'bad' : 'wait',
    link: !open ? undefined : s.code === 'VISA' ? `/processus/etapes/${s.id}/validation` : w.page ? w.page + s.id : undefined,
  };
}

/** What never makes a cost by itself (R7 and R11 of docs/modules/couts.md): the work of a subcontractor is counted when it is accepted, and a box is only filled. */
const NOT_A_COST = new Set(['SOUS_TRAITANCE', 'ALIM_CAISSE', 'ECART_CAISSE']);

/**
 * One sentence per place, in the order of the server. `all`: every place of the same payment. With an invoice, the invoice is the cost, not its payment (R3 and R4 of
 * docs/modules/couts.md): saying « comptera dans les coûts » made people add the two.
 */
export function wentText(e: ChainEffect, all: ChainEffect[] = [e]): string {
  const sum = `${moneyText(Math.abs(e.amount ?? 0))}\u00a0TND`;
  switch (e.code) {
    case 'FROM': return `${e.waiting ? 'Sortira de' : 'Sorti de'} « ${e.name} » : −${sum}`;
    case 'TO': return `${e.waiting ? 'Arrivera dans' : 'Arrivé dans'} « ${e.name} » : +${sum}`;
    case 'COST': {
      const site = `${e.name}${e.nature ? ', ' + (NATURE_LABEL[e.nature as keyof typeof NATURE_LABEL] ?? e.nature).toLowerCase() : ''}`;
      if (all.some(x => x.code === 'INVOICE_LEFT')) return `Paiement pour ${site} : ${sum}. Le coût du chantier est la facture, pas ce paiement`;
      if (NOT_A_COST.has(e.nature ?? '')) return `Paiement pour ${site} : ${sum}`;
      return `${e.waiting ? 'Comptera, une fois validé,' : 'Compté'} dans les coûts de ${site} : +${sum}`;
    }
    case 'ADVANCE': return `Avance à justifier par ${e.name ?? 'la personne'} : ${sum}`;
    case 'TAX': return `Retenue à la source${e.name ? ' de ' + e.name : ''} : ${sum} ${e.waiting ? 'seront dus' : 'dus'} à l'État`;
    case 'INVOICE_LEFT': return (e.amount ?? 0) > 0 ? `Facture ${e.name ?? ''} : reste ${sum} après ce paiement` : `Facture ${e.name ?? ''} : plus rien à payer après ce paiement`;
    case 'NO_SOURCE': return 'Aucun document lié : HYDRA vous le demandera';
  }
}
