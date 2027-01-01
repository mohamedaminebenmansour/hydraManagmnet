import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { SubAccessPage, SubPerson } from './sub-access.api';
import { SubAccessComponent } from './sub-access.component';

/** T381 (docs/modules/subcontract/compte-du-sous-traitant.md): the office opens, gives a code, and closes. */
describe('Accès au téléphone des sous-traitants (T381)', () => {
  const person = (o: Partial<SubPerson> = {}): SubPerson => ({ id: 'x1', partyId: 't1', firm: 'ST-1', name: 'MO-S', state: 'ON', phones: 1, lastSeen: '2026-12-30T09:00:00Z', openedBy: 'MO-A', openedAt: '2026-12-29T09:00:00Z', contracts: 1, ...o });
  const PAGE: SubAccessPage = { open: true, mayOpen: true, people: [], firms: [{ id: 't1', name: 'ST-1', contracts: 1 }] };
  let http: HttpTestingController;
  let f: ComponentFixture<SubAccessComponent>;
  const text = () => (f.nativeElement as HTMLElement).textContent!.replace(/\s+/g, ' ');
  const press = (label: string) => { Array.from((f.nativeElement as HTMLElement).querySelectorAll('button')).find(b => b.textContent!.trim().startsWith(label))!.click(); f.detectChanges(); };

  function open(p: Partial<SubAccessPage>): void {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: AskService, useValue: { ask: () => Promise.resolve(true) } }] });
    http = TestBed.inject(HttpTestingController);
    f = TestBed.createComponent(SubAccessComponent);
    f.detectChanges();
    f.componentInstance.show();
    http.expectOne('/api/sub-accounts').flush({ ...PAGE, ...p });
    f.detectChanges();
  }

  it('is closed by default, and only the gérant opens it', () => {
    open({ open: false });
    expect(text()).toContain('Fermé');
    expect(text()).not.toContain('Donner un accès');
    press('Ouvrir aux sous-traitants');
    http.expectOne(r => r.url === '/api/sub-accounts/door' && r.body.open === true).flush(PAGE);
    f.detectChanges();
    expect(text()).toContain('Donner un accès');
    expect(text()).toContain('Personne n\'a encore d\'accès');
  });

  it('says who decides to a person who may not open it', () => {
    open({ open: false, mayOpen: false });
    expect(text()).toContain('Le gérant décide de l\'ouvrir');
    expect(text()).not.toContain('Ouvrir aux sous-traitants');
  });

  it('shows a new code for the same person, and closes an access', async () => {
    open({ people: [person(), person({ id: 'x2', name: 'MO-T', state: 'JOINED' }), person({ id: 'x3', name: 'MO-U', state: 'CLOSED' })] });
    expect(text()).toContain('fermez cet accès et donnez-en un nouveau');
    press('Nouveau code');
    http.expectOne('/api/sub-accounts/x1/code').flush({ person: 'x1', personName: 'MO-S', code: '12345 67890', rows: ['10', '01'], until: new Date(Date.now() + 600_000).toISOString() });
    f.detectChanges();
    expect(text()).toContain('12345 67890');
    press('C\'est fait');
    http.expectOne('/api/sub-accounts').flush({ ...PAGE, people: [person()] });
    f.detectChanges();
    press('Fermer l\'accès');
    await f.whenStable();
    http.expectOne('/api/sub-accounts/x1/close').flush({ ...PAGE, people: [person({ state: 'CLOSED' })] });
    f.detectChanges();
    expect(text()).not.toContain('Fermer l\'accès');
  });
});
