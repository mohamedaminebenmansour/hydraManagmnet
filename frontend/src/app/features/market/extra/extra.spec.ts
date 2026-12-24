import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ExtraFormComponent } from './extra-form.component';
import { extraNext, lateNote } from './extra-words';
import { Extra, NewExtra } from './extra.api';

const extra = (e: Partial<Extra>) => ({ state: 'TO_PRICE', due: '2026-12-30', day: '2026-12-23', notedOn: '2026-12-23', canFollow: true, late: false, marketId: 'm', reason: null, ...e }) as Extra;

/** T122 (docs/modules/market/travaux-en-plus.md): what the site must say, and the sentence each person reads. */
describe('Travaux en plus (T122)', () => {
  const START = { articles: [{ id: 'a1', label: '101 — Pose PEHD', unit: 'ML' }], teams: [], causes: [{ id: 'c1', label: 'Demande du client' }], askers: [] };
  let page: ComponentFixture<ExtraFormComponent>, http: HttpTestingController;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const form = () => page.componentInstance as any;
  const said = () => (page.nativeElement.querySelector('p.bad')?.textContent ?? '').trim();
  const press = (sure = false) => { form().save(sure); page.detectChanges(); };

  function open(needPhoto: boolean): void {
    localStorage.removeItem('hydra.travail-en-plus.chantier');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    page = TestBed.createComponent(ExtraFormComponent);
    page.detectChanges();
    page.componentInstance.show([{ id: 'p1', label: 'PRJ-A' }], needPhoto, 'p1', '2026-12-20');
    http.expectOne('/api/extra-works/start?projectId=p1').flush(START);
    page.detectChanges();
  }

  it('asks the photo first, then one thing at a time, and takes the unit of the article', async () => {
    open(true);
    press();
    expect(said()).toContain('photo');
    form().files.set([new File(['x'], 'mur.jpg', { type: 'image/jpeg' })]);
    press();
    expect(said()).toContain('quel travail');
    form().what.set('Démolir un mur');
    press();
    expect(said()).toContain('pourquoi');
    form().cause.set('c1');
    form().pickArticle('a1');
    press();
    expect(said()).toContain('quantité');
    form().quantity.set('12,5');
    press();
    const sent = http.expectOne('/api/extra-works').request.body as FormData;
    const body = JSON.parse(await (sent.get('extra') as Blob).text()) as NewExtra;
    expect([body.day, body.quantity, body.unit, body.articleId, body.askedBy, body.sure]).toEqual(['2026-12-20', 12.5, 'ML', 'a1', null, false]);
  });

  it('asks before the same work is written twice, and keeps the same record', async () => {
    open(false);
    form().what.set('Traversée');
    form().cause.set('c1');
    form().quantity.set('2');
    form().unit.set('u');
    press();
    const first = http.expectOne('/api/extra-works');
    const id = (JSON.parse(await ((first.request.body as FormData).get('extra') as Blob).text()) as NewExtra).id;
    first.flush({ code: 'EXTRA_TWIN', message: 'Déjà noté ce jour-là par Ali.' }, { status: 409, statusText: 'Conflict' });
    page.detectChanges();
    expect(said()).toContain('Déjà noté');
    expect(page.nativeElement.textContent).toContain('C\'est un autre travail');
    press(true);
    const again = JSON.parse(await ((http.expectOne('/api/extra-works').request.body as FormData).get('extra') as Blob).text()) as NewExtra;
    expect([again.id, again.sure]).toEqual([id, true]);
  });

  it('tells the site and the office a different next step', () => {
    expect(extraNext(extra({}))).toContain('fixez-le');
    expect(extraNext(extra({ canFollow: false }))).toContain('Le bureau doit fixer le prix');
    expect(extraNext(extra({ state: 'TO_ASK', marketId: null }))).toContain('pas encore de marché');
    expect(extraNext(extra({ state: 'TO_ASK', late: true }))).toContain('Le client devait le savoir avant le 30/12/2026');
  });

  it('says when the work was written days after', () => {
    expect(lateNote(extra({}))).toBe('');
    expect(lateNote(extra({ notedOn: '2026-12-24' }))).toBe('Noté le lendemain');
    expect(lateNote(extra({ notedOn: '2026-12-28' }))).toBe('Noté 5 jours après');
  });
});
