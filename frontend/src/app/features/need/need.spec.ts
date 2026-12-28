import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { actionTarget } from '@app/core/services/my-actions.service';
import { NeedAskComponent } from './need-ask.component';
import { NeedPanelComponent } from './need-panel.component';
import { NeedDetail, NeedMay, NeedRow, NeedStart } from './need.api';
import { needLook, needTitle } from './need-words';

const START: NeedStart = { items: [{ id: 'i1', label: 'Manchon 63', unit: 'u' }], machines: [{ id: 'm1', label: 'Pelle 20 t', unit: null }], trades: [], articles: [], teams: [{ id: 't1', label: 'ST-A', unit: null }], boxes: [] };
const NO: NeedMay = { give: false, move: false, order: false, toBuy: false, plan: false, say: false, refuse: false, cancel: false, explain: false, decide: false };
const ROW: NeedRow = { id: 'r1', kind: 'MATERIAL', what: 'Manchon 63', quantity: 20, unit: 'u', projectId: 'p1', projectName: 'CH-A', neededOn: null, urgent: false, askedBy: 'P-1', askedAt: '2026-01-05T08:00:00Z',
  forWhom: null, state: 'SERVE', where: 'Accepté, à préparer au dépôt : P-2.', since: null, late: false, explain: false, amount: null };
const detail = (may: Partial<NeedMay>, o: Partial<NeedDetail> = {}): NeedDetail => ({ row: ROW, note: null, article: null, itemId: 'i1', item: 'Manchon 63', left: 20, draftId: null, endReason: null, explanation: null,
  explainBefore: null, photos: [], voice: false, acts: [], answers: [], stores: [{ id: 's1', name: 'Dépôt CH-A', projectId: 'p1', quantity: 5 }, { id: 's2', name: 'Dépôt central', projectId: null, quantity: 90 }],
  may: { ...NO, ...may }, visa: null, ...o });

describe('« J\'ai besoin de… » (T164)', () => {
  let f: ComponentFixture<unknown>, http: HttpTestingController;
  const text = () => (document.body.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const press = (label: string) => { Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
  const set = (id: string, value: string, event = 'input') => { const e = document.getElementById(id) as HTMLInputElement; e.value = value; e.dispatchEvent(new Event(event, { bubbles: true })); f.detectChanges(); };
  const setup = () => TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService,
    { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
  const sent = async (body: FormData) => JSON.parse(await (body.get('request') as Blob).text());

  const ask = () => {
    setup();
    const x = TestBed.createComponent(NeedAskComponent);
    f = x; http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    x.componentInstance.show([{ id: 'p1', label: 'CH-A' }]);
    f.detectChanges();
    http.expectOne('/api/site-requests/start?projectId=p1').flush(START);
    f.detectChanges();
  };
  const show = (d: NeedDetail) => {
    setup();
    const x = TestBed.createComponent(NeedPanelComponent);
    f = x; http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    x.componentInstance.show('r1');
    f.detectChanges();
    http.expectOne('/api/site-requests/r1').flush(d);
    f.detectChanges();
    http.match(r => r.url.startsWith('/api/history')).forEach(r => r.flush({ saves: [], hasMore: false }));
  };
  afterEach(() => f?.destroy());

  it('four touches: the drawing, the thing, how much, send; HYDRA says what it knows before', fakeAsync(() => {
    ask();
    press('Matériel');
    document.getElementById('need-what')!.click(); f.detectChanges();
    (document.querySelector('[role=option]') as HTMLElement).click(); f.detectChanges();
    set('need-count', '20');
    tick(300);
    const q = http.expectOne('/api/site-requests/answers');
    expect(q.request.body).toEqual({ projectId: 'p1', itemId: 'i1', quantity: 20, partyId: null });
    q.flush([{ code: 'HERE', tone: 'good', text: 'Au dépôt du chantier : 50 u.' }]);
    f.detectChanges();
    expect(text()).toContain('Au dépôt du chantier : 50 u.');
    press('Envoyer la demande');
    press('Envoyer la demande');
    http.expectOne(r => r.method === 'POST' && r.url === '/api/site-requests');      // a double press sends once
  }));

  it('the request carries the line of the list; the same id goes out again after a cut', async () => {
    ask();
    press('Engin');
    document.getElementById('need-what')!.click(); f.detectChanges();
    (document.querySelector('[role=option]') as HTMLElement).click(); f.detectChanges();
    press('Envoyer la demande');
    const one = http.expectOne('/api/site-requests'), first = await sent(one.request.body);
    expect(first).toEqual(jasmine.objectContaining({ projectId: 'p1', kind: 'MACHINE', what: null, resourceId: 'm1', itemId: null, quantity: 1, urgent: false }));
    one.flush(null, { status: 504, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('ce que vous avez écrit est gardé');
    press('Envoyer la demande');
    expect((await sent(http.expectOne('/api/site-requests').request.body)).id).toBe(first.id);
  });

  it('what is missing is said, and money is asked only by who holds a box', () => {
    ask();
    press('Autre chose');
    press('Envoyer la demande');
    expect(text()).toContain('avec un mot, une photo ou la voix');
    press('Argent');
    expect(text()).toContain('Vous ne tenez pas de caisse');
    press('Envoyer la demande');
    http.expectNone('/api/site-requests');
  });

  it('the storekeeper gives what his store holds; from another store he can send it to the chantier', () => {
    show(detail({ give: true, move: true, toBuy: true, say: true, refuse: true }));
    expect((document.getElementById('need-store') as HTMLSelectElement).value).withContext('the store that has enough').toBe('s2');
    set('need-store', 's1', 'change');
    set('need-give', '5');
    expect(text()).not.toContain('Envoyer au dépôt du chantier');
    press('Donner');
    const call = http.expectOne('/api/site-requests/r1/give');
    expect(call.request.body).toEqual(jasmine.objectContaining({ locationId: 's1', quantity: 5, itemId: null }));
    call.flush({ message: 'Le stock ne suffit plus.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(text()).toContain('Le stock ne suffit plus.');
  });

  it('who only reads sees where it is and no button; who decides says yes on the same page', () => {
    show(detail({}));
    expect(text()).toContain('Accepté, à préparer au dépôt : P-2.');
    for (const word of ['Donner', 'Refuser', 'Accepter', 'Préparer la commande']) expect(text()).not.toContain(word);
    f.destroy(); TestBed.resetTestingModule();
    show(detail({ decide: true }, { visa: { instanceId: 'x1', stepInstanceId: 's9', instead: false } }));
    press('Accepter');
    http.expectOne('/api/processes/x1/steps/s9/complete');
  });

  it('words, states and the page of an action', () => {
    expect(needTitle(ROW)).toBe('20 u Manchon 63');
    expect(needTitle({ quantity: 2, unit: null, what: 'Soudeur' })).toBe('2 × Soudeur');
    expect(needLook('SERVE').label).toBe('Acceptée');
    expect(needLook('ORDER_VISA').label).toBe('Commande à valider');
    expect(needLook('ORDERED').label).toBe('Commandé');
    for (const subjectType of ['SITE_REQUEST', 'SITE_NEED', 'NEED_WHY']) expect(actionTarget({ subjectType, stepInstanceId: 's', instanceId: 'i', subjectId: 'r1' }, () => true)).toEqual([['/besoins'], { demande: 'r1' }]);
  });
});
