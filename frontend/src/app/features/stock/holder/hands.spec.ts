import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { ContractHandsComponent } from '@app/features/subcontract/contract-hands.component';
import { HandsComponent } from './hands.component';
import { HandsDetail, HandsRow, handsSentence, lendSentence, toLaySentence } from './hands.api';

const row = (over: Partial<HandsRow> = {}): HandsRow => ({
  holderId: 'h', partyId: 'p', party: 'ST-A', projectId: 's', project: 'PRJ-A', itemId: 'i', item: 'Tube DE 110', unit: 'ML', received: 600, returned: 40, explained: 0, laid: 540, laidUntil: '2026-12-20', toExplain: 20,
  state: 'LEFT', ...over,
});

describe('T144 what he has in his hands', () => {
  beforeEach(() => TestBed.configureTestingModule({
    providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), MessageService, { provide: AuthService, useValue: { can: () => true } },
      { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: 'h' })) } }],
  }));

  it('never accuses: it says what the gap may be, and says when it cannot compare', () => {
    expect(handsSentence(row())).toContain('20 ML ni posés, ni rendus : encore chez lui, en chutes, ou perdus.');
    expect(handsSentence(row({ toExplain: -10 }))).toContain('10 ML de plus');
    expect(handsSentence(row({ toExplain: null, laid: null, state: 'UNKNOWN' }))).toContain('On ne peut pas encore comparer');
  });

  it('reads what he holds against what is left to lay, and asks about a loan (T41)', () => {
    const d = (over: Partial<HandsDetail> = {}): HandsDetail => ({ itemId: 'i', works: [], toLay: 460, tooMuch: 0, lends: [], ...over });
    expect(toLaySentence(row(), d())).toBe('Il lui reste 460 ML à poser sur son contrat. Ce qu\'il a peut encore servir, et il lui en faudra 440 de plus.');
    expect(toLaySentence(row(), d({ toLay: 5, tooMuch: 15 }))).toContain('15 ML de trop, à reprendre');
    expect(toLaySentence(row(), d({ toLay: 0, tooMuch: 20 }))).toBe('Il n\'a plus rien à poser ici : ces 20 ML sont à reprendre ou à expliquer.');
    expect(toLaySentence(row({ toExplain: null }), d({ toLay: null }))).toBe('');
    expect(lendSentence(row(), { party: 'ST-B', quantity: 30 })).toBe('ST-B a posé 30 ML de plus que reçu, sur ce chantier. Un prêt entre eux ?');
    expect(lendSentence(row({ toExplain: -30 }), { party: 'ST-B', quantity: 20 })).toBe('ST-B a 20 ML à expliquer, sur ce chantier. Un prêt entre eux ?');
  });

  it('shows the sum, and only the acts the person may do', () => {
    const f = TestBed.createComponent(HandsComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/stock/holders/h').flush({ id: 'h', partyId: 'p', party: 'ST-A', projectId: 's', project: 'PRJ-A', rows: [row({ tolerance: 2 })], details: [{ itemId: 'i', toLay: 460, tooMuch: 0, lends: [], works: [{ contractId: 'c', contract: 'CT-1', article: 'Pose', unit: 'ML', contracted: 1000, quantity: 540, perUnit: 1, laid: 540, until: '2026-12-20' }] }], acts: [], stores: [{ id: 'd', name: 'Dépôt' }], toConfirm: 0, canReturn: true,
      canExplain: false, canWriteNeed: false });
    f.detectChanges();
    const text = f.nativeElement.textContent as string;
    expect(text).toContain('À expliquer');
    expect(text).toContain('Reprendre');
    expect(text).toContain('Contrat CT-1');
    expect(text).toContain('chiffre de l\'entreprise');
    expect(f.nativeElement.querySelectorAll('.acts hydra-button').length).toBe(1);
  });

  it('a loan between two is written once, from the page of the one who laid too much too (T445)', () => {
    const f = TestBed.createComponent(HandsComponent), http = TestBed.inject(HttpTestingController);
    f.detectChanges();
    http.expectOne('/api/stock/holders/h').flush({ id: 'h', partyId: 'p', party: 'ST-A', projectId: 's', project: 'PRJ-A', rows: [row({ toExplain: -30, state: 'OVER' })],
      details: [{ itemId: 'i', toLay: 0, tooMuch: null, works: [], lends: [{ holderId: 'h2', party: 'ST-B', quantity: 50 }] }], acts: [], stores: [], toConfirm: 0, canReturn: true, canExplain: false, canWriteNeed: false,
      others: [{ id: 'p2', name: 'ST-B' }] });
    f.detectChanges();
    const press = (label: string) => { Array.from(document.querySelectorAll('button')).find(b => b.textContent!.trim() === label)!.click(); f.detectChanges(); };
    press('C\'est un prêt : l\'écrire');
    expect(document.body.textContent).toContain('Quitte le compte de ST-B');
    press('Enregistrer');
    const call = http.expectOne('/api/stock/holders/h2/acts');
    (call.request.body as FormData).forEach((v, k) => { if (k === 'act') void (v as Blob).text().then(t => expect(JSON.parse(t)).toEqual(jasmine.objectContaining({ kind: 'LENT', toPartyId: 'p', quantity: 30 }))); });
    call.flush({ message: 'Il n\'a que 10 de ce matériel à son nom.' }, { status: 409, statusText: 'x' });
    f.detectChanges();
    expect(document.body.textContent).toContain('Il n\'a que 10');
    f.destroy();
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
