import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { DocumentService } from '@app/core/services/document.service';
import { PurchaseService } from '@app/core/services/purchase.service';
import { AskService } from '@app/shared/ui/ask.service';
import { BlDetailComponent } from './bl-detail.component';

const BL = { id: 'b1', reference: null, status: 'DRAFT', projectName: 'Chantier A', bcReference: 'BC-1', locationName: 'Dépôt', receivedAt: null, documentId: null,
  lines: [{ id: 'l1', itemName: 'Tuyau', qtyReceived: 12.5, uom: 'ML' }] };

describe('One delivery (T131)', () => {
  let api: jasmine.SpyObj<PurchaseService>;
  const page = () => { const f = TestBed.createComponent(BlDetailComponent); f.detectChanges(); return f; };
  beforeEach(() => {
    api = jasmine.createSpyObj<PurchaseService>('PurchaseService', ['getBl', 'postBl', 'cancelBl']);
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), MessageService, { provide: PurchaseService, useValue: api }, { provide: DocumentService, useValue: {} },
      { provide: AuthService, useValue: { can: () => true, me: () => null } }, { provide: ActivatedRoute, useValue: { snapshot: { paramMap: new Map([['id', 'b1']]) } } }] });
  });

  it('writes the quantity the French way, with its unit', () => {
    api.getBl.and.returnValue(of(BL as never));
    expect(page().nativeElement.textContent).toContain('12,5 ML');
  });

  it('a delivery that cannot be read says so, with a second try, and is never an empty page', () => {
    api.getBl.and.returnValue(of(null));
    const f = page();
    expect(f.nativeElement.textContent).toContain('Impossible de charger cette livraison.');
    api.getBl.and.returnValue(of(BL as never));
    f.nativeElement.querySelector('hydra-error button').click();
    f.detectChanges();
    expect(f.nativeElement.textContent).toContain('Tuyau');
  });

  it('asks before a draft is given up', async () => {
    api.getBl.and.returnValue(of(BL as never));
    const asked = page().componentInstance.cancel();
    TestBed.inject(AskService).reply(false);
    await asked;
    expect(api.cancelBl).not.toHaveBeenCalled();
  });

  it('the paper, the count and the refusal are said, with the two presses that close them (T143)', () => {
    api.getBl.and.returnValue(of({ ...BL, status: 'POSTED' } as never));
    const f = page();
    TestBed.inject(HttpTestingController).expectOne('/api/receptions/b1').flush({ deliveredOn: '2026-12-20', typedAt: '2026-12-21T08:00:00Z', typedBy: 'Chef A', signer: 'SUB', signerParty: 'ST-A', signerName: null,
      place: 'Chez ST-A', toConfirm: true, canConfirm: true, waitsForOther: false, confirmedBy: null, confirmedAt: null, missing: true, canClaim: true, claimNote: null, claimedBy: null, claimedAt: null,
      lines: [{ id: 'l1', item: 'Tuyau', uom: 'ML', onPaper: 100, counted: 98, refused: 3, reason: 'Cassés', accepted: 95, missing: 5, shares: [{ place: 'Chez ST-A', quantity: 95 }] }] });
    f.detectChanges();
    const said = f.nativeElement.textContent;
    for (const t of ['À confirmer par nous', 'Confirmer la livraison', 'C\'est réclamé', 'Sur le bon 100 · compté 98 · refusé 3 (Cassés)', '5 ML à réclamer', '95 ML', 'Chez ST-A']) expect(said).toContain(t);
  });
});
