import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { count, moment, size, until } from '@app/shared/hour-words';
import { SupportAccessComponent } from './support-access.component';
import { TakeoutComponent } from './takeout.component';

const flat = (e: Element) => (e.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');

describe('Mes données, et le support (T201)', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] }));

  it('says a moment and a size as a person does', () => {
    const now = new Date('2026-12-26T13:20:00Z');
    expect(until('2026-12-26T17:20:00Z', now)).toBe('18:20');
    expect(until('2026-12-27T13:20:00Z', now)).toBe('demain, dimanche 27 décembre, 14:20');
    expect(moment('2026-12-25T09:05:00Z', now)).toBe('hier, vendredi 25 décembre, à 10:05');
    expect(count(1, 'fichier')).toBe('1 fichier');
    expect(size(400)).toBe('1 Ko');
    expect(size(2_340_000)).toBe('2,3 Mo');
  });

  it('the button says what it gives, asks the password, and saves the file it was given', () => {
    const f = TestBed.createComponent(TakeoutComponent), http = TestBed.inject(HttpTestingController), e: HTMLElement = f.nativeElement;
    const saved: string[] = [];
    (f.componentInstance as unknown as { save: (a: string) => void }).save = a => saved.push(a);
    http.expectOne('/api/company/takeout').flush({ themes: [{ name: 'Argent', lists: 3, lines: 12 }], lists: 3, lines: 4812, files: 37, past: [] });
    f.detectChanges();
    expect(flat(e)).toContain('Télécharger tout : 4 812 lignes et 37 fichiers');
    const box = e.querySelector<HTMLInputElement>('#to-pass')!, form = e.querySelector('form')!;
    form.dispatchEvent(new Event('submit'));
    http.expectNone({ method: 'POST' });
    const send = () => { box.value = 'secret'; box.dispatchEvent(new Event('input')); f.detectChanges(); form.dispatchEvent(new Event('submit')); return http.expectOne({ method: 'POST' }); };
    const wrong = send();
    wrong.flush({ code: 'WRONG_PASSWORD', message: 'Mot de passe incorrect.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(flat(e)).toContain('Mot de passe incorrect.');
    expect(saved).toEqual([]);
    expect(box.value).toBe('');
    const good = send();
    expect(good.request.body.id).toBe(wrong.request.body.id);
    good.flush({ minutes: 10 });
    expect(saved).toEqual([`/api/company/takeout/${good.request.body.id}/file`]);
  });

  it('opens the door with a role, a length and a reason, shows the code once, then what was read', () => {
    const f = TestBed.createComponent(SupportAccessComponent), http = TestBed.inject(HttpTestingController), e: HTMLElement = f.nativeElement;
    const roles = [{ id: 'r1', label: 'Chef de chantier', oneSite: true }, { id: 'r2', label: 'Finance', oneSite: false }];
    http.expectOne('/api/projects').flush([{ id: 'p1', name: 'PRJ-A' }]);
    http.expectOne('/api/company/support').flush({ open: null, past: [], roles });
    f.detectChanges();
    const main = () => Array.from(e.querySelectorAll('button')).find(b => flat(b).includes('Ouvrir jusqu\'à'))!;
    expect(main().disabled).toBeTrue();
    const why = e.querySelector<HTMLInputElement>('#su-why')!;
    why.value = 'Une facture ne passe pas';
    why.dispatchEvent(new Event('input'));
    f.detectChanges();
    main().click();
    const sent = http.expectOne({ method: 'POST', url: '/api/company/support' });
    expect(sent.request.body).toEqual(jasmine.objectContaining({ hours: 4, roleId: 'r2', projectId: null, reason: 'Une facture ne passe pas' }));
    sent.flush({ id: 'a1', code: 'K7QM-2FXD-9TRA', until: '' });
    const now = new Date().toISOString();
    http.expectOne('/api/company/support').flush({ past: [], roles, open: { id: 'a1', reason: 'Une facture', role: 'Finance', project: null, openedBy: 'G', openedAt: now, endsAt: now, closedAt: null, closedBy: null, enteredAt: now, enteredBy: 'Aide Une',
      read: [{ place: 'Factures reçues', times: 2, lastAt: now }] } });
    f.detectChanges();
    expect(flat(e)).toContain('K7QM-2FXD-9TRA');
    expect(flat(e)).toContain(': Aide Une');
    expect(flat(e)).toContain('Factures reçues');
  });
});
