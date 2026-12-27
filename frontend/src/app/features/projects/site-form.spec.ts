import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { SiteFormComponent } from './site-form.component';

/** T305: the mistakes of a new chantier are said beside their field, and nothing typed is lost. Invented data only. */
describe('Form of a chantier (T305)', () => {
  let f: ComponentFixture<SiteFormComponent>;
  let http: HttpTestingController;
  let corner: jasmine.Spy;

  const settle = async () => { f.detectChanges(); await f.whenStable(); f.detectChanges(); };
  const page = () => document.body.textContent!;
  const field = (id: string) => document.getElementById(id) as HTMLInputElement;
  const button = (label: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent!.includes(label))!;
  const type = async (id: string, text: string) => {
    field(id).value = text;
    field(id).dispatchEvent(new Event('input'));
    field(id).dispatchEvent(new Event('blur'));
    await settle();
  };

  beforeEach(async () => {
    corner = jasmine.createSpy('corner');
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(),
      { provide: MessageService, useValue: { add: corner } }, { provide: AuthService, useValue: { me: () => null, can: () => false } }] });
    f = TestBed.createComponent(SiteFormComponent);
    http = TestBed.inject(HttpTestingController);
    f.componentInstance.openCreate();
    f.componentInstance.formName = 'PRJ-A';
    await settle();
  });
  afterEach(() => f.destroy());

  it('two clicks send one chantier', async () => {
    f.componentInstance.step.set(4);
    await settle();
    button('Créer le chantier').click();
    button('Créer le chantier').click();
    f.componentInstance.submit();
    const sent = http.expectOne('/api/projects');
    f.detectChanges();
    expect(button('Créer le chantier').disabled).toBeTrue();
    sent.flush({ id: 'p1', name: 'PRJ-A' });
    expect(f.componentInstance.showDialog).toBeFalse();
  });

  it('a date with two digits for the year is kept', async () => {
    f.componentInstance.step.set(3);
    await settle();
    await type('sf-start', '01/02/27');
    expect(field('sf-start').value).toBe('01/02/2027');
    f.componentInstance.submit();
    expect(http.expectOne('/api/projects').request.body.startDate).toBe('2027-02-01');
  });

  it('a text that is not a date is said, and the step stays', async () => {
    f.componentInstance.step.set(3);
    await settle();
    await type('sf-start', '31/02/27');
    expect(page()).toContain('Cette date n\'existe pas');
    button('Suivant').click();
    button('Retour').click();
    expect(f.componentInstance.step()).toBe(3);
    await type('sf-start', '28/02/27');
    expect(page()).not.toContain('Cette date n\'existe pas');
    button('Suivant').click();
    expect(f.componentInstance.step()).toBe(4);
  });

  it('an end before the start is said at once', async () => {
    f.componentInstance.step.set(3);
    await settle();
    await type('sf-start', '02/03/2027');
    await type('sf-end', '01/03/2027');
    expect(page()).toContain('La date de fin est avant la date de début.');
    button('Suivant').click();
    expect(f.componentInstance.step()).toBe(3);
    await type('sf-start', '01/03/2027');
    expect(page()).not.toContain('La date de fin est avant');
  });

  it('a refusal of the server is written beside its field, on the step where it is', async () => {
    const refusals: [string, string, number][] = [['SITE_CODE_TAKEN', 'sf-code', 4], ['SITE_AMOUNT_NEGATIVE', 'sf-amount', 4], ['SITE_END_BEFORE_START', 'sf-end', 3], ['SITE_JUST_CREATED', 'sf-name', 1]];
    for (const [code, id, step] of refusals) {
      f.componentInstance.errors.set({});
      f.componentInstance.submit();
      http.expectOne('/api/projects').flush({ code, message: 'Phrase ' + code }, { status: 409, statusText: 'Conflict' });
      await settle();
      expect(f.componentInstance.step()).withContext(code).toBe(step);
      expect(document.getElementById(id + '-error')?.textContent).withContext(code).toContain('Phrase ' + code);
      expect(f.componentInstance.busy()).toBeFalse();
    }
    expect(corner).not.toHaveBeenCalled();
  });

  it('another refusal is said in the corner', () => {
    f.componentInstance.submit();
    http.expectOne('/api/projects').flush({ code: 'OTHER', message: 'Autre' }, { status: 409, statusText: 'Conflict' });
    expect(corner).toHaveBeenCalledWith(jasmine.objectContaining({ detail: 'Autre' }));
  });
});
