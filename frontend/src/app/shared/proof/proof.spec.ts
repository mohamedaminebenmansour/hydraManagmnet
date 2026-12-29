import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HeldByComponent } from './held-by.component';
import { PaidWorkComponent } from './paid-work.component';
import { ProofSheetComponent } from './proof-sheet.component';
import { HeldBy, Proof, ProofSheet, proofText } from './proof.api';

const proof = (p: Partial<Proof>): Proof => ({ entryId: 'e1', day: '2026-12-01', quantity: 100, who: 'Personne A', accepted: 'Personne B', place: null, back: false, changed: null, photos: [], opens: true, problems: [], ...p });

/** docs/modules/proof/README.md PV1 to PV8. */
describe('Preuves du chantier', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });
  const sheet = (s: Partial<ProofSheet>) => {
    const f = TestBed.createComponent(ProofSheetComponent);
    f.componentRef.setInput('kind', 'ATTACHMENT');
    f.componentRef.setInput('paper', 'p1');
    f.detectChanges();
    http.expectOne('/api/dossiers/ATTACHMENT/p1/proofs').flush({ state: 'FIXED', lines: [], changed: 0, more: 0, ...s });
    f.detectChanges();
    return f;
  };

  it('a line says its quantity, what the site proves and what is missing (PV6)', () => {
    const el = sheet({ lines: [{ label: 'Pose', unit: 'ml', quantity: 130, proved: 100, without: 30, proofs: [proof({ place: 'Conduite A : de R1 à R2', problems: [{ id: 't1', text: 'Rocher', open: true }] })] }] }).nativeElement as HTMLElement;
    expect(el.textContent).toContain('30 ml sans preuve au total');
    expect(el.textContent).toContain('Conduite A : de R1 à R2');
    expect(el.textContent).toContain('Sans photo');
    expect(Array.from(el.querySelectorAll('a')).map(a => a.getAttribute('href'))).toEqual(['/tickets/t1', '/terrain/e1']);
  });

  it('a correction is said, never hidden (PV4)', () => {
    const el = sheet({ changed: 1, lines: [{ label: 'Pose', unit: 'ml', quantity: 60, proved: 60, without: null, proofs: [proof({ back: true, quantity: -100 }), proof({ entryId: 'e2', changed: 'Corrigée depuis : 60 au lieu de 100.' })] }] }).nativeElement as HTMLElement;
    expect(el.textContent).toContain('1 saisie de ce papier a été corrigée depuis.');
    expect(el.textContent).toContain('−100 ml');
    expect(el.textContent).toContain('Corrigée depuis : 60 au lieu de 100.');
  });

  it('more accepted than asked is explained, not hidden', () => {
    const el = sheet({ lines: [{ label: 'Pose', unit: 'ml', quantity: 10, proved: 100, without: null, proofs: [proof({})] }] }).nativeElement as HTMLElement;
    expect(el.textContent).toContain('Le chantier a accepté plus que ce papier');
    expect(el.textContent).toContain('Personne A, accepté par Personne B');
  });

  it('a draft shows what it would hold (T366)', () => {
    const el = sheet({ state: 'NOT_YET', lines: [{ label: 'Pose', unit: 'ml', quantity: 150, proved: 140, without: 10, proofs: [proof({ place: 'T1 : de P1 à P2', photos: ['/api/f/1'] })] }] }).nativeElement as HTMLElement;
    expect(el.textContent).toContain("voici ce que ce papier prouverait aujourd'hui.");
    expect(el.textContent).toContain('T1 : de P1 à P2');
  });

  it('the payment says the metres it pays, the photos on one press (T366)', () => {
    const f = TestBed.createComponent(PaidWorkComponent), el = f.nativeElement as HTMLElement;
    f.componentRef.setInput('movementId', 'm1');
    f.detectChanges();
    http.expectOne('/api/cash/movements/m1/work').flush([{ id: 'a2', number: 2, end: '2026-12-20', contractId: 'c1', reference: 'CT-1', lines: [{ designation: 'Pose', unit: 'ml', quantity: 140, after: 200 }] }]);
    f.detectChanges();
    expect(el.textContent).toContain('Le travail payé : attachement n°2');
    expect(el.textContent).toContain('140 ml');
    el.querySelector<HTMLButtonElement>('button')!.click();
    f.detectChanges();
    http.expectOne('/api/dossiers/ATTACHMENT/a2/proofs');
    expect(el.querySelector('a')!.getAttribute('href')).toBe('/api/subcontracts/attachments/a2/paper.pdf');
  });

  it('five entries first, the others on one press', () => {
    const f = sheet({ lines: [{ label: 'Pose', unit: 'ml', quantity: 7, proved: 7, without: null, proofs: Array.from({ length: 7 }, (_, i) => proof({ entryId: 'e' + i })) }] });
    const el = f.nativeElement as HTMLElement;
    expect(el.querySelectorAll('li').length).toBe(5);
    el.querySelector('button')!.click();
    f.detectChanges();
    expect(el.querySelectorAll('li').length).toBe(7);
  });

  it('a paper from before the lists says it has none (PV5)', () => {
    expect((sheet({ state: 'BEFORE' }).nativeElement as HTMLElement).textContent).toContain("il n'a pas de liste");
    expect(proofText({ proofs: 2, proved: 130, unit: 'ml' })).toBe('2 saisies du chantier pour ce papier : 130 ml.');
    expect(proofText({ proofs: 0, proved: 0, unit: 'ml' })).toBe('');
  });

  it('an entry names the papers that count it, and those a correction will not change (PV8)', () => {
    const f = TestBed.createComponent(HeldByComponent);
    f.componentRef.setInput('entry', 'e1');
    f.detectChanges();
    http.expectOne('/api/field-entries/e1/papers').flush([
      { kind: 'ATTACHMENT', id: 'a1', number: 2, party: 'ST-1', before: false }, { kind: 'BILL', id: 'b1', number: 1, party: null, before: true }] satisfies HeldBy[]);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement;
    expect(el.textContent).toContain("l'attachement n°2 (ST-1)");
    expect(el.textContent).toContain('Ce papier ne change pas');
    expect(Array.from(el.querySelectorAll('a')).map(a => a.getAttribute('href'))).toEqual(['/dossier/attachement/a1', '/dossier/decompte/b1']);
  });
});
