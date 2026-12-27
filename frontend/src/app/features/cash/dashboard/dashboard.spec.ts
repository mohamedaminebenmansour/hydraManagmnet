import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PAGES } from '@app/app.pages';
import { CASH_MANIFEST } from '../cash.manifest';
import { ALERTS } from '../state/alert-words';
import { CompanyComponentHarness } from './dashboard.spec.data';
import { CompanyDashboardComponent } from './company.component';
import { compareText, dayOfInstant, daysText, decisionLink, flowLink, monthName, siteState, statementText } from './dashboard-words';
import { SiteDashboardComponent } from './site.component';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();
const paths = PAGES.map(r => r.path ?? '');
const exists = (to: string) => paths.some(p => new RegExp('^/' + p.replace(/:\w+/g, '[^/]+') + '$').test(to));

describe('Dashboards: words and links (T30)', () => {
  it('compares a month with the same days of the month before, in words', () => {
    expect(daysText('2026-11-01', '2026-11-20')).toBe('du 1er au 20 novembre');
    expect(flat(compareText(100000, 60000, '2026-11-01', '2026-11-20'))).toBe('du 1er au 20 novembre : 60 000,000 (+40 000,000)');
    expect(flat(compareText(5, 5, '2026-11-01', '2026-11-20'))).toContain('(pareil)');
    expect(compareText(null, 5, '2026-11-01', '2026-11-20')).toBe('');
    expect(monthName('2026-02')).toBe('février 2026');
    expect(dayOfInstant('2026-12-20T23:45:00Z')).toBe('21/12/2026');            // already Monday in Tunis
  });

  it('says how old the oldest statement is, or that there is none', () => {
    expect(statementText('BQ-2', '2026-12-01', '2026-12-20')).toBe('Relevé le plus ancien : BQ-2, il y a 19 jours');
    expect(statementText('BQ-2', null, '2026-12-20')).toBe('BQ-2 : aucun relevé, solde non prouvé');
    expect(statementText(null, null, '2026-12-20')).toBe('Aucun compte en banque');
  });

  it('every link opens a page that exists, with the same filter as the figure', () => {
    expect(flowLink('2026-12-01', '2026-12-20', 'OUT')).toEqual({ link: '/tresorerie/ou-va-argent',
      params: { view: 'PROJECT', period: 'DATES', from: '2026-12-01', to: '2026-12-20', branch: 'OUT' } });
    expect(exists(flowLink(null, '2026-12-20', 'IN', 'p1').link)).toBeTrue();
    const pay = decisionLink({ type: 'CASH_MOVEMENT', label: 'Paiement', project: 'PRJ-A', amount: 900, since: null, late: false, stepInstanceId: 's1', instanceId: 'i1', subjectId: 'm1' });
    expect(exists(pay.link)).withContext(pay.link).toBeTrue();
    expect(exists('/tableau-de-bord')).toBeTrue();
    expect(exists('/projects/p1/tableau')).toBeTrue();
    expect(exists(ALERTS.SITE_CASH.action({ subject: 'p1' } as never, () => true).link!)).toBeTrue();
    expect(CASH_MANIFEST.menu.find(e => e.path === '/tableau-de-bord')?.tab).toEqual({ place: 'accueil', label: 'Tableau de bord', order: 2 });
  });

  it('names the state of a chantier with a word, never a colour alone (A12)', () => {
    const s = { id: 'p', name: 'PRJ-A', client: null, market: null, committed: null, cost: null, in: 0, out: 30000, balance: -30000, alert: true, snoozed: false };
    expect(siteState(s)).toBe("wait|Payé plus qu'encaissé");
    expect(siteState({ ...s, alert: false })).toBe('info|Vit de la société');
    expect(siteState({ ...s, alert: false, balance: 10 })).toBe('ok|Vit de son argent');
  });
});

describe('Company dashboard (T30)', () => {
  let f: ComponentFixture<CompanyDashboardComponent>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [CompanyDashboardComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService],
    });
    f = TestBed.createComponent(CompanyDashboardComponent);
    http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/cash/insight/dashboard').flush(CompanyComponentHarness.board());
    f.detectChanges();
  });

  it('shows the sentence first, then six figures at most, each opening its lines', () => {
    const el: HTMLElement = f.nativeElement;
    expect(flat(el.querySelector('.sentence')!.textContent!)).toContain('Argent disponible : 73 000,000 TND.');
    const figures = Array.from(el.querySelectorAll('app-dash-figure'));
    expect(figures.length).toBeLessThanOrEqual(6);
    const paid = el.querySelector('[data-figure="Payé ce mois"] a') as HTMLAnchorElement;
    expect(paid.getAttribute('href')).toContain('branch=OUT');
    expect(flat(paid.textContent!)).toContain('du 1er au 20 novembre : 70 000,000 (+10 000,000)');
    const low = el.querySelector('[data-figure="Point bas sur 13 semaines"] a') as HTMLAnchorElement;          // T31
    expect(low.getAttribute('href')).toBe('/tresorerie/prevision');
    expect(flat(low.textContent!)).toContain('41 000,000');
    expect(flat(low.textContent!)).toContain('Proche du minimum · Semaine du 11/01 · minimum des comptes 30 000,000 TND');
    expect(flat(el.querySelector('.owed')!.textContent!)).toContain('On nous doit : pas encore suivi');
  });

  it('says what the clients owe, with a link to the markets (T43)', () => {
    f.componentInstance['board'].set(CompanyComponentHarness.board({ owed: { amount: 8150.85, markets: 1 } }));
    f.detectChanges();
    const owed = f.nativeElement.querySelector('.owed') as HTMLElement;
    expect(flat(owed.textContent!)).toBe('On nous doit : 8 150,850 TND sur 1 marché client.');
    expect(owed.querySelector('a')!.getAttribute('href')).toBe('/marches');
    expect(exists('/marches')).toBeTrue();
  });

  it('lists the chantiers worst first, with the total of the filtered lines', () => {
    const rows = Array.from(f.nativeElement.querySelectorAll('tbody tr') as NodeListOf<HTMLElement>).map(r => flat(r.textContent!));
    expect(rows[0]).toContain('PRJ-B');
    expect(rows[0]).toContain("Payé plus qu'encaissé");
    expect(flat(f.nativeElement.querySelector('tfoot')?.textContent ?? '')).toContain('50 000,000');
  });
});

describe('Chantier dashboard: the client and the margin (T43)', () => {
  const account = { position: { marketId: 'm1', projectId: 'p1', marketHt: 20000, worksHt: 9000, due: 8150.85, received: 0, left: 8150.85, asOf: '2026-12-10', decomptes: 1 },
    margin: { amount: 5500, percent: 61, cost: 3500, costAfter: 700, asOf: '2026-12-10' } };
  const show = (o: Parameters<typeof CompanyComponentHarness.site>[0]) => {
    TestBed.configureTestingModule({
      imports: [SiteDashboardComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'p1' }) } } }],
    });
    const f = TestBed.createComponent(SiteDashboardComponent);
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/cash/insight/dashboard/projects/p1').flush(CompanyComponentHarness.site(o));
    f.detectChanges();
    return f.nativeElement as HTMLElement;
  };

  it('gives the margin with its day, its costs, and the later costs apart', () => {
    const el = show({ account });
    const margin = flat(el.querySelector('[data-figure="Marge HT"]')!.textContent!);
    expect(margin).toContain('+5 500,000');
    expect(margin).toContain('Au 10/12/2026 : 61 % des travaux · coûts 3 500,000 TND · coûts depuis, pas encore décomptés : 700,000 TND');
    expect(el.querySelector('[data-figure="Reste à encaisser"] a')!.getAttribute('href')).toBe('/marches/m1');
  });

  it('says what stays at the end as a forecast, with its rule of three, and stays silent when it is too early (T244)', () => {
    const end = flat(show({ account: { ...account, atEnd: { amount: -2000, percent: -10, works: 20000, cost: 22000, done: 45 } } }).querySelector('[data-figure="À la fin (prévision)"]')!.textContent!);
    expect(end).toContain('2 000,000');
    expect(end).toContain('Si le reste coûte comme le début : 20 000,000 TND de travaux − 22 000,000 TND de coûts. Calculé sur 45 % des travaux');
    TestBed.resetTestingModule();
    expect(flat(show({ account }).querySelector('[data-figure="À la fin (prévision)"]')!.textContent!)).toContain('Pas encore');
  });

  it('no margin without the right to the costs, and a word before the first décompte', () => {
    expect(show({ account: { ...account, margin: null }, seesCost: false }).querySelector('[data-figure="Marge HT"]')).toBeNull();
    TestBed.resetTestingModule();
    const el = show({ account: { ...account, margin: null } });
    expect(flat(el.querySelector('[data-figure="Marge HT"]')!.textContent!)).toContain('Pas encore');
  });
});

describe('Chantier dashboard (T30)', () => {
  it('shows only the figures the person may read, and never a margin', () => {
    TestBed.configureTestingModule({
      imports: [SiteDashboardComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'p1' }) } } }],
    });
    const f = TestBed.createComponent(SiteDashboardComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/cash/insight/dashboard/projects/p1').flush(CompanyComponentHarness.site({ seesMoney: false, in: null, out: null, balance: null }));
    f.detectChanges();
    const labels = Array.from(f.nativeElement.querySelectorAll('app-dash-figure') as NodeListOf<HTMLElement>).map(e => e.getAttribute('data-figure'));
    expect(labels).toEqual(['Marché', 'Engagé HT', 'Coût HT']);
    expect(f.nativeElement.textContent).not.toMatch(/bénéfice|Marge à ce jour/i);
  });
});
