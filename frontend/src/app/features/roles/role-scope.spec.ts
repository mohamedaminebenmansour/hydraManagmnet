import { provideZoneChangeDetection } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideNoopAnimations } from '@angular/platform-browser/animations';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { RoleDetailComponent } from './role-detail.component';
import { RolesComponent } from './roles.component';

describe('The chantiers a role opens (T154)', () => {
  const role = (id: string, label: string, isSystem: boolean, scope: string) =>
    ({ id, code: label.toUpperCase(), label, isSystem, permissions: ['PROJECT_READ'], userCount: 2, moduleKeys: [], scope });
  const roles = [role('s1', 'Direction', true, 'ALL'), role('r1', 'Suivi', false, 'ALL'), role('r2', 'Equipe', false, 'ASSIGNED')];

  function setUp(id = 'r1') {
    TestBed.configureTestingModule({
      imports: [RolesComponent, RoleDetailComponent],
      providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), provideRouter([]), provideNoopAnimations(), MessageService,
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id }) } } }],
    });
    return { http: TestBed.inject(HttpTestingController), go: spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true) };
  }
  const text = (f: ComponentFixture<unknown>) => (f.nativeElement as HTMLElement).textContent!;
  const press = (label: string) => Array.from(document.querySelectorAll('button')).find(b => b.textContent?.trim().includes(label))!.click();

  it('shows the scope in words, and the roles of the company to check, without the ready-made ones', () => {
    const { http } = setUp();
    const f = TestBed.createComponent(RolesComponent);
    f.detectChanges();
    http.expectOne('/api/roles').flush(roles);
    f.detectChanges();
    expect(text(f)).toContain('1 rôle de votre société voit tous les chantiers');
    expect(text(f)).toContain('Chantiers affectés');
    press('Voir ces rôles');
    f.detectChanges();
    expect(f.nativeElement.querySelectorAll('hydra-list-row').length).toBe(1);
    expect(f.nativeElement.querySelector('hydra-list-row').textContent).toContain('Suivi');
  });

  it('creates a role limited to its chantiers, unless another choice is made', async () => {
    const { http, go } = setUp();
    const f = TestBed.createComponent(RolesComponent);
    f.detectChanges();
    http.expectOne('/api/roles').flush(roles);
    f.detectChanges();
    press('Nouveau rôle');
    f.detectChanges();
    await f.whenStable();
    const name = f.nativeElement.querySelector('#role-new-name') as HTMLInputElement;
    name.value = 'Chef equipe';
    name.dispatchEvent(new Event('input'));
    f.detectChanges();
    expect((f.nativeElement.querySelector('hydra-panel input[value=ASSIGNED]') as HTMLInputElement).checked).toBeTrue();
    press('Créer le rôle');
    const sent = http.expectOne('/api/roles');
    expect(sent.request.body).toEqual({ label: 'Chef equipe', permissionCodes: [], scope: 'ASSIGNED' });
    sent.flush({ id: 'new' });
    expect(go).toHaveBeenCalledWith(['/roles', 'new']);
  });

  function detail(id: string) {
    const all = setUp(id);
    const f = TestBed.createComponent(RoleDetailComponent);
    f.detectChanges();
    all.http.expectOne('/api/roles/permissions').flush([]);
    all.http.expectOne('/api/roles').flush(roles);
    all.http.expectOne(`/api/roles/${id}/users`).flush([]);
    f.detectChanges();
    return { ...all, f };
  }

  it('changes the scope only after the number of people is said and confirmed', () => {
    const { f, http } = detail('r1');
    (f.nativeElement.querySelector('input[value=ASSIGNED]') as HTMLInputElement).dispatchEvent(new Event('change'));
    f.detectChanges();
    expect(text(f)).toContain('1 modification');
    f.componentInstance.save();
    const first = http.expectOne('/api/roles/r1');
    expect(first.request.body).toEqual({ label: 'Suivi', permissionCodes: ['PROJECT_READ'], scope: 'ASSIGNED', confirm: false });
    first.flush({ code: 'CONFIRM_IMPACT', message: '2 personnes sont concernées.' }, { status: 409, statusText: 'Conflict' });
    f.detectChanges();
    expect(document.body.textContent).toContain('2 personnes sont concernées.');
    http.expectNone('/api/roles/r1');
    f.componentInstance.confirmSave();
    expect(http.expectOne('/api/roles/r1').request.body.confirm).toBeTrue();
  });

  it('shows the scope of a ready-made role without a way to change it', () => {
    const { f } = detail('s1');
    expect(text(f)).toContain('Toute la société');
    expect(f.nativeElement.querySelector('hydra-choice')).toBeNull();
  });
});
