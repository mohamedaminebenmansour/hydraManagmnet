import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { HisProposal, HisProposalsComponent } from './his-proposals.component';

/** T384: one press and it counts; a no takes a reason of the list; nothing waits = nothing shown. */
describe('What the subcontractors propose', () => {
  const team: HisProposal = { id: 'p1', projectId: 's', contractId: 'c', company: 'ST-A', kind: 'TEAM', day: '2026-12-24', team: [{ trade: 'Maçon', count: 2, hours: 8 }], machines: [{ name: 'Pelle', count: 1, hours: 0, idle: 'BREAKDOWN' }], problem: null, note: null };

  function open(list: HisProposal[] | number) {
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(HisProposalsComponent), http = TestBed.inject(HttpTestingController), read = http.expectOne('/api/sub-proposals');
    if (typeof list === 'number') read.flush(null, { status: list, statusText: 'x' }); else read.flush(list);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const press = (label: string) => { (Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!).click(); f.detectChanges(); };
    return { f, http, el, press };
  }

  it('says what he says, and one press counts it', () => {
    const { f, http, el, press } = open([team]);
    let counted = 0;
    f.componentInstance.counted.subscribe(() => counted++);
    expect(el.textContent).toContain('2 Maçon, 8 h');
    expect(el.textContent).toContain('1 Pelle, en panne');
    press('Oui, c\'est juste');
    const sent = http.expectOne('/api/sub-proposals/p1/answer');
    expect(sent.request.body.accepted).toBeTrue();
    sent.flush(null);
    expect(counted).toBe(1);
  });

  it('takes a reason for a no, and the line goes', () => {
    const { f, http, el, press } = open([team]);
    press('Non');
    press('Pas vu sur le chantier');
    const sent = http.expectOne('/api/sub-proposals/p1/answer');
    expect(sent.request.body).toEqual(jasmine.objectContaining({ accepted: false, reason: 'ABSENT' }));
    sent.flush(null);
    f.detectChanges();
    expect(el.textContent!.trim()).toBe('');
  });

  it('shows nothing without a proposal or without this part of HYDRA, and says a fault', () => {
    expect(open([]).el.textContent!.trim()).toBe('');
    TestBed.resetTestingModule();
    expect(open(403).el.textContent!.trim()).toBe('');
    TestBed.resetTestingModule();
    expect(open(500).el.textContent).toContain('Impossible de lire');
  });
});
