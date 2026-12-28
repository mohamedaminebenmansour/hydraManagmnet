import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { DelayTabComponent } from './delay-tab.component';
import { Clock, Delay, OrderRow, Stop } from './delay.api';
import { STOP_STATES, clockText, clockWhy, orderEffect, orderText, stopNext, stopPeriod, typed } from './delay-words';
import { StopFormComponent } from './stop-form.component';
import { StopPanelComponent } from './stop-panel.component';

const clock = (o: Partial<Clock> = {}): Clock => ({ state: 'SOON', start: '2026-03-02', firstEnd: '2026-06-09', end: '2026-06-24', stoppedDays: 10, addedDays: 5, stoppedSince: null, daysLeft: 20, lateDays: 0,
  penalty: 0, penaltyPerDay: 100, penaltyMax: 5000, capOn: '2026-08-13', hoped: null, ...o });
const stop = (o: Partial<Stop> = {}): Stop => ({ id: 's1', projectId: 'p', projectName: 'PRJ-A', causeId: 'c1', cause: 'Pluie', weather: true, byClient: false, startedOn: '2026-04-01', endedOn: '2026-04-05', days: 5,
  place: null, note: null, rainMm: 18.5, windKmh: null, requestedOn: null, requestRef: null, refusedOn: null, refuseNote: null, state: 'TO_REQUEST', open: false, due: '2026-04-16', late: false, proof: null, askedLate: false,
  answer: null, files: [], by: 'Chef', version: 0, canDeclare: true, canWrite: true, marketId: 'm1', overlap: null, ...o });
const order = (o: Partial<OrderRow> = {}): OrderRow => ({ id: 'o1', kind: 'START', paper: 'OS', number: '1', datedOn: '2026-03-01', receivedOn: '2026-03-01', effectiveOn: '2026-03-01', days: null, stopId: null, stop: null,
  subject: null, file: true, reservedOn: null, reserveDue: null, by: 'MO-A', cancelReason: null, ...o });
const delay = (o: Partial<Delay> = {}): Delay => ({ card: { saved: true, delayValue: 100, delayUnit: 'DAY', startRule: 'DAY_AFTER', penaltyRate: 1, penaltyCap: 5, penaltyAmount: null, requestDays: 15, answerDays: 10,
  reserveDays: 15, rainMm: null, windKmh: null, journalRequired: true, subApproval: true, guaranteePercent: null, guaranteeDays: null, notifiedOn: null, finishedOn: null, billPapers: null, note: null, version: 1, offerOn: null, advancePercent: null },
  clock: clock(), amount: 100000, marketHt: 100000, orders: [order()], stops: [stop()], canWrite: true, ...o });
const options = { projects: [{ id: 'p', label: 'PRJ-A' }], causes: [{ id: 'c1', label: 'Pluie', claimable: true, weather: true, byClient: false, active: true }], settings: {} };
const flat = (s: string | null) => (s ?? '').replace(/[\s\u00a0\u202f]+/g, ' ').trim();

describe('Délai et arrêts: words (T94)', () => {
  it('says the days left, the last day and the days late', () => {
    expect([clockText('RUNNING', 40), clockText('URGENT', 1), clockText('URGENT', 0), clockText('LATE', -20), clockText('STOPPED', 5)])
      .toEqual(['Reste 40 jours', 'Reste 1 jour', 'Dernier jour', 'En retard de 20 jours', 'Arrêté, reste 5 jours']);
  });

  it('explains the end with each part, and nothing without a start', () => {
    expect(clockWhy(clock())).toBe('Début le 02/03/2026 · fin prévue le 09/06/2026 · + 10 jours d\'arrêt par ordre de service · + 5 jours de prolongation.');
    expect(clockWhy(clock({ start: null, end: null }))).toBe('');
  });

  it('names an order, a stop and its next step', () => {
    expect(orderText(order({ paper: 'AVENANT', number: '2' }))).toBe('Avenant n° 2 du 01/03/2026');
    expect(orderEffect(order({ kind: 'EXTENSION', days: 12 }))).toBe('Ajoute 12 jours');
    expect(stopPeriod(stop({ endedOn: null }))).toContain('Arrêté depuis le 01/04/2026');
    expect(stopNext(stop())).toBe('À demander au client avant le 16/04/2026.');
    expect(stopNext(stop({ late: true }))).toContain('Demandez quand même');
    expect(stopNext(stop({ state: 'WAITING', requestedOn: '2026-04-06', requestRef: 'C-4', late: true }))).toContain('relancez le client');
    for (const s of Object.values(STOP_STATES)) { expect(s.label).toBeTruthy(); expect(s.icon).toMatch(/^pi-/); }
  });

  it('reads what is typed', () => {
    expect([typed('18,5', 1000, 1), typed('', 9), typed('365', 365)]).toEqual([18.5, null, 365]);
    for (const wrong of ['18,55', '-1', 'abc', '2000']) expect(typed(wrong, 1000, 1)).withContext(wrong).toBeNaN();
  });
});

describe('Délai et arrêts: screens (T94)', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });

  function tab(d: Delay): ComponentFixture<DelayTabComponent> {
    const f = TestBed.createComponent(DelayTabComponent);
    f.componentRef.setInput('market', 'm1');
    f.componentRef.setInput('project', 'p');
    f.detectChanges();
    http.expectOne('/api/markets/m1/delay').flush(d);
    http.expectOne('/api/stops/options').flush(options);
    f.detectChanges();
    return f;
  }
  const buttons = (f: ComponentFixture<unknown>) => [...f.nativeElement.querySelectorAll('hydra-button')].map((b: Element) => flat(b.textContent));

  it('shows the end first; a stop only asked is a hope, said apart', () => {
    const f = tab(delay({ clock: clock({ hoped: '2026-06-29' }) }));
    const top = flat(f.nativeElement.querySelector('.clock').textContent);
    expect(top).toContain('Fin du contrat : 24/06/2026');
    expect(top).toContain('Reste 20 jours');
    expect(top).toContain('29/06/2026. Ce n\'est pas encore acquis.');
    expect(buttons(f)).toEqual(['Modifier la fiche', 'Ajouter un ordre', 'Réserves', 'Annuler', 'Déclarer un arrêt']);
  });

  it('an order is read once: « Pas de réserves » is one touch, and it is said (T349)', () => {
    const f = tab(delay()), c = f.componentInstance as unknown as Record<string, any>;
    c['ask'](c['data']().orders[0], 'reserves');
    c['answer'](true);
    const r = http.expectOne(x => x.method === 'PUT' && x.url.endsWith('/reserves'));
    expect(r.request.body).toEqual({ on: null, none: true });
    r.flush(null);
    const d = delay();
    http.expectOne('/api/markets/m1/delay').flush({ ...d, orders: d.orders.map(o => ({ ...o, reserveDue: null, noReserve: true })) });
    f.detectChanges();
    expect(flat(f.nativeElement.textContent)).toContain('Lu, pas de réserves');
  });

  it('who only reads the market changes nothing', () => {
    const f = tab(delay({ canWrite: false }));
    expect(buttons(f)).toEqual(['Déclarer un arrêt']);
  });

  it('without a card, one thing to do', () => {
    const d = delay();
    const f = tab({ ...d, card: { ...d.card, saved: false, delayValue: null }, clock: clock({ state: 'NO_DELAY', end: null, start: null }), orders: [], stops: [] });
    expect(flat(f.nativeElement.textContent)).toContain('Remplissez la fiche contrat pour suivre le délai.');
    expect(f.nativeElement.querySelectorAll('hydra-button .main, hydra-button.main').length).toBe(1);
  });

  it('declares a stop with its photo; a second try after a cut sends the same id', () => {
    const f = TestBed.createComponent(StopFormComponent), c = f.componentInstance as unknown as Record<string, any>;
    f.detectChanges();
    c['show'](options, null);
    c['cause'].set('c1');
    c['rain'].set('abc');
    c['save']();
    http.expectNone('/api/stops');
    c['rain'].set('18,5');
    c['take'](new File(['x'], 'a.png', { type: 'image/png' }));
    const ids: string[] = [];
    const send = async () => { c['save'](); const r = http.expectOne('/api/stops'); const sent = JSON.parse(await (r.request.body.get('stop') as Blob).text()); ids.push(sent.id); expect(sent.rainMm).toBe(18.5); expect(sent.projectId).toBe('p'); expect(r.request.body.getAll('files').length).toBe(1); return r; };
    return send().then(r => { r.flush('', { status: 0, statusText: 'cut' }); return send(); }).then(r => { r.flush(stop()); expect(ids[0]).toBe(ids[1]); });
  });

  it('gives each person only their steps', () => {
    const f = TestBed.createComponent(StopPanelComponent);
    f.detectChanges();
    const see = (s: Stop) => { f.componentInstance.show(s); f.detectChanges(); return [...f.nativeElement.querySelectorAll('footer hydra-button')].map((b: Element) => flat(b.textContent)); };
    expect(see(stop())).toEqual(['Demande faite au client', 'Accepté par un ordre', 'Ajouter un fichier', 'Modifier', 'Annuler l\'arrêt']);
    expect(see(stop({ canWrite: false }))).toEqual(['Ajouter un fichier', 'Modifier', 'Annuler l\'arrêt']);
    expect(see(stop({ state: 'WAITING', requestedOn: '2026-04-06' }))).toContain('Refusé');
    expect(see(stop({ state: 'ACCEPTED', answer: 'OS n°3' }))).toEqual(['Ajouter un fichier']);
  });
});
