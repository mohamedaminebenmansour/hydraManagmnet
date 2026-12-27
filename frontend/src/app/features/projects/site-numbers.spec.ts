import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { typeKeys } from '@app/shared/forms/type-keys.testing';
import { OuvragesTabComponent } from './ouvrages-tab.component';
import { SiteFormComponent } from './site-form.component';

/** T333: 350000,5 typed as the value of the contract was kept as 3 500 005. Invented data only. */
describe('Numbers of a new chantier (T333)', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(),
    { provide: MessageService, useValue: { add: () => undefined } }, { provide: AuthService, useValue: { me: () => null, can: () => false } }] }));

  const open = async (step: number) => {
    const f = TestBed.createComponent(SiteFormComponent);
    const settle = async () => { f.detectChanges(); await f.whenStable(); f.detectChanges(); };
    f.componentInstance.openCreate();
    f.componentInstance.formName = 'PRJ-A';
    f.componentInstance.step.set(step);
    await settle();
    return { f, settle, http: TestBed.inject(HttpTestingController) };
  };
  const inputs = (css: string) => Array.from(document.querySelectorAll<HTMLInputElement>(css + ' input'));

  for (const text of ['350000,5', '350000.5', '350 000,500']) {
    it(`the amount ${text} is kept`, async () => {
      const { f, http } = await open(4);
      typeKeys(document.getElementById('sf-amount') as HTMLInputElement, text, () => f.detectChanges());
      f.componentInstance.submit();
      expect(http.expectOne('/api/projects').request.body.contractValue).toBe(350000.5);
      f.destroy();
    });
  }

  for (const text of ['-5000', '12,3456']) {
    it(`the amount ${text} is said, and nothing is sent`, async () => {
      const { f, http } = await open(4);
      typeKeys(document.getElementById('sf-amount') as HTMLInputElement, text, () => f.detectChanges());
      f.componentInstance.submit();
      f.componentInstance.wBack();
      http.expectNone('/api/projects');
      expect(f.componentInstance.step()).toBe(4);
      expect(document.getElementById('sf-amount-error')?.textContent).toContain('montant');
      typeKeys(document.getElementById('sf-amount') as HTMLInputElement, '5000', () => f.detectChanges());
      f.componentInstance.submit();
      expect(http.expectOne('/api/projects').request.body.contractValue).toBe(5000);
      f.destroy();
    });
  }

  it('the sizes of an ouvrage: a length keeps its decimals, a diameter with a comma is said and the step stays', async () => {
    const { f, settle, http } = await open(2);
    f.componentInstance.addDraftOuvrage('CONDUITE');
    const id = f.componentInstance.draftOuvrages()[0].tempId;
    f.componentInstance.addTroncon(id);
    await settle();
    const [diameter, length] = inputs('.oc-troncon').filter(i => i.type === 'text' && !i.readOnly);
    typeKeys(diameter, '63,5', () => f.detectChanges());
    typeKeys(length, '12.5', () => f.detectChanges());
    f.componentInstance.wNext();
    expect(f.componentInstance.step()).toBe(2);
    expect(document.body.textContent).toContain('Un nombre entier');
    typeKeys(diameter, '63', () => f.detectChanges());
    f.componentInstance.wNext();
    f.componentInstance.submit();
    expect(http.expectOne('/api/projects').request.body.ouvrages[0].characteristics.troncons[0]).toEqual(jasmine.objectContaining({ de_mm: 63, longueur_m: 12.5 }));
    f.destroy();
  });

  it('the same on the page of the ouvrages', async () => {
    const f = TestBed.createComponent(OuvragesTabComponent);
    const http = TestBed.inject(HttpTestingController);
    f.componentInstance.projectId = 'p1';
    f.detectChanges();
    http.expectOne(r => r.method === 'GET').flush([]);
    f.componentInstance.openAdd('CONDUITE');
    f.componentInstance.addTroncon();
    f.detectChanges(); await f.whenStable(); f.detectChanges();
    const [diameter, length] = inputs('.oc-troncon').filter(i => i.type === 'text' && !i.readOnly);
    typeKeys(diameter, '63,5', () => f.detectChanges());
    typeKeys(length, '12,5', () => f.detectChanges());
    f.componentInstance.save();
    http.expectNone(r => r.method === 'POST');
    typeKeys(diameter, '63', () => f.detectChanges());
    f.componentInstance.save();
    expect(http.expectOne(r => r.method === 'POST').request.body.characteristics.troncons[0]).toEqual(jasmine.objectContaining({ de_mm: 63, longueur_m: 12.5 }));
    f.destroy();
  });
});
