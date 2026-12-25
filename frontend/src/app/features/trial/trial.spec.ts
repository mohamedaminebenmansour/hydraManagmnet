import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { PERM } from '@app/core/permissions';
import { SHEETS, sheetOf } from './sheets';
import { Measure, Trouble } from './trial.api';
import { figure, limit, plainAddress } from './trial-words';
import { TroublePanelComponent } from './trouble-panel.component';
import { TroublesComponent } from './troubles.component';

const measure = (more: Partial<Measure>): Measure => ({ code: 'DAYS', done: 7, total: 10, limit: 80, atMost: false, state: 'WATCH', more: [], ...more });
const souci: Trouble = { id: 't1', page: '/fiches', pageName: 'Fiches du jour', width: 390, front: 'main-A', server: 'V175', words: 'Lent', voice: false, by: 'Chef Un', at: '2026-01-05T08:00:00Z', kind: null, answer: null, doneAt: null };
const says = (f: ComponentFixture<unknown>): string => (f.nativeElement as HTMLElement).textContent ?? '';
const button = (f: ComponentFixture<unknown>, label: string): HTMLButtonElement => Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent?.trim() === label)!;

describe("L'essai (T189)", () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });

  it('says a measure as people do', () => {
    expect(figure(measure({}))).toBe('7 sur 10');
    expect(figure(measure({ total: 0, done: 0 }))).toBe('—');
    expect(limit(measure({}))).toBe('Limite : 8 sur 10 au moins');
    expect(limit(measure({ limit: 10, atMost: true }))).toBe('Limite : 1 sur 10 au plus');
    expect(limit(measure({ limit: 85 }))).toBe('Limite : 85 sur 100 au moins');
  });

  it('takes the numbers and the filters out of an address (TR7)', () => {
    expect(plainAddress('/sous-traitants/3f2b8c1e-aaaa-4444-8888-123456789012?q=Untel')).toBe('/sous-traitants/…');
    expect(plainAddress('/a-payer#haut')).toBe('/a-payer');
    expect(plainAddress('/')).toBe('/');
  });

  it('gives each person the sheet of what they may do, never by the name of a role', () => {
    const may = (...p: string[]) => (x: string) => p.includes(x);
    expect(sheetOf(may(PERM.FIELD_CREATE), false)).toBe('chef-equipe');
    expect(sheetOf(may(PERM.FIELD_CREATE, PERM.VOICE_LISTEN), false)).toBe('bureau');
    expect(sheetOf(may(PERM.FIELD_CREATE, PERM.VOICE_LISTEN, PERM.STOP_DECLARE), false)).toBe('chef-chantier');
    expect(sheetOf(may(PERM.CASH_SUBMIT, PERM.SUBCONTRACT_VALIDATE), false)).toBe('chef-projet');
    expect(sheetOf(may(PERM.CASH_READ), false)).toBeNull();
    expect(sheetOf(() => true, true)).toBe('gerant');
  });

  it('has four steps at most, and Arabic on every line of the sheets of the site', () => {
    expect(SHEETS.length).toBe(7);
    for (const s of SHEETS) {
      expect(s.steps.length).toBeLessThanOrEqual(4);
      if (s.phone) for (const w of [s.title, s.act, ...s.steps, ...s.know]) expect(w.ar).withContext(w.fr).toBeTruthy();
    }
  });

  function panel(): ComponentFixture<TroublePanelComponent> {
    const f = TestBed.createComponent(TroublePanelComponent);
    f.componentRef.setInput('url', '/fiches/12?jour=2026-01-05');
    f.componentRef.setInput('name', 'Fiches du jour');
    f.componentRef.setInput('open', true);
    f.detectChanges();
    http.expectOne('/api/troubles/mine').flush([{ ...souci, answer: 'Corrigé', doneAt: '2026-01-06T08:00:00Z' }]);
    f.detectChanges();
    return f;
  }

  it('sends one word, with the page and nothing of the screen', () => {
    const f = panel();
    expect(says(f)).toContain('Corrigé');
    expect(button(f, 'Envoyer').disabled).toBeTrue();
    const box = f.nativeElement.querySelector('textarea') as HTMLTextAreaElement;
    box.value = 'Le bouton ne répond pas'; box.dispatchEvent(new Event('input')); f.detectChanges();
    button(f, 'Envoyer').click(); button(f, 'Envoyer').click();
    const sent = http.expectOne('/api/troubles');
    expect(sent.request.body.page).toBe('/fiches/…');
    expect(sent.request.body.words).toBe('Le bouton ne répond pas');
    expect(Object.keys(sent.request.body).sort()).toEqual(['front', 'id', 'page', 'pageName', 'voice', 'width', 'words']);
  });

  it('keeps the words and the same id when the network is cut', () => {
    const f = panel();
    const box = f.nativeElement.querySelector('textarea') as HTMLTextAreaElement;
    box.value = 'Lent'; box.dispatchEvent(new Event('input')); f.detectChanges();
    button(f, 'Envoyer').click();
    const first = http.expectOne('/api/troubles');
    const id = first.request.body.id;
    first.error(new ProgressEvent('error')); f.detectChanges();
    expect((f.nativeElement.querySelector('textarea') as HTMLTextAreaElement).value).toBe('Lent');
    button(f, 'Envoyer').click();
    expect(http.expectOne('/api/troubles').request.body.id).toBe(id);
  });

  it('lets the gérant sort, answer and end a souci', () => {
    const f = TestBed.createComponent(TroublesComponent);
    f.detectChanges();
    http.expectOne(r => r.url === '/api/troubles' && r.params.get('state') === 'OPEN').flush({ items: [souci], total: 1, page: 0, size: 20, open: 1 });
    f.detectChanges();
    expect(says(f)).toContain('À trier');
    (f.nativeElement.querySelector('select') as HTMLSelectElement).value = 'SLOW';
    (f.nativeElement.querySelector('article input') as HTMLInputElement).value = 'Vu';
    button(f, 'Réglé').click();
    expect(http.expectOne('/api/troubles/t1').request.body).toEqual({ kind: 'SLOW', answer: 'Vu', done: true });
  });
});
