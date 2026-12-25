import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { actionTarget } from '@app/core/services/my-actions.service';
import { sharedWaiting, takeShared } from '@app/core/shared-files';
import { VoiceNewComponent } from './voice-new.component';
import { VoicePanelComponent } from './voice-panel.component';
import { VoiceDetail, VoiceMay, VoiceRow, VoiceStart } from './voice.api';
import { localInput, saidIn, voiceLook, voiceState, whatCame } from './voice-words';

const START: VoiceStart = { listens: true, named: false, sites: [{ id: 'p1', label: 'CH-A' }, { id: 'p2', label: 'CH-B' }],
  senders: [{ kind: 'USER', id: 'u1', label: 'P-1', projectId: 'p2', projects: ['p1', 'p2'], partyId: null, party: null }, { kind: 'PARTY', id: 't1', label: 'ST-A', projectId: null, projects: ['p1'], partyId: null, party: null }] };
const ROW: VoiceRow = { id: 'm1', projectId: 'p1', projectName: 'CH-A', source: 'WHATSAPP', sender: 'P-1', partyId: null, kind: 'MATERIAL', urgent: true, state: 'OPEN', late: false, note: null, sound: 's1', sounds: 1, photos: 0,
  saidAt: '2026-01-20T13:32:00Z', saidHow: 'FILE', receivedAt: '2026-01-20T14:00:00Z', addedBy: 'P-2', where: 'Envoyé, pas encore écouté.', became: null, mine: false, taken: false, coming: false, clock: false };
const MAY: VoiceMay = { work: true, need: true, problem: true, reply: false, reopen: false, holder: null, listens: true, gerant: false };
const detail = (may: Partial<VoiceMay> = {}, row: Partial<VoiceRow> = {}, o: Partial<VoiceDetail> = {}): VoiceDetail => ({ row: { ...ROW, ...row }, senderId: 'u1', given: null, links: [], may: { ...MAY, ...may },
  heardBy: null, heardAt: null, endedBy: null, endedAt: null, parts: [{ id: 's1', way: 'IN', words: null, type: 'audio/ogg', by: 'P-2', at: ROW.receivedAt, hidden: null }], ...o });

describe('« À écouter » (T176)', () => {
  let f: ComponentFixture<unknown>, http: HttpTestingController;
  const text = () => (document.body.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const button = (label: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label);
  const press = (label: string) => { button(label)!.click(); f.detectChanges(); };
  const set = (id: string, value: string, event = 'input') => { const e = document.getElementById(id) as HTMLInputElement; e.value = value; e.dispatchEvent(new Event(event, { bubbles: true })); f.detectChanges(); };
  const make = <T>(type: new () => T): T => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { can: () => true, me: () => null } }] });
    const x = TestBed.createComponent(type);
    f = x; http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    return x.componentInstance;
  };
  const show = (d: VoiceDetail) => { const c = make(VoicePanelComponent); (f as ComponentFixture<VoicePanelComponent>).componentRef.setInput('start', START); c.show('m1'); f.detectChanges(); read(d); return c; };
  const read = (d: VoiceDetail) => { http.expectOne('/api/voices/m1').flush(d); f.detectChanges(); };
  const sent = async (body: FormData) => JSON.parse(await (body.get('message') as Blob).text());
  afterEach(() => f?.destroy());

  it('reads when a WhatsApp file was said in its name, and never invents the hour', () => {
    const at = (n: string) => { const s = saidIn(n); return s && [localInput(s.at), s.hour]; };
    expect(at('WhatsApp Audio 2026-01-20 at 14.32.11.ogg')).toEqual(['2026-01-20T14:32', true]);
    expect(at('WhatsApp Ptt 2026-01-20 à 2.05.09 PM.ogg')).toEqual(['2026-01-20T14:05', true]);
    expect(at('WhatsApp Audio 2026-01-20 at 12.05.09 AM.ogg')).toEqual(['2026-01-20T00:05', true]);
    expect(at('PTT-20260120-WA0003.opus')).toEqual(['2026-01-20T12:00', false]);
    for (const n of ['voix.opus', 'WhatsApp Audio 2026-02-31 at 14.32.11.ogg', 'PTT-20261320-WA0003.opus']) expect(at(n)).withContext(n).toBeNull();
  });

  it('a finished message is reopened: 100 typed for 10 is made again from the same voice (T182)', () => {
    show(detail({ work: false, need: false, problem: false, reopen: true }, { state: 'DONE', where: 'La demande a été retirée.' }));
    press('Rouvrir');
    http.expectOne(r => r.method === 'POST' && r.url === '/api/voices/m1/reopen').flush(null);
    read(detail());
    expect(button('Rouvrir')).toBeUndefined();
    expect(button('Créer une demande')).toBeDefined();
  });

  it('« Message privé »: two presses, and the line stays without the sound (T186)', () => {
    show(detail());
    expect(document.querySelector('audio')!.getAttribute('preload')).withContext('who heard is written when it is played, never when the page opens').toBe('none');
    press('Message privé');
    press('C\'est privé');
    const r = http.expectOne('/api/voices/m1/parts/s1/hide');
    expect(r.request.body).toEqual({ text: 'C\'est privé' });
    r.flush(null);
    const hidden = { by: 'P-3', at: ROW.receivedAt, why: 'C\'est privé', erased: false }, part = { id: 's1', way: 'IN' as const, words: null, type: 'audio/ogg', by: 'P-2', at: ROW.receivedAt };
    read(detail({}, {}, { parts: [{ ...part, hidden }] }));
    expect(document.querySelector('audio')).toBeNull();
    expect(text()).toContain('Message privé, masqué par P-3');
    expect(button('Remettre')).withContext('the gérant only').toBeUndefined();
  });

  it('a damaged file is said in the words of the server, not as a fault of the phone (T186)', () => {
    show(detail());
    document.querySelector('audio')!.dispatchEvent(new Event('error'));
    http.expectOne('/api/voices/m1/parts/s1').flush({ code: 'SOUND_UNREADABLE', message: 'Son fichier est perdu.' }, { status: 409, statusText: 'Conflict' });
    f.detectChanges();
    expect(text()).toContain('Son fichier est perdu.');
  });

  it('a sound deleted by the delay says so, and offers nothing (T186)', () => {
    show(detail({ gerant: true }, {}, { parts: [{ id: 's1', way: 'IN', words: null, type: 'audio/ogg', by: 'P-2', at: ROW.receivedAt, hidden: { by: null, at: ROW.receivedAt, why: null, erased: true } }] }));
    expect(text()).toContain('Son supprimé par le délai de l\'entreprise');
    expect([button('Remettre'), button('Supprimer pour toujours'), button('Message privé')]).toEqual([undefined, undefined, undefined]);
    expect(button('Qui a écouté ?')).toBeDefined();
  });

  it('says in one line what came', () => {
    expect(whatCame({ sounds: 1, photos: 2, note: 'il manque les vannes', source: 'SAID' })).toBe('Voix, 2 photos · « il manque les vannes »');
    expect(whatCame({ sounds: 0, photos: 0, note: 'camion demain', source: 'CALL' })).toBe('Appel · « camion demain »');
    expect([voiceLook('LATE').label, voiceLook('OPEN').label]).toEqual(['En retard', 'À écouter']);
    expect([voiceState({ ...ROW, where: 'Écouté par P-2.' }), voiceState(ROW), voiceState({ ...ROW, late: true })]).toEqual(['HEARD', 'OPEN', 'LATE']);
  });

  it('a WhatsApp file: who, and HYDRA proposes the chantier and the hour', async () => {
    make(VoiceNewComponent).show('WHATSAPP', START, '', { files: [new File(['OggS'], 'WhatsApp Audio 2026-01-20 at 14.32.11.ogg')], text: '' });
    f.detectChanges();
    press('Ajouter');
    expect(text()).toContain('Dites qui a parlé.');
    document.getElementById('voice-who')!.click(); f.detectChanges();
    (document.querySelector('[role=option]') as HTMLElement).click(); f.detectChanges();
    press('Ajouter');
    const r = http.expectOne('/api/voices'), m = await sent(r.request.body);
    expect(m).toEqual(jasmine.objectContaining({ source: 'WHATSAPP', senderId: 'u1', partyId: null, senderName: null, projectId: 'p2', saidHow: 'FILE', saidAt: new Date(2026, 0, 20, 14, 32).toISOString() }));
    expect((r.request.body as FormData).getAll('files').length).toBe(1);
    // After a cut the same message leaves again: the server keeps one.
    r.error(new ProgressEvent('error')); f.detectChanges();
    expect(text()).toContain('Pas envoyé.');
    press('Ajouter');
    expect((await sent(http.expectOne('/api/voices').request.body)).id).toBe(m.id);
  });

  it('a subcontractor speaks only for the chantiers of his contracts', () => {
    make(VoiceNewComponent).show('CALL', START, 'p2');
    f.detectChanges();
    document.getElementById('voice-who')!.click(); f.detectChanges();
    (document.querySelectorAll('[role=option]')[1] as HTMLElement).click(); f.detectChanges();
    expect(document.getElementById('voice-site')).withContext('one chantier: nothing to choose').toBeNull();
    press('Enregistrer l\'appel');
    expect(text()).toContain('Écrivez en une ligne ce que la personne demande.');
  });

  it('a request is made with the chantier, the kind and the urgency of the message', () => {
    show(detail());
    press('Créer une demande');
    http.expectOne('/api/site-requests/start?projectId=p1').flush({ items: [], machines: [], trades: [], articles: [], teams: [], boxes: [] }); f.detectChanges();
    expect(text()).withContext('no money through a voice').not.toContain('Argent');
    set('need-what', 'Vanne DN100'); set('need-count', '3');
    press('Créer la demande');
    const r = http.expectOne(x => x.url === '/api/voices/m1/needs');
    expect(r.request.params.get('finish')).toBe('true');
    expect(r.request.body).toEqual(jasmine.objectContaining({ projectId: 'p1', kind: 'MATERIAL', what: 'Vanne DN100', quantity: 3, urgent: true }));
  });

  it('several things in one voice: the first record does not end it, « C\'est tout » does', () => {
    show(detail({}, { kind: 'PROBLEM' }));
    (document.querySelector('.todo .box input') as HTMLInputElement).click(); f.detectChanges();
    press('Créer un problème');
    http.expectOne('/api/tickets/catalog').flush([{ code: 'PROBLEME', label: '', icon: '', colour: '', categories: [{ code: 'PANNE', label: 'Panne d\'engin' }], statuses: [] }]); f.detectChanges();
    press('Panne d\'engin'); press('Créer le problème');
    const r = http.expectOne(x => x.url === '/api/voices/m1/problems');
    expect([r.request.params.get('finish'), r.request.body.category]).toEqual(['false', 'PANNE']);
    r.flush(null); f.detectChanges();
    read(detail({}, {}, { links: [{ id: 'k1', kind: 'PROBLEM', title: 'Panne d\'engin', state: 'Ouvert', known: false, opens: true }] }));
    press('C\'est tout');
    http.expectOne('/api/voices/m1/finish');
  });

  it('one press on the line plays it, and playing takes it in hand', async () => {
    const play = spyOn(HTMLMediaElement.prototype, 'play').and.callFake(function (this: HTMLMediaElement) { expect(this.getAttribute('src')).withContext('the address first').toBe('/api/voices/m1/parts/s1'); return Promise.resolve(); });
    make(VoicePanelComponent).show('m1', true);
    f.detectChanges(); read(detail()); await f.whenStable();
    expect(play).toHaveBeenCalledTimes(1);
    document.querySelector('audio')!.dispatchEvent(new Event('play'));
    http.expectOne(x => x.url === '/api/voices/m1/take').flush(null);
    read(detail({}, { where: 'Écouté par P-2.' }, { heardAt: ROW.receivedAt }));
    expect(text()).toContain('Écouté par P-2.');
  });

  it('somebody else has it: nothing to press but « Le prendre à sa place »', () => {
    show(detail({ holder: 'P-3' }));
    expect(text()).toContain('P-3 s\'occupe déjà de ce message.');
    expect(button('Créer une demande')).toBeUndefined();
    press('Le prendre à sa place');
    expect(http.expectOne(x => x.url === '/api/voices/m1/take').request.params.get('instead')).toBe('true');
  });

  it('who spoke sees where it is, and answers a question; nothing to make', () => {
    show(detail({ work: false, need: false, problem: false, reply: true, holder: 'P-3' }, { source: 'SAID', state: 'ASKED', where: 'Une question attend la réponse de P-1.', mine: true }));
    expect(text()).toContain('On vous demande une précision');
    expect(button('Créer une demande')).toBeUndefined();
    press('Répondre');
    set('voice-say', 'DN100');
    press('Envoyer la réponse');
    http.expectOne('/api/voices/m1/reply');
  });

  it('a line of « À faire » opens the message', () => {
    for (const subjectType of ['VOICE', 'VOICE_REPLY']) expect(actionTarget({ subjectType, stepInstanceId: 's', instanceId: 'i', subjectId: 'm1' }, () => true)).toEqual([['/a-ecouter'], { message: 'm1' }]);
  });

  it('what WhatsApp shared waits in the browser, is read once, and one day at most', async () => {
    const box = await caches.open('hydra-share'), kept = (at: number, h = {}) => ({ headers: { 'X-Kept': String(at), ...h } });
    await box.put('/a-ecouter/partage/0', new Response('OggS', kept(Date.now(), { 'X-Name': encodeURIComponent('voix é.opus'), 'Content-Type': 'audio/ogg' })));
    await box.put('/a-ecouter/partage/1', new Response('old', kept(Date.now() - 25 * 3600_000)));
    await box.put('/a-ecouter/partage/text', new Response('bonjour', kept(Date.now())));
    expect(await sharedWaiting()).toBeTrue();
    const s = await takeShared();
    expect([s.files.map(x => x.name), s.text]).toEqual([['voix é.opus'], 'bonjour']);
    expect(await sharedWaiting()).toBeFalse();
  });
});
