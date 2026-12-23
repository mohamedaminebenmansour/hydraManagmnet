import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { routes } from '@app/app.routes';
import { SiteStartComponent } from './site-start.component';
import { START_NAMES, StartCode, StartFile, startLine } from './site-start-words';

const paths = routes.flatMap(r => r.children ?? []).map(r => r.path ?? '');
const exists = (to: string) => paths.some(p => new RegExp('^/' + p.replace(/:\w+/g, '[^/]+') + '$').test(to));

/** T62: « Dossier de départ ». Invented data only. */
describe('Dossier de départ (T62)', () => {
  const url = '/api/projects/p1/start';
  const miss = (code: StartCode, names: string[] = [], target: string | null = null) => ({ code, names, target });
  let fixture: ComponentFixture<SiteStartComponent>;
  let http: HttpTestingController;
  let edited = 0;

  const start = (file: Partial<StartFile>) => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(SiteStartComponent);
    fixture.componentRef.setInput('site', { id: 'p1', name: 'PRJ-A' });
    fixture.componentInstance.edit.subscribe(() => edited++);
    fixture.detectChanges();
    http.expectOne(url).flush({ missing: [], skipped: [], done: [], ...file });
    fixture.detectChanges();
  };
  const el = () => fixture.nativeElement as HTMLElement;
  const text = () => el().textContent!.replace(/\s+/g, ' ');
  const press = (label: string) => {
    Array.from(el().querySelectorAll('button')).find(b => b.textContent!.trim().startsWith(label))!.click();
    fixture.detectChanges();
  };
  beforeEach(() => (edited = 0));

  it('every line says what to do, and its link opens a page that exists', () => {
    for (const code of Object.keys(START_NAMES) as StartCode[]) {
      for (const target of [null, 'x1']) {
        const l = startLine(miss(code, code === 'IDENTITY' ? ['CLIENT'] : ['A'], target), 'p1', 'PRJ-A');
        expect(l.title).withContext(code).toBeTruthy();
        expect(l.detail).withContext(code).not.toContain('undefined');
        if (code === 'IDENTITY') expect(l.link).toBeUndefined(); else expect(exists(l.link!)).withContext(code).toBeTrue();
      }
    }
    expect(startLine(miss('OPENING_MARKET', ['M-1', 'M-2']), 'p1', 'PRJ-A').params).toEqual({ project: 'PRJ-A' });
    expect(startLine(miss('VISAS', ['A', 'B', 'C', 'D', 'E']), 'p1', '').detail).toContain('A, B, C et 2 autres');
  });

  it('shows three lines, then all, and opens the form of the chantier', () => {
    start({ missing: [miss('IDENTITY', ['CLIENT', 'AMOUNT']), miss('TEAM'), miss('BORDEREAU'), miss('MARKET')], done: ['CASH'] });
    expect(text()).toContain('4 choses manquent');
    expect(text()).toContain('Manque : client, montant du marché.');
    expect(text()).toContain('Déjà prêt : détenteur de la caisse.');
    expect(text()).not.toContain('Créer le marché client');
    press('Voir tout (4)');
    expect(text()).toContain('Créer le marché client');
    press('Compléter la fiche');
    expect(edited).toBe(1);
  });

  it('says nothing when nothing is missing', () => {
    start({ done: ['TEAM'] });
    expect(el().querySelector('section')).toBeNull();
    expect(el().querySelector('details')).toBeNull();
  });

  it('« Pas nécessaire » asks why, keeps the reason in view, and can be undone', () => {
    start({ missing: [miss('CASH')] });
    press('Pas nécessaire');
    press('Enregistrer');
    expect(text()).toContain('Écrivez la raison');
    http.expectNone(r => r.method === 'PUT');
    const area = el().querySelector('textarea')!;
    area.value = 'Tout par la banque';
    area.dispatchEvent(new Event('input'));
    press('Enregistrer');
    const sent = http.expectOne(r => r.method === 'PUT' && r.url === url + '/CASH/skip');
    expect(sent.request.body).toEqual({ reason: 'Tout par la banque' });
    sent.flush({ missing: [], skipped: [{ code: 'CASH', reason: 'Tout par la banque', by: 'MO-A', on: '2026-12-23' }], done: [] });
    fixture.detectChanges();
    expect(text()).toContain('1 ligne jugée pas nécessaire');
    expect(text()).toContain('MO-A, le 23/12/2026');
    press('Remettre');
    http.expectOne(r => r.method === 'DELETE' && r.url === url + '/CASH/skip').flush({ missing: [miss('CASH')], skipped: [], done: [] });
    fixture.detectChanges();
    expect(text()).toContain('1 chose manque');
  });
});
