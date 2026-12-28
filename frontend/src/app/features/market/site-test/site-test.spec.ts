import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { SiteTestFormComponent } from './site-test-form.component';
import { NewSiteTest, SiteTest, TestMeasure } from './site-test.api';
import { isOutside, limitText, testNext } from './site-test-words';

const measure = (m: Partial<TestMeasure>) => ({ id: 'm1', label: 'Baisse de pression', unit: 'bar', min: null, max: 0.2, ...m }) as TestMeasure;
const test = (t: Partial<SiteTest>) => ({ state: 'TO_CHECK', conform: true, due: null, late: false, canCheck: false, reason: null, ...t }) as SiteTest;

/** T123 (docs/modules/market/essais-chantier.md): what the site must say, the limits of the company, the two questions before writing. */
describe('Essais du chantier (T123)', () => {
  const START = { articles: [{ id: 'a1', label: '101 — Pose PEHD', unit: 'ML', asked: ['k2'] }], witnesses: [],
    kinds: [{ id: 'k1', label: 'Béton 28 jours', resultDays: 28, measures: [] }, { id: 'k2', label: 'Pression', resultDays: 0, measures: [measure({})] }] };
  let page: ComponentFixture<SiteTestFormComponent>, http: HttpTestingController;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const form = () => page.componentInstance as any;
  const said = () => (page.nativeElement.querySelector('p[role=alert].bad')?.textContent ?? '').trim();
  const press = (sure = '') => { form().save(sure); page.detectChanges(); };
  const sent = async () => { const r = http.expectOne('/api/site-tests'); return { r, body: JSON.parse(await ((r.request.body as FormData).get('test') as Blob).text()) as NewSiteTest }; };

  beforeEach(() => {
    localStorage.removeItem('hydra.essai-chantier.chantier');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    page = TestBed.createComponent(SiteTestFormComponent);
    page.detectChanges();
    page.componentInstance.show([{ id: 'p1', label: 'PRJ-A' }], true, 'p1', '2026-12-20');
    http.expectOne('/api/site-tests/start?projectId=p1').flush(START);
    page.detectChanges();
  });

  it('asks one thing at a time, and chooses the only test the article asks for', async () => {
    press();
    expect(said()).toContain('photo');
    form().files.set([new File(['x'], 'mano.jpg', { type: 'image/jpeg' })]);
    press();
    expect(said()).toContain('article');
    form().pickArticle('a1');
    expect(form().kind()).toBe('k2');
    form().put('m1', '0,x');
    press();
    expect(said()).toContain('écrivez un nombre');
    form().put('m1', '0,1');
    press();
    expect(said()).toContain('Laboratoire');
    form().result.set('yes');
    press();
    const { body } = await sent();
    expect([body.day, body.conform, body.dueOn, body.quantity, body.values, body.sameAgain, body.sureConform]).toEqual(['2026-12-20', true, null, null, [{ measureId: 'm1', value: 0.1 }], false, false]);
  });

  it('outside the limit: the note must say why it is conform; the answer about a twin is kept', async () => {
    form().files.set([new File(['x'], 'mano.jpg', { type: 'image/jpeg' })]);
    form().pickArticle('a1');
    form().put('m1', '0,5');
    form().result.set('yes');
    press();
    (await sent()).r.flush({ code: 'SITE_TEST_TWIN', message: 'Déjà noté.' }, { status: 409, statusText: 'Conflict' });
    page.detectChanges();
    press('twin');
    (await sent()).r.flush({ code: 'SITE_TEST_OUTSIDE', message: 'Cet essai ne semble pas conforme.' }, { status: 409, statusText: 'Conflict' });
    page.detectChanges();
    expect(page.nativeElement.textContent).toContain('Hors limite. Maximum 0,2 bar');
    press('outside');
    expect(said()).toContain('note pourquoi');
    http.expectNone('/api/site-tests');
    form().note.set('Tolérance du marché');
    press('outside');
    const { body } = await sent();
    expect([body.sameAgain, body.sureConform, body.note]).toEqual([true, true, 'Tolérance du marché']);
  });

  it('the laboratory: the day of the answer follows the test', () => {
    form().kind.set('k1');
    expect(form().expected()).toBe('2027-01-17');
  });

  it('the age of the sample is calculated, and said when it is too young (T349)', async () => {
    form().files.set([new File(['x'], 'pv.jpg', { type: 'image/jpeg' })]);
    form().pickArticle('a1');
    form().kind.set('k1');
    form().day.set('2026-11-01');
    form().result.set('yes');
    form().lab.set('2026-11-13');
    page.detectChanges();
    expect(page.nativeElement.textContent).toContain('Âge ce jour-là : 12 jours, au lieu de 28.');
    form().lab.set('2026-10-31');
    press();
    expect(said()).toContain('entre le jour de l\'échantillon et aujourd\'hui');
    form().lab.set('2026-11-29');
    press();
    expect((await sent()).body.labOn).toBe('2026-11-29');
  });

  it('a correction sends the new photo, then the change', () => {
    page.componentInstance.edit(test({ id: 't1', projectId: 'p1', articleId: 'a1', testId: 'k2', day: '2026-12-20', values: [], files: ['d1'], version: 1, state: 'BACK', quantity: null }));
    http.expectOne('/api/site-tests/start?projectId=p1').flush(START);
    form().files.set([new File(['x'], 'net.jpg', { type: 'image/jpeg' })]);
    press();
    http.expectNone(r => r.method === 'PUT');
    http.expectOne('/api/site-tests/t1/files').flush({});
    expect(form().files().length).toBe(0);
    expect(http.expectOne(r => r.method === 'PUT' && r.url === '/api/site-tests/t1').request.body.version).toBe(1);
  });

  it('limits and next steps in words', () => {
    expect([limitText(measure({})), limitText(measure({ min: 5, max: 10 })), limitText(measure({ min: null, max: null }))]).toEqual(['Maximum 0,2 bar', 'Entre 5 et 10 bar', '']);
    expect([isOutside(measure({}), 0.3), isOutside(measure({}), 0.2), isOutside(measure({}), null)]).toEqual([true, false, false]);
    expect(testNext(test({}))).toContain('Une autre personne');
    expect(testNext(test({ canCheck: true }))).toContain('acceptez-le');
    expect(testNext(test({ state: 'WAITING_RESULT', conform: null, due: '2026-12-20', late: true }))).toContain('devait répondre le 20/12/2026');
    expect(testNext(test({ state: 'REPORT', conform: false }))).toContain('Refaites');
  });
});
