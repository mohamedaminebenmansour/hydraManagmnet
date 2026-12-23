import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { MessageService } from 'primeng/api';
import { CostKeyDialogComponent } from './cost-key-dialog.component';
import { COST_KINDS, DraftShare, costDocLink, keyProblem, marketLook, placeLabel, splitEqually, sumPercent, toDraft, toRequest } from '@app/core/models/cost.model';

const line = (x: Partial<DraftShare>): DraftShare => ({ projectId: 'p1', where: 'SITE', articleKey: null, nature: 'DIVERS', percent: 100, ...x });
const siege = (id: string) => id === 'office';

describe('« Coûts par lot » (V1.7)', () => {
  it('splits in equal parts that always make exactly 100', () => {
    for (const n of [1, 2, 3, 7, 11]) {
      expect(sumPercent(splitEqually(n).map(percent => line({ percent })))).toBe(100);
    }
    expect(splitEqually(3)).toEqual([33.333333, 33.333333, 33.333334]);
  });

  it('says what is missing before saving', () => {
    expect(keyProblem([line({})], siege)).toBeNull();
    expect(keyProblem([line({ where: null })], siege)).toContain('lot');
    expect(keyProblem([line({ nature: null })], siege)).toContain('nature');
    expect(keyProblem([line({ percent: 60 }), line({ percent: 30 })], siege)).toContain('90 %');
  });

  it('opens the contract for the work of a subcontractor (D221)', () => {
    expect(costDocLink('SUBCONTRACT', 'c1')).toBe('/sous-traitants/c1');
    expect(COST_KINDS.map(k => k.value)).toContain('SUBCONTRACT');
  });

  it('never asks a lot for an office cost', () => {
    const office = line({ projectId: 'office', where: null });
    expect(keyProblem([office], siege)).toBeNull();
    expect(toRequest([office], siege)[0]).toEqual(jasmine.objectContaining({ place: 'COMPANY', lot: null }));
  });

  it('keeps the lot and the article between the server and the dialog', () => {
    const share = { projectId: 'p1', projectName: 'PRJ-B', place: 'LOT' as const, lot: 'Lot 2', articleKey: 'K', article: '2.1 — Tube', nature: 'MATERIAUX', percent: 100 };
    expect(toRequest([toDraft(share)], siege)[0]).toEqual({ projectId: 'p1', place: 'LOT', lot: 'Lot 2', articleKey: 'K', nature: 'MATERIAUX', percent: 100 });
  });

  it('shows the situation with a word, and nothing without a selling price', () => {
    expect(marketLook(null)).toBeNull();
    expect(marketLook(101)?.label).toBe('Dépasse le marché');
    expect(marketLook(90)?.label).toBe('À surveiller');
    expect(marketLook(0)?.label).toBe('Dans le marché');
    expect(placeLabel('SITE', null)).toBe('Frais de chantier');
  });

  it('keeps the lot of the first part when the expense is split', () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), MessageService] });
    const dialog = TestBed.createComponent(CostKeyDialogComponent).componentInstance;
    dialog.lines.set([line({ where: 'LOT:Lot 2', percent: 50 }), line({ where: 'OUT', percent: 50 })]);
    dialog.setProject(0, 'p1');                        // what the picker does when it appears
    expect(dialog.lines()[0].where).toBe('LOT:Lot 2');
    dialog.setProject(0, 'p2');
    expect(dialog.lines()[0].where).toBeNull();
  });
});
