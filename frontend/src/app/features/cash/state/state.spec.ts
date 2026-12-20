import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { routes } from '@app/app.routes';
import { AuthService } from '@app/core/auth.service';
import { HomeWatchComponent } from '@app/features/home/watch-card.component';
import { ALERTS, accountState, ago, amountText, detail, stateLook } from './alert-words';
import { Account, AlertCode, MoneyAlert, MoneyState } from './state.api';
import { MoneyStateComponent } from './state.component';

const alert = (code: AlertCode, o: Partial<MoneyAlert> = {}): MoneyAlert => ({ code, red: false, subject: 'b1', name: 'BQ-1', amount: null, operations: 0, since: null, upTo: null,
  who: 'Le gérant', mine: true, snoozed: false, snooze: null, ...o });
const account = (o: Partial<Account> = {}): Account => ({ id: 'b1', name: 'BQ-1', type: 'BANK', bankName: 'Banque X', holderName: null, balance: 12000, countFirst: false, minimum: null,
  lastCheck: '2026-12-10', statementBalance: 11500, gap: { hydra: 12000, total: 500, unseen: -800, lines: 300, rest: 1000 }, toExplain: 1, openGap: null, ...o });

/** « 12 000,000 » with the spaces of the screen made plain. */
const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();

describe('Money alerts: words and actions (T29)', () => {
  it('each action opens a page that exists', () => {
    const paths = (routes.flatMap(r => r.children ?? []).map(r => r.path ?? ''));
    for (const [code, k] of Object.entries(ALERTS)) {
      for (const can of [() => true, () => false]) {
        const to = k.action(alert(code as AlertCode), can).link;
        if (!to) { expect(['GAP', 'CASH_LIMIT']).withContext(code).toContain(code); continue; }
        expect(paths.some(p => new RegExp('^/' + p.replace(/:\w+/g, '[^/]+') + '$').test(to))).withContext(`${code} ${to}`).toBeTrue();
      }
    }
  });

  it('the list that opens shows the same operations, and only to who may open it', () => {
    const a = alert('UNSEEN', { operations: 2, upTo: '2026-12-11' });
    expect(ALERTS.UNSEEN.action(a, () => true)).toEqual({ label: 'Voir les opérations', link: '/tresorerie/non-vues', params: { potId: 'b1', to: '2026-12-11' } });
    expect(ALERTS.UNSEEN.action(a, () => false).link).toBe('/tresorerie/ou-va-argent');
    expect(ALERTS.NO_PAPER.action(a, () => true).params).toEqual({ view: 'LINES', period: 'DATES', to: '2026-12-11', potId: 'b1', todo: 'paper' });
    expect(ALERTS.UNSEEN.title(a)).toBe('2 opérations non vues en banque');
    expect(ALERTS.UNSEEN.title(alert('UNSEEN', { operations: 1 }))).toBe('1 opération non vue en banque');
  });

  it('says amounts and dates in words', () => {
    expect(flat(amountText('LOW', -8000))).toBe('Il manque 8 000,000 TND');
    expect(flat(amountText('NEGATIVE', -10))).toBe('−10,000 TND');
    expect(amountText('GAP', null)).toBe('');
    expect(detail(alert('NO_PAPER', { since: '2026-12-01' }))).toBe('BQ-1 · depuis le 01/12/2026');
    expect(detail(alert('STATEMENT'))).toBe('BQ-1');
    expect(ago('2026-12-10', new Date(2026, 11, 20, 23))).toBe('il y a 10 jours');
    expect(ago('2026-12-19', new Date(2026, 11, 20))).toBe('hier');
  });

  it('an account takes the colour of its worst alert; a postponed one does not count', () => {
    expect(accountState(account(), []).state).toBe('ok|En ordre');
    const two = [alert('GAP', { red: true }), alert('UNSEEN')];
    expect(accountState(account(), two)).toEqual({ state: 'bad|Écart de banque + 1', tone: 'bad' });
    expect(accountState(account(), [{ ...two[0], snoozed: true }, two[1]]).tone).toBe('wait');
    expect(accountState(account({ countFirst: true, balance: null }), two).state).toContain("Comptez d'abord");
    expect(stateLook('bad|Écart').color).toBe('var(--hy-bad)');
  });
});

describe('« État des comptes » (T29)', () => {
  let f: ComponentFixture<MoneyStateComponent>;
  let http: HttpTestingController;
  const all = (s: string) => Array.from(f.nativeElement.querySelectorAll(s) as NodeListOf<HTMLElement>);
  const text = (s: string) => all(s).map(e => flat(e.textContent!));
  const button = (label: string, inside = '') => all(inside + ' button').find(b => flat(b.textContent!) === label) as HTMLButtonElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [MoneyStateComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { can: () => true } }],
    });
    f = TestBed.createComponent(MoneyStateComponent);
    http = TestBed.inject(HttpTestingController);
    f.detectChanges();
  });

  const answer = (s: Partial<MoneyState>) => { http.expectOne('/api/cash/insight/accounts').flush({ accounts: [account()], alerts: [], canSnooze: true, ...s }); f.detectChanges(); };

  it('shows my alerts first, the others on demand, the postponed ones apart', async () => {
    answer({ alerts: [alert('GAP', { red: true, amount: 1000 }), alert('UNSEEN', { mine: false, who: 'ST-1' }),
      alert('STATEMENT', { snoozed: true, snooze: { until: '2026-12-27', reason: 'Banque fermée', by: 'MO-A' } })] });
    expect(text('app-alert-list li strong')).toEqual(['Écart avec la banque sans explication', 'Aucun relevé de banque importé']);
    expect(text('details')[0]).toContain("Reportée jusqu'au 27/12/2026 par MO-A : « Banque fermée »");
    await TestBed.inject(Router).navigate([], { queryParams: { who: 'ALL' } });
    f.detectChanges();
    expect(text('app-alert-list li').some(t => t.includes('Pour ST-1'))).toBeTrue();
  });

  it('says that all is well, and a failure is never « en ordre »', () => {
    http.expectOne('/api/cash/insight/accounts').flush('', { status: 500, statusText: 'x' });
    f.detectChanges();
    expect(text('hydra-error').length).toBe(1);
    expect(text('hydra-empty')).toEqual([]);
    button('Réessayer', 'hydra-error').click();
    answer({});
    expect(text('hydra-empty')[0]).toContain('vos comptes sont en ordre');
    expect(text('tbody tr')[0]).toContain('En ordre');
  });

  it('opens the difference of a bank: three parts that add up', () => {
    answer({ alerts: [alert('GAP', { red: true, amount: 1000 })] });
    button("Voir l'écart").click();
    f.detectChanges();
    expect(text('app-account-gap li b')).toEqual(['−800,000', '+300,000', '+1 000,000']);
    expect(text('app-account-gap .sum')[0]).toContain('+500,000');
  });

  it('postpones only with a reason', () => {
    answer({ alerts: [alert('GAP', { red: true, amount: 1000 })] });
    button('Reporter', 'app-alert-list').click();
    f.detectChanges();
    button('Reporter', 'app-alert-snooze').click();
    f.detectChanges();
    expect(text('app-alert-snooze .bad')[0]).toContain('Écrivez pourquoi');
    const why = all('app-alert-snooze textarea')[0] as HTMLTextAreaElement;
    why.value = 'Attente du relevé';
    why.dispatchEvent(new Event('input'));
    f.detectChanges();
    button('Reporter', 'app-alert-snooze').click();
    const sent = http.expectOne('/api/cash/insight/alerts/snooze');
    expect(sent.request.body).toEqual(jasmine.objectContaining({ code: 'GAP', subject: 'b1', reason: 'Attente du relevé' }));
    sent.flush({ accounts: [account()], alerts: [], canSnooze: true });
    f.detectChanges();
    expect(text('app-alert-list')).toEqual([]);
  });

  it('the settings refuse a number of days that says nothing', () => {
    answer({});
    button('Régler les alertes').click();
    http.expectOne('/api/cash/insight/alert-rules').flush({ rules: [{ code: 'UNSEEN', active: true, threshold: 5, userId: null, userName: null }], minimums: [{ potId: 'b1', name: 'BQ-1', amount: null }] });
    http.expectOne('/api/users/options').flush([{ id: 'u1', fullName: 'MO-A', email: 'a@hydra.test' }]);
    f.detectChanges();
    const days = all('app-alert-rules input[type=number]')[0] as HTMLInputElement;
    days.value = '0';
    days.dispatchEvent(new Event('input'));
    f.detectChanges();
    button('Enregistrer les réglages').click();
    expect(text('app-alert-rules .bad')[0]).toContain('Entre 1 et 365 jours');
    days.value = '8';
    days.dispatchEvent(new Event('input'));
    button('Enregistrer les réglages').click();
    const sent = http.expectOne(r => r.method === 'PUT' && r.url === '/api/cash/insight/alert-rules');
    expect(sent.request.body.rules[0].threshold).toBe(8);
  });
});

describe('Home page: « À surveiller » (T29)', () => {
  it('one line per kind, with the account when there is one', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([])] });
    const f = TestBed.createComponent(HomeWatchComponent);
    f.componentRef.setInput('alerts', [{ code: 'GAP', red: true, count: 1, name: 'BQ-1', amount: 1000 }, { code: 'NO_PAPER', red: false, count: 3, name: null, amount: null }]);
    f.detectChanges();
    const rows = Array.from(f.nativeElement.querySelectorAll('hydra-list-row a') as NodeListOf<HTMLAnchorElement>);
    expect(rows.map(r => r.getAttribute('href'))).toEqual(['/tresorerie/etat-comptes?alert=GAP', '/tresorerie/etat-comptes?alert=NO_PAPER']);
    expect(flat(rows[0].textContent!)).toContain('BQ-1 · 1 000,000 TND');
    expect(flat(rows[1].textContent!)).toContain('Plusieurs comptes');
  });
});
