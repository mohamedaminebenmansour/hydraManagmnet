import { TestBed } from '@angular/core/testing';
import { LineProofComponent, proofDoor } from './line-proof.component';
import { Evidence } from './subcontract.api';

const proof = (o: Partial<Evidence> = {}): Evidence => ({ key: 'WORK:1', papers: 1, missing: null, more: 0,
  items: [{ what: '96 m3 sur le chantier', who: 'Chef A', day: '2026-12-30', note: 'accepté par Chef B', files: [{ name: 'trou.png', url: 'data:image/png;base64,iVBORw0KGgo=', image: true }] }], ...o });

describe('« Voir la preuve » (T434)', () => {
  it('never promises a paper that does not open', () => {
    expect(proofDoor(undefined)).toBeNull();
    expect(proofDoor(proof())).toEqual({ label: 'Voir la preuve', open: true, note: undefined });
    expect(proofDoor(proof({ missing: 'la photo' }))!.note).toBe('Il manque : la photo');
    expect(proofDoor(proof({ papers: 0, items: [], missing: 'ni bon signé, ni facture, ni reçu' }))).toEqual({ label: 'Pas de papier : ni bon signé, ni facture, ni reçu', open: false });
    expect(proofDoor(proof({ papers: 0, missing: 'seulement la fiche du jour' }))!.label).toMatch(/^Pas de papier/);
  });

  it('shows the picture, who and when, and what is missing', () => {
    const f = TestBed.createComponent(LineProofComponent);
    f.componentInstance.show('Fouille', proof({ missing: 'sa signature', more: 3 }));
    f.detectChanges();
    const text = f.nativeElement.textContent.replace(/\s+/g, ' ');
    expect(text).toContain('Chef A · 30/12/2026 · accepté par Chef B');
    expect(text).toContain('Il manque : sa signature.');
    expect(text).toContain('3 autres saisies');
    expect(f.nativeElement.querySelectorAll('a img').length).toBe(1);
    f.destroy();
  });
});
