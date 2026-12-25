import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { ContractHandsComponent } from '@app/features/subcontract/contract-hands.component';
import { HandsComponent } from './hands.component';
import { HandsRow, handsSentence } from './hands.api';

const row = (over: Partial<HandsRow> = {}): HandsRow => ({
  holderId: 'h', partyId: 'p', party: 'ST-A', projectId: 's', project: 'PRJ-A', itemId: 'i', item: 'Tube DE 110', unit: 'ML', received: 600, returned: 40, explained: 0, laid: 540, laidUntil: '2026-12-20', toExplain: 20,
  state: 'LEFT', ...over,
});

describe('T144 what he has in his hands', () => {
  beforeEach(() => TestBed.configureTestingModule({
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService, { provide: AuthService, useValue: { can: () => true } },
      { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'h' }) } } }],
  }));

  it('never accuses: it says what the gap may be, and says when it cannot compare', () => {
    expect(handsSentence(row())).toContain('20 ML ni posés, ni rendus : encore chez lui, en chutes, ou perdus.');
    expect(handsSentence(row({ toExplain: -10 }))).toContain('10 ML de plus');
    expect(handsSentence(row({ toExplain: null, laid: null, state: 'UNKNOWN' }))).toContain('On ne peut pas encore comparer');
  });

  it('shows the sum, and only the acts the person may do', () => {
    const f = TestBed.createComponent(HandsComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/stock/holders/h').flush({ id: 'h', partyId: 'p', party: 'ST-A', projectId: 's', project: 'PRJ-A', rows: [row()], acts: [], stores: [{ id: 'd', name: 'Dépôt' }], toConfirm: 0, canReturn: true,
      canExplain: false, canWriteNeed: false });
    f.detectChanges();
    const text = f.nativeElement.textContent as string;
    expect(text).toContain('À expliquer');
    expect(text).toContain('Reprendre');
    expect(f.nativeElement.querySelectorAll('.acts hydra-button').length).toBe(1);
  });

  it('is on his account before he is paid, and silent when he has nothing of ours', () => {
    const f = TestBed.createComponent(ContractHandsComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('contract', 'c');
    f.detectChanges();
    http.expectOne('/api/subcontracts/c/hands').flush({ holderId: 'h', open: [row()], unknown: 0, materials: 1 });
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('20 ML à expliquer : Tube DE 110');
    f.componentRef.setInput('contract', 'd');
    f.detectChanges();
    http.expectOne('/api/subcontracts/d/hands').flush({ holderId: null, open: [], unknown: 0, materials: 0 });
    f.detectChanges();
    expect(f.nativeElement.textContent.trim()).toBe('');
  });
});
