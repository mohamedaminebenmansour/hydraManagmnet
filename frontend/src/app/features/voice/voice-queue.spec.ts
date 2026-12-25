import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { VoiceNewComponent } from './voice-new.component';
import { VoicePanelComponent } from './voice-panel.component';
import { nextToHear, toHear, voiceKey, whatsAppLink, whatsAppNumber } from './voice-queue';
import { VoiceDetail, VoiceHelp, VoiceMay, VoiceRow, VoiceStart } from './voice.api';

const START: VoiceStart = { listens: true, named: true, sites: [{ id: 'p1', label: 'CH-A' }, { id: 'p2', label: 'CH-B' }], senders: [
  { kind: 'PARTY', id: 't1', label: 'ST-A', projectId: null, projects: ['p1'], partyId: null, party: null }, { kind: 'NAME', id: null, label: 'Le chef', projectId: 'p1', projects: ['p1'], partyId: 't1', party: 'ST-A' }] };
const line = (id: string, o: Partial<VoiceRow> = {}): VoiceRow => ({ id, projectId: 'p1', projectName: 'CH-A', source: 'WHATSAPP', sender: 'Le chef (ST-A)', partyId: 't1', kind: null, urgent: false, state: 'OPEN', late: false, note: 'mot ' + id,
  sound: 's' + id, sounds: 1, photos: 0, saidAt: '2026-01-20T13:32:00Z', saidHow: 'FILE', receivedAt: '2026-01-20T14:00:00Z', addedBy: 'P-2', where: 'Envoyé, pas encore écouté.', became: null, mine: false, taken: false, coming: false, clock: false, ...o });
const MAY: VoiceMay = { work: true, need: true, problem: true, reply: false, reopen: false, holder: null, listens: true, gerant: false }, OVER: VoiceMay = { ...MAY, work: false, need: false, problem: false, reopen: true };
const detail = (row: VoiceRow, may: VoiceMay = MAY, o: Partial<VoiceDetail> = {}): VoiceDetail => ({ row, senderId: null, given: null, links: [], may, heardBy: null, heardAt: null, endedBy: null, endedAt: null,
  parts: [{ id: row.sound!, way: 'IN', words: null, type: 'audio/ogg', by: 'P-2', at: row.receivedAt, hidden: null }], ...o });
const HELP: VoiceHelp = { people: [{ id: 'u2', name: 'P-3' }], phone: '21620123456', againDays: 7, maybe: [{ id: 'r1', title: '6 u Coude DN 110', state: 'SERVE', askedAt: '2026-01-19T08:00:00Z' }],
  asked: [{ kind: 'MATERIAL', what: 'Coude DN 110', itemId: 'i1', resourceId: null, quantity: 6, unit: 'u' }] };

describe('Ten voices in ten minutes (T185)', () => {
  let f: ComponentFixture<unknown>, http: HttpTestingController;
  const text = () => (document.body.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const button = (label: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label);
  const press = (label: string) => { button(label)!.click(); f.detectChanges(); };
  const write = (id: string, value: string, event = 'input') => { const e = document.getElementById(id) as HTMLInputElement; e.value = value; e.dispatchEvent(new Event(event, { bubbles: true })); f.detectChanges(); };
  const make = <T>(type: new () => T): ComponentFixture<T> => {
    localStorage.removeItem('hydra.ecouter.suivant');
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    const x = TestBed.createComponent(type);
    f = x; http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    return x;
  };
  const open = (id: string, list: VoiceRow[]) => { const p = make(VoicePanelComponent); p.componentRef.setInput('list', list); p.componentInstance.show(id); p.componentRef.setInput('start', START); f.detectChanges(); read(detail(list.find(r => r.id === id)!)); return p; };
  const read = (d: VoiceDetail, h: VoiceHelp | null = HELP) => {
    http.expectOne(`/api/voices/${d.row.id}`).flush(d); f.detectChanges();
    if (h && d.may.work && !d.may.holder) { http.expectOne(`/api/voices/${d.row.id}/help`).flush(h); f.detectChanges(); }
  };
  const key = (code: string, on: EventTarget = document.activeElement ?? document.body, more: KeyboardEventInit = {}) => { on.dispatchEvent(new KeyboardEvent('keydown', { code, bubbles: true, cancelable: true, ...more })); f.detectChanges(); };
  afterEach(() => { f?.destroy(); localStorage.removeItem('hydra.ecouter.suivant'); });

  it('the next one: the order of the list, never what somebody else has, then what was passed over', () => {
    const list = [line('1'), line('2', { taken: true }), line('3'), line('4', { state: 'ASKED' }), line('5')];
    expect(toHear(list, '1')).toEqual(['3', '5']);
    expect([nextToHear(list, '1'), nextToHear(list, '3'), nextToHear(list, '5')]).toEqual(['3', '5', '1']);
    expect(nextToHear([line('1'), line('2', { taken: true })], '1')).toBeNull();
    // The voice is still on a phone without network: there is nothing to hear yet.
    expect(toHear([line('1', { coming: true, sounds: 0 }), line('2', { coming: true, sounds: 1 })])).toEqual(['2']);
    expect(nextToHear(list, 'gone')).toBe('1');
  });

  it('the keys are read by their place: « & » of a French keyboard is 1', () => {
    const on = (html: string, code: string, more: KeyboardEventInit = {}) => { const box = document.createElement('div'); box.innerHTML = html; const e = new KeyboardEvent('keydown', { code, key: '&', ...more }); box.firstElementChild!.dispatchEvent(e); return voiceKey(e); };
    expect([on('<p></p>', 'Digit1'), on('<button></button>', 'Numpad4'), on('<p></p>', 'Space'), on('<p></p>', 'Digit5')]).toEqual([1, 4, 'play', null]);
    for (const html of ['<input>', '<textarea></textarea>', '<select></select>']) expect([on(html, 'Digit1'), on(html, 'Space')]).withContext(html).toEqual([null, null]);
    expect(on('<button></button>', 'Space')).withContext('the space bar presses the button that has the keyboard').toBeNull();
    expect(on('<p></p>', 'Digit1', { ctrlKey: true })).toBeNull();
  });

  it('a number for WhatsApp, written as people write it', () => {
    expect(['20 123 456', '+216 20.123.456', '0033 6 12 34 56 78', '21620123456', ' '].map(whatsAppNumber)).toEqual(['21620123456', '21620123456', '33612345678', '21620123456', '']);
    expect(['0612345678', 'vingt', '2012345', '+20'].map(whatsAppNumber)).toEqual([null, null, null, null]);
    expect(whatsAppLink('', 'Demain à 7 h & pas avant')).toBe('https://wa.me/?text=Demain%20%C3%A0%207%20h%20%26%20pas%20avant');
  });

  it('finished, the next one opens and does not play alone; the last one says so', () => {
    const play = spyOn(HTMLMediaElement.prototype, 'play').and.resolveTo();
    const p = open('1', [line('1'), line('2')]);
    press('Répondre'); write('voice-say', 'Demain à 7 h'); press('C\'est déjà dit');
    http.expectOne('/api/voices/1/answer').flush(null); f.detectChanges();
    http.expectOne('/api/voices/1').flush(detail(line('1', { state: 'ANSWERED' }), OVER)); f.detectChanges();
    read(detail(line('2')));
    expect(play).not.toHaveBeenCalled();
    p.componentRef.setInput('list', [line('2')]);
    press('Répondre'); write('voice-say', 'Oui'); press('C\'est déjà dit');
    http.expectOne('/api/voices/2/answer').flush(null); f.detectChanges();
    read(detail(line('2', { state: 'ANSWERED', where: 'Répondu par P-1.' }), OVER));
    expect(text()).toMatch(/Plus rien à écouter\. ?2 messages traités\./);
    press('Précédent');
    read(detail(line('1', { state: 'ANSWERED' }), OVER));
  });

  it('« Ouvrir le suivant tout seul » can be stopped; « Suivant » stays', () => {
    open('1', [line('1'), line('2')]);
    (Array.from(document.querySelectorAll('.chain input'))[0] as HTMLInputElement).click(); f.detectChanges();
    press('Répondre'); write('voice-say', 'Oui'); press('C\'est déjà dit');
    http.expectOne('/api/voices/1/answer').flush(null); f.detectChanges();
    read(detail(line('1', { state: 'ANSWERED', where: 'Répondu par P-1.' }), OVER));
    expect(text()).toContain('Répondu par P-1.');
    press('Suivant (1)');
    read(detail(line('2')));
  });

  it('space plays, 1 to 4 press the big buttons, and nothing while writing', async () => {
    const play = spyOn(HTMLMediaElement.prototype, 'play').and.resolveTo();
    open('1', [line('1')]);
    await f.whenStable();
    expect(document.activeElement?.classList).withContext('the keyboard is in the message, not on « Fermer »').toContain('all');
    key('Space');
    expect(play).toHaveBeenCalledTimes(1);
    key('Digit3');
    const field = document.getElementById('voice-say')!;
    key('Digit4', field);
    expect(document.getElementById('voice-say')).not.toBeNull();
    press('Annuler');
    key('Digit2', document.body);
    http.expectOne('/api/tickets/catalog');
  });

  it('« Confier à… » with a word; the person who gets it reads it', () => {
    open('1', [line('1')]);
    press('Confier à…'); write('voice-give', 'u2', 'change'); write('voice-word', 'Tu connais ce regard'); press('Confier');
    expect(http.expectOne('/api/voices/1/give').request.body).toEqual({ personId: 'u2', word: 'Tu connais ce regard' });
    f.destroy(); TestBed.resetTestingModule();
    const p = make(VoicePanelComponent); p.componentInstance.show('1'); f.detectChanges();
    read(detail(line('1'), MAY, { given: { by: 'P-1', at: '2026-01-20T15:00:00Z', word: 'Tu connais ce regard', mine: true } }));
    expect(text()).toContain('Confié à vous par P-1');
    expect(text()).toContain('« Tu connais ce regard »');
  });

  it('« C\'est la même » joins and makes nothing', () => {
    open('1', [line('1')]);
    expect(text()).toContain('Peut-être déjà demandé');
    press('C\'est la même');
    expect(http.expectOne(r => r.url === '/api/voices/1/join').request.body).toEqual({ id: 'r1' });
  });

  it('what he asked before: one press writes the thing and the unit, never the quantity', () => {
    open('1', [line('1')]);
    press('Créer une demande');
    http.expectOne('/api/site-requests/start?projectId=p1').flush({ items: [{ id: 'i1', label: 'Coude DN 110', unit: 'u' }], machines: [], trades: [], articles: [], teams: [{ id: 't1', label: 'ST-A' }], boxes: [] }); f.detectChanges();
    (document.querySelector('.before button') as HTMLButtonElement).click(); f.detectChanges();
    expect((document.getElementById('need-count') as HTMLInputElement).value).toBe('');
    press('Créer la demande');
    expect(text()).toContain('Écrivez combien il en faut.');
    write('need-count', '4'); press('Créer la demande');
    expect(http.expectOne(r => r.url === '/api/voices/1/needs').request.body).toEqual(jasmine.objectContaining({ kind: 'MATERIAL', itemId: 'i1', quantity: 4, partyId: 't1' }));
  });

  it('« Répondre sur WhatsApp »: WhatsApp opens with the text, HYDRA keeps it; a false number is refused before', () => {
    const w = spyOn(window, 'open').and.returnValue(null);
    open('1', [line('1')]);
    press('Répondre'); write('voice-say', 'Demain à 7 h');
    write('voice-phone', '2012');
    expect(button('Répondre sur WhatsApp')!.disabled).toBeTrue();
    write('voice-phone', '20 999 111'); press('Répondre sur WhatsApp');
    expect(w).toHaveBeenCalledOnceWith('https://wa.me/21620999111?text=Demain%20%C3%A0%207%20h', '_blank', 'noopener');
    const phone = http.expectOne('/api/voices/1/phone');
    expect(phone.request.body).toEqual({ phone: '21620999111' });
    phone.flush(null);
    http.expectOne('/api/voices/1/answer');
  });

  it('« Le chef » of ST-A, met once: proposed with his team and his chantier; a new name can have a team', async () => {
    const sent = async () => JSON.parse(await ((http.expectOne('/api/voices').request.body as FormData).get('message') as Blob).text());
    make(VoiceNewComponent).componentInstance.show('CALL', START, 'p2'); f.detectChanges();
    document.getElementById('voice-who')!.click(); f.detectChanges();
    (document.querySelectorAll('[role=option]')[1] as HTMLElement).click(); f.detectChanges();
    write('voice-note', '6 coudes'); press('Enregistrer l\'appel');
    expect(await sent()).toEqual(jasmine.objectContaining({ partyId: 't1', senderName: 'Le chef', projectId: 'p1' }));
  });

  it('the wrong person is corrected', () => {
    open('1', [line('1', { sender: 'Un voisin', partyId: null })]);
    press('Corriger');
    document.getElementById('voice-by')!.click(); f.detectChanges();
    (document.querySelectorAll('[role=option]')[1] as HTMLElement).click(); f.detectChanges();
    press('Enregistrer');
    expect(http.expectOne('/api/voices/1/correct').request.body.who).toEqual({ senderId: null, partyId: 't1', senderName: 'Le chef' });
  });
});
