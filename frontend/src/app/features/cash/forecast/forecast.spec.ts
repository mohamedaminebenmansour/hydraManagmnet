import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { routes } from '@app/app.routes';
import { plain } from '@app/shared/forms/pick.component';
import { CASH_MANIFEST } from '../cash.manifest';
import { ALERTS, amountText } from '../state/alert-words';
import { Forecast, ForecastLine } from './forecast.api';
import { ForecastComponent } from './forecast.component';
import { day, lineLink, lowLook, lineNote, lowNote, matches, monthsText, weekState, weekText } from './forecast-words';
import { itemErrors } from './item-dialog.component';
import { taxError } from './tax-dialog.component';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ').trim();
const paths = routes.flatMap(r => r.children ?? []).map(r => r.path ?? '');
const exists = (to: string) => paths.some(p => new RegExp('^/' + p.replace(/:\w+/g, '[^/]+') + '$').test(to));
const line = (o: Partial<ForecastLine> = {}): ForecastLine => ({
  date: '2027-01-08', week: 1, source: 'FACTURE', label: 'Facture FA-1', who: 'ST-1 · PRJ-A', in: null, out: 30000, late: false, assumed: false,
  noAmount: false, refId: 'f1', ...o,
});
const low = { amount: 45000, week: 13, from: '2027-03-29', state: 'OK' as const, minimum: 30000, weekOut: 8846.154 };

/** Invented figures (SOC-A, PRJ-A, ST-1): the example of the spec, shortened. */
const forecast = (o: Partial<Forecast> = {}): Forecast => ({
  today: '2027-01-05', sentence: ['Point bas prévu : 45 000,000 TND la semaine du 29/03/2027, au-dessus du minimum des comptes.'], part: false,
  canEdit: true, canTaxes: true, defaultTaxes: true,
  items: [{ id: 'i1', direction: 'IN', label: 'Décompte n°2', amount: 60000, dueDate: '2027-01-20', repeatUntil: null, projectId: null, projectName: null,
    note: null, version: 0, createdBy: 'MO-A' }],
  plan: {
    today: '2027-01-05', start: 100000, countFirst: false, oldestBank: 'BQ-1', oldestStatement: '2027-01-01', minimum: 30000,
    weeks: Array.from({ length: 13 }, (_, i) => ({ n: i + 1, from: i === 0 ? '2027-01-05' : `W${i + 1}`, to: `T${i + 1}`, in: i === 2 ? 60000 : 0,
      out: i === 0 ? 40000 : i === 12 ? 25000 : 0, end: i === 0 || i === 1 ? 60000 : i === 12 ? 45000 : 120000 })),
    lines: [line(), line({ source: 'CIRCUIT', label: 'Paiement', date: '2027-01-02', out: 10000, late: true, refId: 'm1' }),
      line({ source: 'TYPED', label: 'Décompte n°2', date: '2027-01-20', week: 3, in: 60000, out: null, refId: 'i1', who: null })],
    low, taxesWithoutAmount: 0, assumed: 0, late: 1, pastTyped: 0, anyIn: true,
  },
  ...o,
});

describe('Prévision: words, checks and links (T31)', () => {
  it('names each week and the point bas with words, never a colour alone (PV7)', () => {
    expect(day('2027-01-05')).toBe('05/01/2027');
    expect(weekText('2027-01-05', '2027-01-11')).toBe('du 05/01 au 11/01');
    expect(flat(lowNote(low))).toBe('Semaine du 29/03 · minimum des comptes 30 000,000 TND');
    expect(lowNote({ ...low, minimum: 0 })).toBe('Semaine du 29/03 · aucun minimum fixé');
    expect(weekState(29999, low)).toBe('BELOW');
    expect(weekState(35000, low)).toBe('NEAR');                                   // less than one average week of exits above
    expect(weekState(45000, low)).toBe('OK');
    expect(weekState(null, low)).toBeNull();
    expect(lowLook('OK', 0).label).toBe('Au-dessus de zéro');
    expect(lowLook('OK', 30000).label).toBe('Au-dessus du minimum');
  });

  it('says why a line is special (PV3, PV4, PV5)', () => {
    expect(lineNote(line({ late: true }))).toBe('en retard');
    expect(lineNote(line({ source: 'CIRCUIT', late: true }))).toBe('en attente du visa');
    expect(lineNote(line({ source: 'TYPED', late: true }))).toBe('date passée : à mettre à jour');
    expect(lineNote(line({ assumed: true, late: true }))).toBe('en retard, échéance supposée');
    expect(lineNote(line({ source: 'TAX', noAmount: true, refId: null }))).toBe('montant à saisir');
    expect(monthsText([1, 4, 7, 10])).toBe('janvier, avril, juillet, octobre');
    expect(monthsText([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12])).toBe('tous les mois');
  });

  it('filters the lines like the server would', () => {
    const l = line();
    expect(matches(l, '1', [], undefined, '', plain)).toBeTrue();
    expect(matches(l, '2', [], undefined, '', plain)).toBeFalse();
    expect(matches(l, undefined, ['TAX'], undefined, '', plain)).toBeFalse();
    expect(matches(l, undefined, [], 'IN', '', plain)).toBeFalse();
    expect(matches(l, undefined, [], undefined, plain('prj-a'), plain)).toBeTrue();
  });

  it('checks the form and the calendar as the server does', () => {
    const r = { direction: 'IN' as const, label: 'Décompte', amount: 1000, dueDate: '2027-01-05', repeatUntil: null, projectId: null, note: null, version: null };
    expect(itemErrors(r, '2027-01-05')).toEqual({});
    expect(Object.keys(itemErrors({ ...r, label: 'x', amount: 0, dueDate: '' }, '2027-01-05'))).toEqual(['label', 'amount', 'dueDate']);
    expect(itemErrors({ ...r, dueDate: '2027-01-04' }, '2027-01-05')['dueDate']).toContain('passée');
    expect(itemErrors({ ...r, dueDate: '2027-01-04' }, null)).toEqual({});                        // a line already typed may stay where it was
    expect(itemErrors({ ...r, repeatUntil: '2027-01-01' }, '2027-01-05')['repeatUntil']).toBeTruthy();
    const t = { label: 'TVA', months: [1], day: 28, amount: null, active: true };
    expect(taxError([t])).toBe('');
    expect(taxError([t, { ...t }])).toContain('Deux échéances');
    expect(taxError([{ ...t, day: 32 }])).toContain('entre 1 et 31');
    expect(taxError([{ ...t, months: [] }])).toContain('au moins un mois');
  });

  it('every link opens a page that exists', () => {
    expect(exists('/tresorerie/prevision')).toBeTrue();
    expect(exists(lineLink(line())!.link)).withContext(lineLink(line())!.link).toBeTrue();
    expect(exists(lineLink(line({ source: 'CIRCUIT' }))!.link)).toBeTrue();
    expect(lineLink(line({ source: 'TAX', refId: null }))).toBeNull();
    expect(exists(ALERTS.FORECAST_LOW.action({} as never, () => true).link!)).toBeTrue();
    expect(exists(ALERTS.TAX_DUE.action({} as never, () => true).link!)).toBeTrue();
    expect(flat(amountText('FORECAST_LOW', -5000))).toBe('Il manque 5 000,000 TND');
    expect(CASH_MANIFEST.menu.find(e => e.path === '/tresorerie/prevision')?.tab?.place).toBe('argent');
  });
});

describe('Prévision page (T31)', () => {
  it('shows the sentence, three figures, the 13 weeks with the point bas, then the lines with their total', () => {
    TestBed.configureTestingModule({
      imports: [ForecastComponent],
      providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService],
    });
    const f = TestBed.createComponent(ForecastComponent);
    const http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.match(r => r.url.startsWith('/api/projects')).forEach(r => r.flush([]));
    http.expectOne('/api/cash/insight/forecast').flush(forecast());
    f.detectChanges();
    const el: HTMLElement = f.nativeElement;
    expect(flat(el.querySelector('.sentence')!.textContent!)).toContain('Point bas prévu : 45 000,000 TND');
    expect(Array.from(el.querySelectorAll('app-dash-figure')).map(e => e.getAttribute('data-figure')))
      .toEqual(["Aujourd'hui", 'Point bas sur 13 semaines', 'Dans 13 semaines']);
    expect(flat(el.querySelector('.state')!.textContent!)).toBe('Au-dessus du minimum');
    const tables = el.querySelectorAll('hydra-grid');
    expect(tables.length).toBe(2);
    const weeks = Array.from(tables[0].querySelectorAll('tbody tr')).map(r => flat(r.textContent!));
    expect(weeks.length).toBe(13);
    expect(weeks[12]).toContain('Semaine 13 · point bas');
    expect(flat(tables[1].querySelector('tfoot')!.textContent!)).toContain('40 000,000');      // exits of the filtered lines
    expect(el.textContent).toContain('Ajouter une prévision');
    expect(el.textContent).toContain('Échéances fiscales');
  });
});
