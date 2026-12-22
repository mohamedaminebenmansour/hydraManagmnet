import { Route } from '@angular/router';
import { ChainEffect, ChainStep } from '@app/core/services/chain.service';
import { routes } from '../../app.routes';
import { stepLink, wentText } from './chain-words';

const step = (x: Partial<ChainStep>): ChainStep => ({ code: 'ORDER', state: 'DONE', count: 1, ref: null, date: null, person: null, role: null, amount: null, id: null, ...x });
const effect = (x: Partial<ChainEffect>): ChainEffect => ({ code: 'FROM', name: 'BQ-1', nature: null, amount: -85, waiting: false, id: null, ...x });

describe('Words of the chain (T71)', () => {
  it('a done step is a link with its number; the record on the screen is not; several have no link', () => {
    expect(stepLink(step({ ref: 'BC-14', date: '2026-12-08', id: 'o1' }))).toEqual({ title: 'Commande BC-14', detail: '08/12/2026', tone: 'ok', link: '/stock/commandes/o1' });
    expect(stepLink(step({ id: 'o1' }), 'o1').link).toBeUndefined();
    const many = stepLink(step({ code: 'DELIVERY', count: 3, id: 'd3' }));
    expect([many.title, many.link]).toEqual(['3 livraisons', undefined]);
  });

  it('a missing step says so, the one that waits names who must act', () => {
    expect(stepLink(step({ code: 'DELIVERY', state: 'NONE' }))).toEqual({ title: 'Pas de livraison', detail: '', tone: 'none' });
    expect(stepLink(step({ code: 'VISA', state: 'WAIT', person: 'MO-A' })).detail).toBe('Attend MO-A');
    expect(stepLink(step({ code: 'VISA', state: 'WAIT', role: 'OWNER' }))).toEqual(jasmine.objectContaining({ detail: 'Attend Gérant', tone: 'wait' }));
    expect(stepLink(step({ code: 'BANK', state: 'WAIT' })).detail).toBe('Pas encore vue à la banque');
  });

  it('every link opens a page that exists', () => {
    const pages: Route[] = routes.find(r => r.path === '' && r.children)?.children ?? [];
    for (const code of ['ORDER', 'DELIVERY', 'INVOICE', 'VISA', 'PAYMENT'] as const) {
      const link = stepLink(step({ code, id: 'x' })).link!;
      expect(pages.some(r => new RegExp('^/' + (r.path ?? '').replace(/:\w+/g, '[^/]+') + '$').test(link))).withContext(link).toBeTrue();
    }
  });

  it('says where the money went, in the future while it waits', () => {
    expect(wentText(effect({}))).toBe('Sorti de « BQ-1 » : −85,000\u00a0TND');
    expect(wentText(effect({ waiting: true }))).toContain('Sortira de');
    expect(wentText(effect({ code: 'COST', name: 'PRJ-B', nature: 'CARBURANT', amount: 85 }))).toBe('Compté dans les coûts de PRJ-B, carburant : +85,000\u00a0TND');
    expect(wentText(effect({ code: 'INVOICE_LEFT', name: 'F-112', amount: 0 }))).toBe('Facture F-112 : plus rien à payer après ce paiement');
  });
});
