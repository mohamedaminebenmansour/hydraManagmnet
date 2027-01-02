import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { moneyProofs } from './money-proofs';

describe('« Voir la preuve » on a line of money (T452)', () => {
  beforeEach(() => TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] }));

  it('asks each line once, and never promises a paper that is not there', () => {
    const proofs = TestBed.runInInjectionContext(() => moneyProofs()), http = TestBed.inject(HttpTestingController);
    expect(proofs.door('a')).toBeNull();
    proofs.ask('invoices', ['a', 'b', 'a']);
    http.expectOne('/api/evidence/invoices?ids=a,b').flush([
      { key: 'a', papers: 1, missing: null, more: 0, items: [] },
      { key: 'b', papers: 0, missing: 'la facture est saisie sans son papier', more: 0, items: [] },
    ]);
    expect(proofs.door('a')).toEqual({ label: 'Voir la preuve', open: true, note: undefined });
    expect(proofs.door('b')).toEqual({ label: 'Pas de papier : la facture est saisie sans son papier', open: false });
    proofs.ask('invoices', ['a', 'b']);
    http.verify();
  });

  it('asks again after an error', () => {
    const proofs = TestBed.runInInjectionContext(() => moneyProofs()), http = TestBed.inject(HttpTestingController);
    proofs.ask('operations', ['a']);
    http.expectOne(r => r.url === '/api/evidence/operations').flush(null, { status: 500, statusText: 'x' });
    proofs.ask('operations', ['a']);
    http.expectOne(r => r.url === '/api/evidence/operations').flush([]);
    expect(proofs.door('a')).toBeNull();
    http.verify();
  });
});
