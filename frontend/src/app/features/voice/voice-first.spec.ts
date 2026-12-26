import { provideZoneChangeDetection } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { TrialComponent } from '@app/features/trial/trial.component';
import { TroublesComponent } from '@app/features/trial/troubles.component';
import { VoiceKeepComponent } from './voice-keep.component';
import { VoiceOriginComponent } from './voice-origin.component';
import { VoiceNewComponent } from './voice-new.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';
import { VoicesComponent } from './voices.component';

describe('« Dire » is the main door (T197)', () => {
  let http: HttpTestingController, f: ComponentFixture<unknown>;
  const make = <T>(type: new () => T, can: (p: string) => boolean = () => true): ComponentFixture<T> => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AuthService, useValue: { can, me: () => null } }] });
    const x = TestBed.createComponent(type);
    f = x; http = TestBed.inject(HttpTestingController);
    return x;
  };
  const page = () => f.nativeElement as HTMLElement;
  const text = () => (page().textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');
  const button = (label: string) => Array.from(page().querySelectorAll('button')).find(b => b.textContent!.trim() === label);
  afterEach(() => f?.destroy());

  for (const [who, can] of [['who listens', () => true], ['who only speaks', (p: string) => p === PERM.FIELD_CREATE]] as [string, (p: string) => boolean][]) {
    it('one main button, « Dire », for ' + who, () => {
      make(VoicesComponent, can); f.detectChanges();
      const main = Array.from(page().querySelectorAll('hydra-page button.main, hydra-page button[class*="main"]')).map(b => b.textContent!.trim());
      expect(main).toEqual(['Dire']);
      expect([!!button('Ajouter une voix WhatsApp'), !!button('Noter un appel')]).toEqual([true, true]);
    });
  }

  it('closing while somebody speaks asks first, and a new form begins without the old recording', () => {
    const x = make(VoiceNewComponent), start = { sites: [{ id: 'p1', label: 'PRJ-A' }], senders: [], listens: false, named: true };
    x.componentInstance.show('SAID', start); f.detectChanges();
    const recorder = () => x.debugElement.query(By.directive(VoiceRecorderComponent));
    recorder().componentInstance.recording.emit(true); f.detectChanges();
    button('Fermer')!.click(); f.detectChanges();
    expect(text()).toContain('Ce que vous avez écrit ou dit sera perdu');
    button('Fermer sans enregistrer')!.click(); f.detectChanges();
    expect(recorder()).withContext('the microphone stops with the form').toBeNull();
    x.componentInstance.show('SAID', start); f.detectChanges();
    button('Fermer')!.click(); f.detectChanges();
    expect(page().querySelector('dialog[open]')).withContext('nothing said: it closes at once').toBeNull();
  });

  it('sounds that cannot go to a file: said once, nothing is lost, « J\'ai compris »', () => {
    make(VoiceKeepComponent); f.detectChanges();
    const keep = { months: null, from: null, sounds: 12, asked: null, old: 0, stuck: { count: 2, since: '2026-01-05', seen: false } };
    http.expectOne('/api/voices/keep').flush(keep); f.detectChanges();
    expect(text()).toContain('2 voix ne vont pas dans le stockage');
    expect(text()).toContain('Depuis le 05/01/2026. Rien n\'est perdu');
    button('J\'ai compris')!.click();
    http.expectOne(r => r.method === 'POST' && r.url === '/api/voices/keep/stuck-seen').flush({ ...keep, stuck: { ...keep.stuck, seen: true } }); f.detectChanges();
    expect(button('J\'ai compris')).toBeUndefined();
    expect(text()).withContext('the page still says it, « Accueil » does not').toContain('2 voix ne vont pas');
  });

  it('a deleted sound says « Son supprimé », without a button that fails', () => {
    const x = make(VoiceOriginComponent); x.componentRef.setInput('target', 'n1'); f.detectChanges();
    http.expectOne('/api/voices/of/n1').flush([{ id: 'm1', sender: 'P-2', sound: null, erased: true, saidAt: '2026-01-05T08:00:00Z' }]); f.detectChanges();
    expect(text()).toContain('Son supprimé');
    expect(page().querySelector('audio')).toBeNull();
  });

  it('the same for « Les soucis »', () => {
    make(TroublesComponent); f.detectChanges();
    http.expectOne(r => r.url === '/api/troubles').flush({ items: [{ id: 't1', page: '/fiches', pageName: null, width: 390, front: null, server: 'V176', words: null, voice: false, voiceErased: true, by: 'P-2',
      at: '2026-01-05T08:00:00Z', kind: null, answer: null, doneAt: null }], total: 1, page: 0, size: 20, open: 1 }); f.detectChanges();
    expect(text()).toContain('Son supprimé, après le délai');
    expect(page().querySelector('audio')).toBeNull();
  });

  it('« L\'essai » counts by door, also zero, without a mark', () => {
    make(TrialComponent); f.detectChanges();
    http.match(() => true).forEach(r => r.flush(r.request.url.includes('trial') ? null : [{ id: 'p1', name: 'PRJ-A' }])); f.detectChanges();
    http.expectOne(r => r.url === '/api/trial').flush({ from: '2026-01-01', to: '2026-01-14', measures: [], doors: { said: 7, whatsapp: 0, calls: 2 }, twice: [], limits: {} }); f.detectChanges();
    const doors = page().querySelector('.doors')!;
    expect(Array.from(doors.querySelectorAll('div')).map(d => d.textContent!.trim().replace(/\s+/g, ' '))).toEqual(['Avec « Dire »7', 'Par WhatsApp0', 'Appels notés2']);
    expect(doors.querySelector('hydra-status')).toBeNull();
  });
});
