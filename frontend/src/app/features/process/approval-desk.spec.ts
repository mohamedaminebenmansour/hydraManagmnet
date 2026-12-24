import { provideZoneChangeDetection } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { ProcessService } from '@app/core/services/process.service';
import { ApprovalDesk } from '@app/core/models/process.model';
import { ApprovalDeskComponent } from './approval-desk.component';

/** T138 step 5: the approval page changed its look, not its rules. */
describe('Approval page (T138)', () => {
  const desk = { stepInstanceId: 's1', instanceId: 'i1', currentStepName: 'Contrôler', currentStepRole: 'FINANCE', requiresAttachment: false, movementId: null,
    movementLabel: 'Situation 1', movementStatus: 'DRAFT', assessedAmount: 900, claimedAmount: 1000, varianceAmount: 100, varianceReason: 'Reste à faire',
    partyName: 'ST-1', partyType: 'SUB', projectName: 'PRJ-B', hasAttachment: false, canComplete: true, canReject: true, steps: [], said: [] } as unknown as ApprovalDesk;

  function open(change: Partial<ApprovalDesk>) {
    const service = { getApprovalDesk: () => of({ ...desk, ...change }), complete: jasmine.createSpy('complete').and.returnValue(of({})), reject: jasmine.createSpy('reject').and.returnValue(of({})) };
    TestBed.configureTestingModule({ providers: [provideZoneChangeDetection(), provideRouter([{ path: '**', children: [] }]), provideHttpClient(), provideHttpClientTesting(), MessageService,
      { provide: ProcessService, useValue: service }, { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ stepInstanceId: 's1' }) } } }] });
    const f = TestBed.createComponent(ApprovalDeskComponent);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    const button = (name: string) => Array.from(el.querySelectorAll('button')).find(b => b.textContent!.trim() === name);
    return { service, el, button };
  }

  it('says who, how much and the gap; « Approuver » sends this step', () => {
    const { service, el, button } = open({});
    for (const words of ['ST-1', 'PRJ-B', '900,000', '1 000,000', 'Reste à faire', 'À votre action']) expect(el.textContent!.replace(/\s/g, ' ')).toContain(words);
    button('Approuver')!.click();
    expect(service.complete).toHaveBeenCalledOnceWith('i1', 's1', {});
  });

  it('a missing required paper stops « Approuver », not « Rejeter »', () => {
    const { button } = open({ requiresAttachment: true });
    expect(button('Approuver')!.disabled).toBeTrue();
    expect(button('Rejeter')!.disabled).toBeFalse();
  });

  it('own request: only « Rejeter »; somebody else’s turn: no button', () => {
    expect(open({ canComplete: false }).button('Approuver')).toBeUndefined();
    TestBed.resetTestingModule();
    const { el, button } = open({ canComplete: false, canReject: false });
    expect(button('Rejeter')).toBeUndefined();
    expect(el.textContent).toContain('Lecture seule');
  });

  it('no gap is a word, not « +0,000 »', () => {
    expect(open({ varianceAmount: 0 }).el.textContent).toContain('Aucun');
  });
});
