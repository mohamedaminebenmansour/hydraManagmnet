import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Letter, LetterOptions } from './letter.api';
import { LetterFormComponent } from './letter-form.component';
import { LetterPanelComponent } from './letter-panel.component';
import { STATES, holes, letterNext, stateOf, typedDays } from './letter-words';

const letter = (o: Partial<Letter> = {}): Letter => ({ id: 'l1', projectId: 'p', projectName: 'PRJ-A', direction: 'OUT', number: 'COU-2026-0001', datedOn: '2026-12-01', partyId: null, partyName: 'MO-A', partyAddress: null,
  subject: 'Demande d\'arrêt', body: 'Texte', theirRef: null, channel: 'HAND', receivedOn: null, answerDays: 10, replyToId: null, replyTo: null, replies: null, stopId: null, orderId: null, claimId: null, link: null, closeNote: null,
  state: 'TO_PROVE', proven: false, due: '2026-12-04', late: false, files: [], by: 'Bureau', cancelReason: null, version: 1, canWrite: true,
  lang: 'FR', sentOn: null, aboutKind: null, aboutId: null, aboutMarketId: null, ...o });
const options: LetterOptions = { projects: [{ id: 'p', label: 'PRJ-A' }], models: [{ id: 'm1', code: 'STOP', label: 'Demande d\'arrêt', subject: 's', body: 'b', answerDays: 10, active: true, subjectAr: null, bodyAr: null }],
  settings: { prefix: 'COU', inPrefix: 'ARR', numberStyle: 'PREFIX_YEAR', stampDays: 3, answerDays: 15, signatory: 'Le Gérant', next: 1, example: 'COU-2026-0001', version: 0, remindDays: 7, silentDays: 7, remindLang: 'FR' } };
const flat = (s: string | null) => (s ?? '').replace(/\s+/g, ' ').trim();

describe('Courriers: words (T95)', () => {
  it('says the next step of each state', () => {
    expect(letterNext(letter())).toContain('avant le 04/12/2026. Sans cachet, rien n\'est prouvé.');
    expect(letterNext(letter({ state: 'WAITING', receivedOn: '2026-12-02', due: '2026-12-12', late: true }))).toContain('réponse attendue le 12/12/2026 : relancez');
    expect(letterNext(letter({ direction: 'IN', state: 'TO_ANSWER', due: '2026-12-08' }))).toBe('À répondre avant le 08/12/2026.');
    expect(letterNext(letter({ state: 'DONE', replies: 'ARR-2026-0002' }))).toBe('Réponse : ARR-2026-0002.');
    expect(letterNext(letter({ cancelReason: 'Doublon' }))).toContain('Son numéro reste dans le registre');
    expect(stateOf(letter({ cancelReason: 'Doublon' })).label).toBe('Annulé');
    for (const s of Object.values(STATES)) expect(s.icon).toMatch(/^pi-/);
  });

  it('reads the days and counts the holes', () => {
    expect([typedDays('15'), typedDays('')]).toEqual([15, null]);
    for (const wrong of ['-1', '366', 'abc', '1,5']) expect(typedDays(wrong)).withContext(wrong).toBeNaN();
    expect(holes('Le [à compléter : lieu] et [à compléter : ordre] [autre]')).toBe(2);
  });
});

describe('Courriers: screens (T95)', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });

  function buttons(l: Letter): string[] {
    const f = TestBed.createComponent(LetterPanelComponent);
    f.componentInstance.show(l);
    f.detectChanges();
    return [...f.nativeElement.querySelectorAll('.acts hydra-button')].map((b: Element) => flat(b.textContent));
  }

  it('offers one next step for each state, and nothing to who only reads', () => {
    expect(buttons(letter({ state: 'DRAFT', number: null }))[0]).toBe('Donner le numéro');
    expect(buttons(letter())[0]).toBe('Copie avec cachet');
    expect(buttons(letter())).not.toContain('Modifier');
    expect(buttons(letter({ state: 'WAITING' }))[0]).toBe('Enregistrer leur réponse');
    expect(buttons(letter({ state: 'TO_ANSWER', direction: 'IN' }))[0]).toBe('Répondre');
    expect(buttons(letter({ canWrite: false }))).toEqual([]);
    expect(buttons(letter({ cancelReason: 'Doublon' }))).toEqual([]);
  });

  it('a letter asked for a stop is filled by the server, and keeps the stop when it is saved', () => {
    const f = TestBed.createComponent(LetterFormComponent);
    f.componentInstance.show(options, null, null, { code: 'STOP', stopId: 's1' });
    const ask = http.expectOne('/api/letters/prepare');
    expect(ask.request.body).toEqual(jasmine.objectContaining({ modelId: 'm1', stopId: 's1' }));
    ask.flush({ modelId: 'm1', projectId: 'p', partyId: 'c', partyName: 'MO-A', partyAddress: null, subject: 'Arrêt', body: 'Lieu : [à compléter : lieu]', answerDays: 10, stopId: 's1', orderId: null, claimId: null, replyToId: null, warning: 'Aucune preuve jointe' });
    f.detectChanges();
    expect(flat(f.nativeElement.querySelector('.warn').textContent)).toContain('Aucune preuve jointe.');
    expect(f.nativeElement.querySelector('textarea').value).toContain('[à compléter : lieu]');
    expect(flat(f.nativeElement.textContent)).toContain('1 endroit à compléter');
    [...f.nativeElement.querySelectorAll('button')].find((b: HTMLButtonElement) => flat(b.textContent) === 'Enregistrer le brouillon').click();
    const sent = http.expectOne('/api/letters').request.body as FormData;
    return (sent.get('letter') as Blob).text().then(t => expect(JSON.parse(t)).toEqual(jasmine.objectContaining({ stopId: 's1', partyName: 'MO-A', answerDays: 10, direction: 'OUT', receivedOn: null })));
  });

  it('a letter received needs its date of arrival after its own date', () => {
    const f = TestBed.createComponent(LetterFormComponent);
    f.componentInstance.show(options, null, null, null, 'IN');
    f.detectChanges();
    [...f.nativeElement.querySelectorAll('button')].find((b: HTMLButtonElement) => flat(b.textContent) === 'Enregistrer au registre').click();
    f.detectChanges();
    http.expectNone('/api/letters');
    expect(flat(f.nativeElement.textContent)).toContain('Indiquez le nom.');
  });
});
