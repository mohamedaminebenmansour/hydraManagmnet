import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { ProjectRulesTabComponent } from './project-rules-tab.component';

/** T301: the tab « Règles » says what the engine does. Invented data only. */
describe('Rules of a chantier (T301)', () => {
  const URL = '/api/projects/p1/process-templates';
  const own = { templateId: 't1', templateKey: 'SIZE_ORDER', templateName: 'Commande, petite', enabled: true, chosenHere: false };
  const hydra = { templateId: 't2', templateKey: 'PURCHASE_ORDER_APPROVAL', templateName: 'Visa des BC', enabled: false, chosenHere: false, replacedBy: 'Commande, petite' };

  it('says why a rule is on or off, and reads all of them again after a choice', async () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(),
      { provide: MessageService, useValue: { add: () => undefined } }, { provide: AuthService, useValue: { me: () => null, can: () => true } }] });
    const http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(ProjectRulesTabComponent);
    f.componentRef.setInput('projectId', 'p1');
    const settle = async () => {
      http.match(r => r.url !== URL).forEach(r => r.flush([]));
      f.detectChanges(); await f.whenStable(); f.detectChanges();
    };
    f.detectChanges();
    http.expectOne(URL).flush([own, hydra]);
    await settle();
    const rows = () => Array.from(f.nativeElement.querySelectorAll('.rule-row')) as HTMLElement[];
    const input = (row: number) => rows()[row].querySelector<HTMLInputElement>('input[type=checkbox]')!;
    expect(rows()[0].textContent).toContain('Activée (règle de l\'entreprise)');
    expect([input(0).checked, input(1).checked]).toEqual([true, false]);
    expect(rows()[1].textContent).toContain('Remplacée par « Commande, petite »');
    expect(input(1).disabled).withContext('its switch would change nothing').toBeTrue();

    f.componentInstance.onRuleToggle(f.componentInstance.ruleConfigs[0], false);
    const saved = http.expectOne(r => r.method === 'PUT' && r.url === URL);
    expect(saved.request.body).toEqual(jasmine.objectContaining({ templateKey: 'SIZE_ORDER', enabled: false }));
    saved.flush({});
    http.expectOne(r => r.method === 'GET' && r.url === URL).flush([{ ...own, enabled: false, chosenHere: true }, { ...hydra, enabled: true, replacedBy: null }]);
    await settle();
    expect(rows()[0].textContent).toContain('Désactivée sur ce chantier');
    expect(rows()[1].textContent).toContain('Activée (règle de l\'entreprise)');
    expect(input(1).disabled).toBeFalse();
  });

  it('shows the gérant a name that no longer counts, and confirms it (D351)', async () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(),
      { provide: MessageService, useValue: { add: () => undefined } }, { provide: AuthService, useValue: { me: () => ({ isOwner: true }), can: () => true } }] });
    const http = TestBed.inject(HttpTestingController);
    const f = TestBed.createComponent(ProjectRulesTabComponent);
    f.componentRef.setInput('projectId', 'p1');
    f.detectChanges();
    http.expectOne('/api/projects/p1/process-roles-needed').flush([{ roleCode: 'OWNER', currentAssignee: null, candidates: [],
      toConfirm: { userId: 'u1', userName: 'Personne A', substituteUserId: null, substituteUserName: null } }]);
    http.match(() => true).forEach(r => r.flush([]));
    f.detectChanges(); await f.whenStable(); f.detectChanges();
    const box = f.nativeElement.querySelector('.to-confirm') as HTMLElement;
    expect(box.textContent).toContain('Gérant : personne à confirmer');
    expect(box.textContent).toContain('Personne A');
    box.querySelector<HTMLButtonElement>('button')!.click();
    expect(http.expectOne(r => r.method === 'PUT').request.body).toEqual({ items: [{ roleCode: 'OWNER', userId: 'u1', substituteUserId: null }] });
  });
});
