import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AuthService } from '@app/core/auth.service';
import { ArticlePictureComponent } from '@app/features/projects/article-picture.component';
import { SiteResourcesComponent } from './site-resources.component';

/** T140 « Image sur le téléphone »: what HYDRA chose is shown, the company can choose another one and take it back. */
describe('the picture on the phone', () => {
  let http: HttpTestingController;
  let may = true;

  beforeEach(() => {
    may = true;
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { can: () => may } }] });
    http = TestBed.inject(HttpTestingController);
  });
  afterEach(() => http.verify());

  it('of a trade: another picture and an Arabic name are sent, the cost stays', () => {
    const f = TestBed.createComponent(SiteResourcesComponent), el: HTMLElement = f.nativeElement;
    f.componentInstance.show();
    http.expectOne('/api/site-days/resources').flush([
      { id: 'r1', kind: 'PEOPLE', name: 'Équipe B', hourCost: 7, sheets: 1, origin: null, supplierId: null, supplier: null, picture: null, nameAr: null, nameEn: null, byRule: { picture: 'labour', ar: null, en: null } },
      { id: 'r2', kind: 'MACHINE', name: 'Pelle 1', hourCost: null, sheets: 1, origin: null, supplierId: null, supplier: null, byRule: null }]);
    http.expectOne(r => r.url.includes('/conditions')).flush([]);
    f.detectChanges();
    const root = el.querySelector('.phone') ? el : document.body;
    expect(root.querySelectorAll('.phone').length).toBe(1);
    expect(root.querySelector('.phone')!.textContent).toContain('ne connaît pas ce métier');
    const select = root.querySelector<HTMLSelectElement>('[aria-label="Image de Équipe B"]')!;
    select.value = 'pipeman';
    select.dispatchEvent(new Event('change'));
    const ar = root.querySelector<HTMLInputElement>('#res-ar-r1')!;
    ar.value = ' فريق ';
    ar.dispatchEvent(new Event('change'));
    f.detectChanges();
    expect(root.querySelector('.phone img')!.getAttribute('src')).toBe('/pictures/pipeman.svg');
    Array.from(root.querySelectorAll('button')).find(b => b.textContent!.includes('Enregistrer'))!.click();
    const call = http.expectOne('/api/site-days/resources/r1');
    expect(call.request.body).toEqual(jasmine.objectContaining({ hourCost: 7, picture: 'pipeman', nameAr: 'فريق', nameEn: null }));
    call.flush(null);
    f.destroy();
  });

  it('of an article: chosen at once, or only read without the right', () => {
    for (may of [true, false]) {
      const f = TestBed.createComponent(ArticlePictureComponent), el: HTMLElement = f.nativeElement;
      f.componentRef.setInput('projectId', 'p1');
      f.componentRef.setInput('articleId', 'a1');
      f.detectChanges();
      http.expectOne('/api/projects/p1/articles/a1/picture').flush({ chosen: null, byRule: 'layPipe' });
      f.detectChanges();
      const select = el.querySelector('select')!;
      expect(select.selectedOptions[0].textContent).toContain('Pose de conduite');
      expect(select.disabled).toBe(!may);
      if (may) {
        select.value = 'valve';
        select.dispatchEvent(new Event('change'));
        const call = http.expectOne('/api/projects/p1/articles/a1/picture');
        expect(call.request.body).toEqual({ picture: 'valve' });
        call.flush({ chosen: 'valve', byRule: 'layPipe' });
        f.detectChanges();
        expect(el.querySelector('img')!.getAttribute('src')).toBe('/pictures/valve.svg');
      }
      f.destroy();
    }
  });
});
