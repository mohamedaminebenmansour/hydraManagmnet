import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ExitFormComponent } from './exit-form.component';
import { NewExit } from './stock-exit.api';

/** T117 (docs/modules/stock/sortie.md SX1 to SX6): what the form asks before it sends an exit. */
describe('Sortie de matériel (T117)', () => {
  const START = { items: [{ id: 'i1', name: 'Tube PEHD', unit: 'ML', inStock: 40 }], articles: [{ id: 'a1', label: '101 — Pose PEHD' }], teams: [], causes: [{ id: 'c1', label: 'Vol' }], receivers: ['Ali'] };
  let page: ComponentFixture<ExitFormComponent>, http: HttpTestingController;
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  const form = () => page.componentInstance as any;
  const said = () => (page.nativeElement.querySelector('p.bad')?.textContent ?? '').trim();
  const press = () => { form().save(); page.detectChanges(); };

  function open(places: object[], projects = [{ id: 'p1', label: 'PRJ-A' }]): void {
    localStorage.removeItem('hydra.sortie.depot');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    page = TestBed.createComponent(ExitFormComponent);
    page.detectChanges();
    page.componentInstance.show('', 'i1');
    http.expectOne('/api/stock/exits/places').flush({ places, projects });
  }

  it('asks the quantity, the article and who took it, and never more than the stock', () => {
    open([{ id: 's1', label: 'Dépôt PRJ-A', projectId: 'p1' }]);
    http.expectOne('/api/stock/exits/start?locationId=s1').flush(START);
    page.detectChanges();
    press();
    expect(said()).toContain('écrivez la quantité');
    form().patch(0, { quantity: '41' });
    press();
    expect(said()).toContain('il reste 40 ML');
    form().patch(0, { quantity: '12,5' });
    press();
    expect(said()).toContain('Tout le chantier');
    form().article.set('a1');
    press();
    expect(said()).toContain('qui a pris');
    form().receiver.set(' Ali ');
    press();
    const sent = http.expectOne('/api/stock/exits').request.body as FormData;
    expect(sent.has('exit')).toBeTrue();
  });

  it('a loss needs a cause and a photo, not a person', async () => {
    open([{ id: 's1', label: 'Dépôt PRJ-A', projectId: 'p1' }]);
    http.expectOne('/api/stock/exits/start?locationId=s1').flush(START);
    form().kind.set('LOSS');
    form().patch(0, { quantity: '4' });
    press();
    expect(said()).toContain('cause');
    form().cause.set('c1');
    press();
    expect(said()).toContain('photo');
    form().files.set([new File(['x'], 'vol.jpg', { type: 'image/jpeg' })]);
    press();
    const sent = http.expectOne('/api/stock/exits').request.body as FormData;
    const body = JSON.parse(await (sent.get('exit') as Blob).text()) as NewExit;
    expect([body.kind, body.causeId, body.receiver, body.wholeSite, body.lines[0].quantity]).toEqual(['LOSS', 'c1', null, false, 4]);
    expect(sent.getAll('files').length).toBe(1);
  });

  it('the central store asks for which chantier before it shows the stock', () => {
    open([{ id: 'c', label: 'Dépôt central', projectId: null }], [{ id: 'p1', label: 'PRJ-A' }, { id: 'p2', label: 'PRJ-B' }]);
    page.detectChanges();
    http.expectNone(r => r.url.endsWith('/start'));
    expect(page.nativeElement.querySelector('#exit-site')).not.toBeNull();
    form().site.set('p2');
    form().load();
    expect(http.expectOne(r => r.url.endsWith('/start')).request.params.get('projectId')).toBe('p2');
  });
});
