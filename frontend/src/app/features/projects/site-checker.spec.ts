import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { ProjectMember } from '@app/core/models/project.model';
import { SiteCheckerComponent } from './site-checker.component';

describe('Who checks the work of a chantier (T315)', () => {
  it('always one name: chosen by HYDRA, then by the company', () => {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(SiteCheckerComponent), http = TestBed.inject(HttpTestingController), el = f.nativeElement as HTMLElement;
    const who = '/api/field-entries/work-checker?projectId=p1', places = '/api/projects/p1/process-role-assignees';
    const press = (label: string) => { Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
    f.componentRef.setInput('siteId', 'p1');
    f.componentRef.setInput('canManage', true);
    f.componentRef.setInput('members', [{ userId: 'u1', fullName: 'Personne A' }, { userId: 'u2', fullName: 'Personne B' }] as ProjectMember[]);
    f.detectChanges();
    http.expectOne(who).flush({ id: 'u1', name: 'Personne A', named: false, me: false });
    f.detectChanges();
    expect(el.textContent).toContain('Personne A');
    expect(el.textContent).toContain('Choisi par HYDRA');
    press('Modifier');
    http.expectOne(places).flush([]);
    f.detectChanges();
    const s = el.querySelector('select')!;
    s.value = 'u2';
    s.dispatchEvent(new Event('change'));
    f.detectChanges();
    press('Enregistrer');
    const call = http.expectOne(places);
    expect(call.request.body).toEqual({ items: [{ roleCode: 'WORK_CHECK', userId: 'u2', substituteUserId: null }] });
    call.flush([{ roleCode: 'WORK_CHECK', userId: 'u2' }]);
    http.expectOne(who).flush({ id: 'u2', name: 'Personne B', named: true, me: false });
    f.detectChanges();
    expect(el.textContent).toContain('Reçoit seul');
    http.verify();
  });
});
