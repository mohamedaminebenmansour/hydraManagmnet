import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { FreeWorksComponent } from './free-works.component';
import { PlacePage } from './place.api';

/** T395: a work said without a plan, on the page « Avancement ». */
describe('works said without a plan', () => {
  let http: HttpTestingController;
  const step = { label: 'Pose', nature: 'WORK', seen: 0, today: 0, pending: 0, accepted: 0, next: 0, parts: [], holes: [] };
  const page = (more: object = {}) => ({
    lines: [{ id: 'l1', name: 'Conduite 1', from: 0, to: 100, points: [{ label: 'P1', pk: 0, lat: null, lng: null }, { label: 'P2', pk: 100, lat: null, lng: null }], steps: [{ ...step, label: 'Tranchée' }, step], started: false, version: 1 }],
    structures: [{ id: 's', name: 'Station', pieces: [{ id: 'p1', label: 'Radier', kind: 'BASE', level: 0, steps: [], below: [] }] }],
    words: { jumps: [] }, maySay: true, mayPlan: true,
    waiting: [{ entryId: 'e1', kind: 'PIPE', ouvrageId: null, name: 'Conduite', step: 'Pose', at: '2026-12-28T09:00:00Z', who: 'Ali Exemple', photo: '/x', proof: 'Sans position.', note: null }], ...more,
  }) as unknown as PlacePage;
  const show = (p: PlacePage) => {
    const f = TestBed.createComponent(FreeWorksComponent);
    f.componentRef.setInput('page', p);
    f.detectChanges();
    const press = (label: string) => { Array.from(document.querySelectorAll<HTMLButtonElement>('button')).filter(b => b.textContent!.includes(label)).at(-1)!.click(); f.detectChanges(); };
    return { f, el: f.nativeElement as HTMLElement, press };
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService] });
    http = TestBed.inject(HttpTestingController);
  });

  it('gives the line: the photo and the day of the site, the same step', async () => {
    const { f, press } = show(page());
    press('Sur une ligne');
    const to = document.querySelector<HTMLSelectElement>('#ls-to')!;
    to.value = 'P2';
    to.dispatchEvent(new Event('change'));
    f.detectChanges();
    press('Enregistrer');
    const call = http.expectOne('/api/places/lines/l1/seen');
    const sent = JSON.parse(await (call.request.body.get('seen') as Blob).text());
    expect([sent.entryId, sent.step, sent.day, sent.toPk]).toEqual(['e1', 'Pose', '2026-12-28', 100]);
    f.destroy();
  });

  it('keeps it without a plan in one touch', () => {
    const { f, press } = show(page());
    let changed = 0;
    f.componentInstance.changed.subscribe(() => changed++);
    press('C\'est bon ainsi');
    http.expectOne(r => r.method === 'PUT' && r.url === '/api/places/waiting/e1').flush(null);
    expect(changed).toBe(1);
    f.destroy();
  });

  it('a person who only reads sees the work, without a button', () => {
    const { f, el } = show(page({ maySay: false, mayPlan: false }));
    expect(el.textContent).toContain('Ali Exemple');
    expect(el.querySelectorAll('section button').length).toBe(0);
    f.destroy();
  });
});
