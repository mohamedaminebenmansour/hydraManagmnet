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

describe('One delivery (T129)', () => {
  let api: jasmine.SpyObj<PurchaseService>;
  const page = () => { const f = TestBed.createComponent(BlDetailComponent); f.detectChanges(); return f; };
  beforeEach(() => {
    api = jasmine.createSpyObj<PurchaseService>('PurchaseService', ['getBl', 'postBl', 'cancelBl']);
    TestBed.configureTestingModule({ providers: [provideRouter([]), MessageService, { provide: PurchaseService, useValue: api }, { provide: DocumentService, useValue: {} },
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
});
