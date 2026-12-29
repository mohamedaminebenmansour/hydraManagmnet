import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { routes } from '../../app.routes';
import { ClosedPageComponent } from './closed-page.component';

describe('A page I may not open (T320)', () => {
  const show = (why: string) => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: ActivatedRoute, useValue: { snapshot: { data: { why } } } }] });
    const f = TestBed.createComponent(ClosedPageComponent);
    f.detectChanges();
    return f;
  };

  it('says it, and names who gives the right', () => {
    const f = show('RIGHT'), http = TestBed.inject(HttpTestingController), text = () => (f.nativeElement as HTMLElement).textContent!;
    expect(text()).toContain("Cette page n'est pas dans vos droits");
    expect(text()).withContext('even without the names').toContain('Demandez à votre gérant');
    http.expectOne('/api/me/ask-rights').flush(['Personne A', 'Personne B']);
    f.detectChanges();
    expect(text()).toContain('Demandez à Personne A ou Personne B');
  });

  it('a false address is said too, and asks nothing', () => {
    const f = show('UNKNOWN');
    expect((f.nativeElement as HTMLElement).textContent).toContain("Cette page n'existe pas");
    TestBed.inject(HttpTestingController).verify();
  });

  it('no address goes home in silence', async () => {
    expect(routes.some(r => r.path === '**')).toBeFalse();
    const pages = await (routes.find(r => r.path === '')!.loadChildren as () => Promise<{ path: string }[]>)();
    expect(pages.at(-1)!.path).toBe('**');
  });
});
