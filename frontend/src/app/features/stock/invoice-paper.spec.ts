import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageService } from 'primeng/api';
import { InvoicePaperComponent } from './invoice-paper.component';

describe('« Joindre la facture » (T362)', () => {
  it('sends the PDF from the page of the invoice, never before a file is chosen', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const f = TestBed.createComponent(InvoicePaperComponent), http = TestBed.inject(HttpTestingController);
    f.componentRef.setInput('invoiceId', 'f1');
    let joined = 0;
    f.componentInstance.joined.subscribe(() => joined++);
    f.detectChanges();
    const c = f.componentInstance as unknown as { file: { set(x: File | null): void }; save(): void };
    c.save();
    http.expectNone('/api/factures/f1/file');
    c.file.set(new File(['%PDF'], 'facture.pdf', { type: 'application/pdf' }));
    c.save();
    const call = http.expectOne('/api/factures/f1/file');
    expect(((call.request.body as FormData).get('file') as File).name).toBe('facture.pdf');
    call.flush({ linked: true });
    expect(joined).toBe(1);
    f.destroy();
  });
});
