import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Route, provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AuthService } from '@app/core/auth.service';
import { buildPlaces, searchPages } from '@app/core/modules/places';
import { PermGuard } from '@app/core/perm.guard';
import { ACTION_TYPE_LABELS } from '@app/core/services/my-actions.service';
import { MODULES } from '../../app.modules';
import { PAGES } from '../../app.pages';
import { actsFor, homeTiles, cashTicketFor } from './home-acts';
import { KINDS, lineView, waitText } from './home-lines';
import { Home, HomeLine } from './home.api';
import { HomeComponent } from './home.component';

const pages: Route[] = PAGES;
const pageOf = (link: string) => pages.find(r => new RegExp('^/' + (r.path ?? '').replace(/:\w+/g, '[^/]+') + '$').test(link));
const rights = (r: Route | undefined) => (r?.canActivate ?? []).flatMap(g => [(g as PermGuard).perm, ...(g as PermGuard).or ?? []]).filter(Boolean);
const has = (perms: string) => (p: string) => perms.split(' ').includes(p);
const line = (code: string, over: Partial<HomeLine> = {}): HomeLine =>
  ({ code, count: 1, late: 0, oldest: null, target: null, stepInstanceId: null, instanceId: null, ...over });

describe('Home page: lines (T19)', () => {
  const all = () => true;
  const today = new Date(2026, 11, 20, 9);

  it('every kind of « Mes actions » has its words, so no new kind is forgotten', () => {
    const actions = Object.keys(KINDS).filter(c => !KINDS[c].opens).sort();
    expect(actions).toEqual(Object.keys(ACTION_TYPE_LABELS).sort());
  });

  it('every line opens a page that exists, alone or in number', () => {
    for (const code of Object.keys(KINDS)) {
      const one = lineView(line(code, { target: 'id-1', stepInstanceId: 's-1', instanceId: 'i-1' }), all);
      const many = lineView(line(code, { count: 3 }), all);
      expect(pageOf(one.link)).withContext(code + ' ' + one.link).toBeDefined();
      expect(pageOf(many.link)).withContext(code + ' ' + many.link).toBeDefined();
      expect(one.title).withContext(code).not.toBe('');
    }
  });

  it('one action opens the action; several open « À faire » with this kind only', () => {
    expect(lineView(line('CASH_MOVEMENT', { stepInstanceId: 's-1' }), all).link).toBe('/processus/etapes/s-1/validation');
    const many = lineView(line('CASH_MOVEMENT', { count: 4, late: 1 }), all);
    expect([many.link, many.params, many.title, many.late]).toEqual(['/mes-actions', { type: 'CASH_MOVEMENT' }, 'Paiements à valider', '1 en retard']);
    expect(lineView(line('CASH_COUNT', { target: 'p-1' }), all).params).toEqual({ compter: '1' });
  });

  it('the new rights of the folders open their own part of « Entreprise » (T303)', () => {
    expect(lineView(line('FOLDER_RIGHTS'), all)).toEqual(jasmine.objectContaining({ link: '/entreprise', params: { onglet: 'dossiers' } }));
  });

  it('a delivery opens the reception already filled; without the right to see orders, never the list of orders', () => {
    expect(lineView(line('DELIVERY', { target: 'bc-1' }), all).params).toEqual({ bcId: 'bc-1' });
    expect(lineView(line('DELIVERY', { count: 2 }), has('PURCHASE_READ')).link).toBe('/stock/commandes');
    expect(lineView(line('DELIVERY', { count: 2 }), has('STOCK_MOVE')).link).toBe('/stock/receptions/new');
    expect(lineView(line('DELIVERY', { count: 2 }), has('PURCHASE_READ STOCK_MOVE')).link).withContext('T437: who receives finds them where they are received').toBe('/stock/receptions');
  });

  it('the deliveries without a price open the list already filtered, with the day of the oldest', () => {
    const l = lineView(line('TO_PRICE', { count: 3, oldest: '2026-12-02' }), all, today);
    expect([l.link, l.params, l.title]).toEqual(['/stock/a-valoriser', { status: 'NO_PRICE' }, 'Livraisons sans prix, à valoriser']);
    expect(l.detail).toBe('La plus ancienne : 02/12/2026');
  });

  it('reserves to write: the last day, urgent but not late (T349)', () => {
    const v = lineView(line('ORDER_RESERVES', { late: 1, oldest: '2026-12-30', target: 'm1' }), all);
    expect([v.late, v.detail, v.link, v.params]).toEqual(['À faire vite', 'Dernier jour pour les réserves : 30/12/2026', '/marches/m1', { onglet: 'delai' }]);
  });

  it('a kind added later by the server is shown, not lost', () => {
    const l = lineView(line('NEW_KIND', { instanceId: 'i-9' }), all);
    expect([l.title, l.link]).toEqual(['Demande à traiter', '/processes/i-9']);
  });

  it('says since when it waits, and the month in words', () => {
    expect(waitText('2026-12-20', today)).toBe('Arrivé aujourd\'hui');
    expect(waitText('2026-12-19', today)).toBe('Attend depuis hier');
    expect(lineView(line('TICKET', { count: 2, oldest: '2026-12-17' }), all, today).detail).toBe('Le plus ancien : attend depuis 3 jours');
    expect(lineView(line('INVOICE_LATE', { oldest: '2026-12-02' }), all, today).detail).toContain('02/12/2026');
    expect(lineView(line('MONTH', { target: '2026-11' }), all).detail).toBe('novembre 2026');
  });
});

describe('Home page: acts by right (T19)', () => {
  const seen = (perms: string) => { const a = actsFor(has(perms)); return a.map(x => x.short); };

  it('gives each kind of person their acts', () => {
    expect(seen('CASH_READ BANK_READ CASH_DRAFT CASH_SUBMIT INVOICE_WRITE TICKET_WRITE FIELD_CREATE'))          // finance
      .toEqual(['Opération', 'Facture', 'Problème', 'Travail']);
    expect(seen('PURCHASE_WRITE INVOICE_WRITE STOCK_MOVE FIELD_CREATE')).toEqual(['Commande', 'Facture', 'Réception', 'Travail']);
    expect(seen('STOCK_MOVE TICKET_WRITE FIELD_CREATE SITE_DAY_READ')).toEqual(['Fiche du jour', 'Problème', 'Sortie', 'Réception']); // chantier
    expect(seen('STOCK_MOVE STOCK_ADMIN TICKET_WRITE')).toEqual(['Réception', 'Sortie', 'Problème']); // storekeeper
    expect(actsFor(has('STOCK_MOVE TICKET_WRITE FIELD_CREATE')).find(a => a.short === 'Réception')?.params).toEqual({ nouveau: 'RECEPTION' }); // a photo
    expect(actsFor(has('STOCK_MOVE PURCHASE_READ TICKET_WRITE FIELD_CREATE')).map(a => a.label)).toContain('Réceptionner');   // who sees the orders gets the form
    expect(seen('TICKET_WRITE')).toEqual(['Problème']);
    expect(seen('PROJECT_READ')).toEqual([]);
    expect(seen('PROJECT_READ TICKET_READ')).toEqual([]);   // T111: who may only read is not offered a form that cannot be saved
  });

  /** Rights of the default roles, from the migrations V22, V30, V76 and V78 (those that choose an act). */
  const ROLE = {
    finance: 'PROJECT_READ TICKET_READ CASH_READ CASH_DRAFT CASH_SUBMIT CASH_POST BANK_READ BANK_RECONCILE PURCHASE_READ INVOICE_READ INVOICE_WRITE FIELD_CREATE FIELD_CHECK',
    buyer: 'PROJECT_READ STOCK_VIEW STOCK_MOVE PURCHASE_READ PURCHASE_WRITE INVOICE_READ INVOICE_WRITE FIELD_CREATE FIELD_CHECK',
    projectManager: 'PROJECT_READ TICKET_READ CASH_READ CASH_DRAFT CASH_SUBMIT STOCK_VIEW STOCK_MOVE PURCHASE_READ PURCHASE_WRITE INVOICE_READ FIELD_CREATE FIELD_CHECK',
    conducteur: 'PROJECT_READ TICKET_READ CASH_READ CASH_DRAFT STOCK_VIEW STOCK_MOVE PURCHASE_READ FIELD_CREATE FIELD_CHECK',
    siteManager: 'PROJECT_READ TICKET_READ TICKET_WRITE STOCK_VIEW STOCK_MOVE FIELD_CREATE',
    hse: 'PROJECT_READ TICKET_READ TICKET_WRITE PAPER_SEND',
    management: 'PROJECT_READ TICKET_READ CASH_READ PURCHASE_READ INVOICE_READ PAPER_SEND',
  };

  it('finance starts with « Payer », also with the right to order; the project manager with « Nouvelle commande » (T67, T138)', () => {
    for (const p of [ROLE.finance, ROLE.finance + ' PURCHASE_WRITE']) {
      expect(homeTiles(has(p)).tiles[0]).toEqual(jasmine.objectContaining({ label: 'Payer', link: '/tresorerie/operations/new' }));
    }
    expect(homeTiles(has(ROLE.projectManager)).tiles[0].label).toBe('Nouvelle commande');
  });

  it('« Bon de caisse » is for who works on site, and opens the one form of a ticket (T67)', () => {
    const who = Object.entries(ROLE).filter(([, p]) => cashTicketFor(has(p))).map(([r]) => r);
    expect(who).toEqual(['conducteur', 'siteManager']);
    const t = cashTicketFor(has(ROLE.siteManager))!;
    expect([t.link, t.params]).toEqual(['/terrain', { nouveau: 'CASH' }]);
    expect(rights(pageOf(t.link))).toContain(t.perm);
  });

  it('« Déposer un papier » is first for who sends nothing else, and one press away for the others (T148)', () => {
    const seen = (p: string) => { const t = homeTiles(has(p)); return [t.tiles.map(a => a.label), t.rest.map(a => a.label)]; };
    expect(seen(ROLE.hse)).toEqual([['Déposer un papier', 'Signaler un problème'], ['Mes papiers']]);
    expect(seen(ROLE.management)).toEqual([['Déposer un papier'], ['Mes papiers']]);
    for (const p of [ROLE.finance, ROLE.buyer, ROLE.siteManager]) expect(seen(p + ' PAPER_SEND')[1]).withContext(p).toContain('Déposer un papier');
    expect(seen(ROLE.siteManager).flat()).withContext('the company took the right away').not.toContain('Déposer un papier');
  });

  it('the chef d\'équipe has four buttons, the day first; nobody else changes (T162)', () => {
    const chef = 'PROJECT_READ SITE_DAY_READ FIELD_CREATE PAPER_SEND TICKET_READ TICKET_WRITE', first = (p: string) => homeTiles(has(p)).tiles.map(a => a.label);
    expect(first(chef)).toEqual(['La journée', 'Déposer un papier', 'Signaler un problème', 'Dire']);   // T176: speaking comes before the form of T164
    expect(homeTiles(has(chef)).rest.map(a => a.label).slice(0, 3)).toEqual(['J\'ai besoin de…', 'Bon de caisse', 'Mes demandes']);
    for (const a of [...homeTiles(has(chef)).tiles, ...homeTiles(has(chef)).rest]) expect(rights(pageOf(a.link))).withContext(a.label).toContain(a.perm);
    expect(first(chef + ' STOCK_MOVE')[0]).toBe('Fiche du jour');
    expect(first(chef + ' FIELD_CHECK')[0]).toBe('Fiche du jour');
  });

  it('each act opens a page with the same right', () => {
    const all = [homeTiles(() => true, true), homeTiles(() => true), ...Object.values(ROLE).map(p => homeTiles(has(p))), homeTiles(has('PURCHASE_WRITE MARKET_READ COST_READ')), homeTiles(has('INVOICE_WRITE'))];
    for (const a of all.flatMap(t => [...t.tiles, ...t.rest])) {
      if (a.perm) expect(rights(pageOf(a.link))).withContext(a.label).toContain(a.perm);
      else expect(pageOf(a.link)).withContext(a.label).toBeTruthy();
    }
  });
});

describe('Lists that open on my work (T19, D155)', () => {
  const places = (perms: string) => buildPlaces(MODULES, e => !e.perm || has(perms)(e.perm), has(perms));

  it('the filter is for who does the work, not for who only reads', () => {
    const buyer = places('PURCHASE_READ PURCHASE_WRITE INVOICE_READ INVOICE_WRITE');
    expect(buyer.find(p => p.code === 'achats')?.params).toEqual({ status: 'CONFIRMED' });
    expect(searchPages(buyer, 'factures')[0].params).toEqual({ status: 'DRAFT' });
    const reader = places('PURCHASE_READ INVOICE_READ');
    expect(reader.find(p => p.code === 'achats')?.params).toBeUndefined();
    expect(searchPages(reader, 'factures')[0].params).toBeUndefined();
  });
});

describe('HomeComponent (T19)', () => {
  let f: ComponentFixture<HomeComponent>;
  let http: HttpTestingController;
  const text = (s: string) => Array.from(f.nativeElement.querySelectorAll(s) as NodeListOf<HTMLElement>).map(e => e.textContent!.replace(/\s+/g, ' ').trim());

  function open(perms: string): void {
    TestBed.configureTestingModule({
      imports: [HomeComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: AuthService, useValue: { can: has(perms), me: () => null } }],
    });
    f = TestBed.createComponent(HomeComponent);
    http = TestBed.inject(HttpTestingController);
    f.detectChanges();
  }
  const answer = (h: Partial<Home>) => { http.expectOne('/api/home').flush({ lines: [], money: null, sites: null, ...h }); f.detectChanges(); };

  it('« Bon de caisse » is there first, before the answer of the server and after a failure (T67)', () => {
    open('STOCK_MOVE TICKET_WRITE FIELD_CREATE');
    const button = () => f.nativeElement.querySelector('app-home-shortcuts nav > a') as HTMLAnchorElement;
    const seen = () => [button().textContent!.trim(), button().getAttribute('href')];
    expect(seen()).toEqual(['Bon de caisse', '/terrain?nouveau=CASH']);
    http.expectOne('/api/home').flush('', { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(seen()).toEqual(['Bon de caisse', '/terrain?nouveau=CASH']);
  });

  it('« Photo d\'une livraison » opens the form, not only the list (T68)', () => {
    open('STOCK_MOVE TICKET_WRITE FIELD_CREATE');
    expect((Array.from(f.nativeElement.querySelectorAll('app-home-shortcuts a')) as HTMLElement[]).find(a => a.textContent!.includes('Photo d\'une livraison'))!.getAttribute('href')).toBe('/terrain?nouveau=RECEPTION');
  });

  it('the office does not see « Bon de caisse » among its shortcuts (T67)', () => {
    open('CASH_READ BANK_READ CASH_DRAFT FIELD_CREATE');
    expect(text('app-home-shortcuts a')).not.toContain('Bon de caisse');
    expect(text('app-home-shortcuts .tiles a')[0]).toBe('Payer');
  });

  it('payments and orders are decided in the line; their two lines leave the list, and come back if the decisions cannot be read (T69)', () => {
    open('CASH_READ');
    answer({ lines: [line('CASH_MOVEMENT', { count: 2 }), line('MONTH', { target: '2026-11' })] });
    expect(text('hydra-list-row').length).withContext('until the decisions are there').toBe(2);
    const decision = { stepInstanceId: 's1', instanceId: 'i1', subjectType: 'CASH_MOVEMENT', subjectId: 'm1', who: 'ST-1', amount: 100, what: null, invoice: null, source: 'PAPER',
      projectName: 'PRJ-B', askedBy: null, since: null, late: false, stepName: 'Visa', act: 'APPROVE', paper: null, hasPaper: true, looks: [], canApprove: true, bulk: true };
    const list = () => http.expectOne(r => r.url === '/api/my-actions/decisions' && r.params.get('size') === '5');
    list().flush({ items: [decision], total: 2, late: 0, page: 0, size: 5 });
    f.detectChanges();
    expect(text('hydra-list-row').length).toBe(1);
    expect(text('hydra-decision-row strong')).toEqual(['ST-1', '100,000 TND']);
    expect(f.nativeElement.querySelector('app-decisions > hydra-button a').getAttribute('href')).toBe('/mes-actions');
    f.debugElement.query(e => e.name === 'app-decisions').componentInstance.load();
    list().flush('', { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(text('hydra-list-row').length).toBe(2);
  });

  it('who has nothing to decide makes no second request (T69)', () => {
    open('CASH_READ');
    answer({ lines: [line('MONTH', { target: '2026-11' })] });
    http.expectNone(r => r.url.includes('decisions'));
    expect(text('app-decisions')).toEqual([]);
  });

  it('one request, five lines, then all of them on demand', () => {
    open('CASH_READ');
    answer({ lines: Object.keys(KINDS).slice(0, 8).map(c => line(c)) });
    expect(text('hydra-list-row').length).toBe(5);
    const more = f.nativeElement.querySelector('.todo > hydra-button button') as HTMLButtonElement;
    expect(more.textContent).toContain('Voir tout (8)');
    more.click();
    f.detectChanges();
    expect(text('hydra-list-row').length).toBe(8);
    expect(text('.todo > hydra-button')).toEqual([]);
  });

  it('nothing to do is said; a failure is never « rien à faire » and can be tried again', () => {
    open('PROJECT_READ');
    http.expectOne('/api/home').flush('', { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(text('hydra-error').length).toBe(1);
    expect(text('hydra-empty')).toEqual([]);
    (f.nativeElement.querySelector('hydra-error button') as HTMLButtonElement).click();
    answer({ sites: [{ id: '7', name: 'PRJ-B' }] });
    expect(text('hydra-empty')[0]).toContain('Rien à faire');
    expect(f.nativeElement.querySelector('.side hydra-list-row a').getAttribute('href')).toBe('/projects/7');
  });

  it('a box to count first hides the total, and an absent amount is not shown as zero', () => {
    open('CASH_READ');
    answer({ money: { banks: null, boxes: null, countFirst: true, inTransit: 0, toPay: null } });
    expect(text('app-home-money a')).toEqual(['CaissesComptez d\'abord']);
  });

  it('« Mes tickets, mon avance »: each number opens its own list, and a hidden balance is never zero (T56)', () => {
    open('FIELD_CREATE');
    answer({ tickets: { toFix: { count: 1, amount: 150 }, waiting: { count: 2, amount: 80 }, accepted: { count: 0, amount: 0 }, boxes: [
      { id: 'b1', name: 'Caisse PRJ-B', left: 770, waiting: 80, countFirst: false },
      { id: 'b2', name: 'Caisse PRJ-C', left: null, waiting: null, countFirst: true }] } });
    expect(text('app-home-tickets h2')).toEqual(['Mes tickets, mon avance']);
    const boxes = text('app-home-tickets .box');
    expect(boxes[0]).toContain('770,000');
    expect(boxes[0]).toContain('80,000 TND de tickets envoyés');
    expect(boxes[1]).toContain('Comptez d\'abord');
    expect(boxes[1]).not.toMatch(/\d,\d{3}/);
    const links = Array.from(f.nativeElement.querySelectorAll('app-home-tickets a') as NodeListOf<HTMLAnchorElement>).map(a => a.getAttribute('href'));
    expect(links).toEqual([...['TO_FIX', 'PENDING', 'ACCEPTED_MONTH'].map(s => `/terrain?kind=CASH&source=mine&status=${s}`), '/terrain?nouveau=CASH']);
    expect(rights(pageOf('/terrain'))).toEqual(['FIELD_CREATE', 'PAPER_SEND']);
    expect(text('hydra-empty')[0]).toContain('Un ticket refusé est à corriger');
  });

  it('who holds no box reads « Mes tickets »; who has no ticket sees no card', () => {
    open('FIELD_CREATE');
    const none = { count: 0, amount: 0 };
    answer({ tickets: { toFix: none, waiting: { count: 1, amount: 0 }, accepted: none, boxes: [] } });
    expect(text('app-home-tickets h2')).toEqual(['Mes tickets']);
    expect(text('app-home-tickets hydra-list-row').length).toBe(2);
    f.componentInstance['home'].set({ lines: [], money: null, sites: null, tickets: null });
    f.detectChanges();
    expect(text('app-home-tickets')).toEqual([]);
  });
});
