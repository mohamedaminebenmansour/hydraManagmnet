import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { homeTiles } from '@app/features/home/home-acts';
import { MachinePaperCardComponent } from './machine-paper-card.component';
import { MachinesComponent } from './machines.component';
import { Breakdown, NamedMachine, days, ended, hoursLine } from './machine.api';

describe('Machines and breakdowns (T171)', () => {
  const down: Breakdown = { id: 'b1', projectId: 'p1', site: 'PRJ-A', from: '2026-12-01', what: 'Fuite', photo: false, by: 'Chef A', missing: null, repairedOn: null, repair: null, repairedBy: null, days: 3, seen: true, mayRepair: true };
  const row = { id: 'm1', name: 'Pelle 1', origin: 'OWN', supplier: null, site: 'PRJ-A', lastDay: '2026-12-01', hours: 40, down, noted: null, notedSite: null };
  const line: NamedMachine = { machineId: 'm1', name: 'Pelle 1', what: 'RENT', hours: 60, from: '2026-11-01', to: '2026-11-30', amount: null, sheets: 52, gap: 8 };
  const text = (e: Element) => (e.textContent ?? '').replace(/[\s\u00a0\u202f]+/g, ' ');

  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService, { provide: AuthService, useValue: { can: () => true } }] }));

  it('says the gap of the renter in one sentence, and nothing without hours', () => {
    expect(hoursLine(line)).toBe('60 h du 01/11/2026 au 30/11/2026. Sur les fiches : 52 h. 8 h à expliquer.');
    expect(hoursLine({ ...line, gap: 0, sheets: 60 })).toContain('C\'est d\'accord.');
    expect(hoursLine({ ...line, hours: null })).toBe('');
    expect(days(0)).toBe('depuis aujourd\'hui');
    expect(ended({ ...down, repairedOn: '2026-12-04' })).toBe('Réparé le 04/12/2026, arrêté 3 jours');
  });

  it('gives the mechanic four big buttons, the machines first', () => {
    const rights = ['MACHINE_READ', 'MACHINE_REPAIR', 'FIELD_CREATE', 'PAPER_SEND', 'TICKET_READ', 'TICKET_WRITE', 'PROJECT_READ'];
    expect(homeTiles(p => rights.includes(p)).tiles.map(t => t.short)).toEqual(['Engins', 'J\'ai besoin de…', 'Déposer un papier', 'Problème']);
  });

  it('puts the stopped machine first, and asks what was done before « Réparé »', () => {
    const f = TestBed.createComponent(MachinesComponent), http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/machines').flush({ machines: [row, { ...row, id: 'm2', name: 'Camion 1', down: null }], sites: [{ id: 'p1', name: 'PRJ-A' }], mayRepair: true });
    f.detectChanges();
    expect(text(f.nativeElement)).toContain('1 en panne sur 2');
    expect(text(f.nativeElement)).toContain('Arrêté depuis 3 jours');
    const press = (label: string) => { [...f.nativeElement.querySelectorAll('button')].find((b: HTMLElement) => b.textContent!.trim() === label).click(); f.detectChanges(); };
    press('Réparé');
    press('Il est réparé');
    http.expectNone('/api/machines/breakdowns/b1/repaired');
    expect(text(f.nativeElement)).toContain('Dites ce qui a été fait.');
  });

  it('names the machine on an invoice; hours only for a hire', () => {
    const f = TestBed.createComponent(MachinePaperCardComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('kind', 'FACTURE'); f.componentRef.setInput('docId', 'f1'); f.componentRef.setInput('day', '2026-11-30');
    f.detectChanges();
    http.expectOne('/api/machines/papers/FACTURE/f1').flush({ lines: [], machines: [{ id: 'm1', name: 'Pelle 1', hiredHere: true }], canWrite: true, frozen: false });
    f.detectChanges();
    expect(text(f.nativeElement)).toContain('Ce fournisseur vous loue Pelle 1');
    const press = (label: string) => { [...f.nativeElement.querySelectorAll('button')].find((b: HTMLElement) => b.textContent!.trim() === label).click(); f.detectChanges(); };
    press('Dire quel engin');
    const hours = f.nativeElement.querySelector('#mp-h0') as HTMLInputElement;
    hours.value = '60'; hours.dispatchEvent(new Event('input')); f.detectChanges();
    press('Enregistrer');
    const sent = http.expectOne('/api/machines/papers/FACTURE/f1');
    expect(sent.request.body).toEqual([{ machineId: 'm1', what: 'RENT', hours: 60, from: '2026-11-01', to: '2026-11-30', amount: null }]);
    sent.flush({ lines: [line], machines: [], canWrite: true, frozen: false });
    f.detectChanges();
    expect(text(f.nativeElement)).toContain('8 h à expliquer');
  });
});
