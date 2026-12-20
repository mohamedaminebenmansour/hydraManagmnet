import { TestBed } from '@angular/core/testing';
import { TreeGridComponent, TreeRow } from '@app/shared/list/tree-grid.component';
import { FlowLine, FlowNode } from './flow.api';
import { Below, range, rowsOf, stepWords, todoText } from './flow-rows';

const node = (key: string, amount: number, children: FlowNode[] = []): FlowNode => ({ key, label: key, amount, proven: amount / 2, operations: 1, todo: 0, children });
const line = (label: string): FlowLine => ({ movementId: label, number: 'OP-1', date: '2026-02-03', branch: 'OUT', label, partyName: null, projectName: null, nature: null,
  fromName: 'BQ-1', toName: null, amount: 40, shared: false, proof: 'NONE', todo: ['PROOF'] });
const below = (b: Partial<Below>): Below => ({ nodes: [], lines: [], total: 0, busy: false, failed: false, ...b });

describe('« Où va l\'argent » (T28)', () => {
  const roots = [node('IN', 1000, [node('IN/REAL', 1000)]), node('OUT', 200, [node('OUT/REAL', 150), node('OUT/BACK', 50)])];

  it('shows only what is open, with the share of the level above', () => {
    expect(rowsOf(roots, new Map(), new Set()).map(r => r.key)).toEqual(['IN', 'OUT']);
    const rows = rowsOf(roots, new Map([['OUT/REAL', below({ nodes: [node('OUT/REAL/a', 30)], total: 1 })]]), new Set(['OUT', 'OUT/REAL']));
    expect(rows.map(r => [r.key, r.level, r.share])).toEqual([['IN', 1, null], ['OUT', 1, null], ['OUT/REAL', 2, 75], ['OUT/REAL/a', 3, 20], ['OUT/BACK', 2, 25]]);
    expect(rows[2].proven).toBe(50);
  });

  it('never shows a share of nothing, or a negative one', () => {
    const rows = rowsOf([node('OUT', 0, [node('OUT/REAL', -50), node('OUT/BACK', 50)])], new Map(), new Set(['OUT']));
    expect(rows.slice(1).map(r => [r.share, r.proven])).toEqual([[null, null], [null, 50]]);
  });

  it('says when there is more, when it loads and when it failed', () => {
    const open = new Set(['OUT', 'OUT/REAL']);
    expect(rowsOf(roots, new Map(), open).find(r => r.key === 'OUT/REAL')?.busy).toBeTrue();
    const more = rowsOf(roots, new Map([['OUT/REAL', below({ lines: [line('Gasoil')], total: 51 })]]), open);
    expect(more.find(r => r.kind === 'line')?.sub).toBe('03/02/2026 · OP-1 · BQ-1');
    expect(more.find(r => r.kind === 'more')?.label).toContain('50 restants');
    expect(rowsOf(roots, new Map([['OUT/REAL', below({ failed: true })]]), open).some(r => r.kind === 'failed')).toBeTrue();
  });

  it('turns a period into days; nothing chosen is this year', () => {
    const now = new Date(2026, 0, 15);
    expect(range(undefined, undefined, undefined, now)).toEqual({ from: '2026-01-01', to: '2026-12-31' });
    expect(range('LAST_MONTH', undefined, undefined, now)).toEqual({ from: '2025-12-01', to: '2025-12-31' });
    expect(range('MONTH', undefined, undefined, new Date(2028, 1, 3))).toEqual({ from: '2028-02-01', to: '2028-02-29' });
    expect(range('DATES', '2026-03-01', undefined, now)).toEqual({ from: '2026-03-01' });
    expect(range('ALL', '2026-03-01', undefined, now)).toEqual({});
  });

  it('says in words what is missing and what each step proves', () => {
    expect(todoText(['PROOF'])).toBe('Il manque la preuve.');
    expect(todoText(['PROOF', 'NATURE', 'PARTY'])).toBe('Il manque la preuve, la nature et le tiers.');
    const step = { id: 'x', title: 'BQ-1', date: '2026-02-04', amount: -40 };
    expect(stepWords({ ...step, kind: 'BANK', state: 'OK' }, 'OUT')).toEqual({ what: 'Sort de la banque', state: { label: 'Vu en banque le 04/02/2026', tone: 'ok' } });
    expect(stepWords({ ...step, kind: 'BOX', amount: 40, state: 'WAIT' }, 'TRANSFER').state?.label).toBe('Pas encore reçu');
  });

  it('opens, closes and moves with the keyboard', () => {
    const f = TestBed.createComponent(TreeGridComponent);
    const rows = rowsOf(roots, new Map(), new Set(['OUT']));
    f.componentRef.setInput('rows', rows);
    f.componentRef.setInput('label', 'Argent');
    const toggled: TreeRow[] = [];
    f.componentInstance.toggle.subscribe(r => toggled.push(r));
    f.detectChanges();
    document.body.appendChild(f.nativeElement);
    const tr = () => [...f.nativeElement.querySelectorAll('tbody tr')] as HTMLElement[];
    const press = (i: number, key: string) => { tr()[i].dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true })); f.detectChanges(); };
    tr()[0].focus();
    press(0, 'ArrowRight');
    expect(toggled.map(r => r.key)).toEqual(['IN']);
    press(0, 'End');
    expect(document.activeElement).toBe(tr()[3]);
    press(3, 'ArrowLeft');                                  // closed already: goes up to « OUT »
    expect(document.activeElement).toBe(tr()[1]);
    expect(tr()[1].getAttribute('aria-expanded')).toBe('true');
    expect(tr()[2].getAttribute('aria-level')).toBe('2');
    f.nativeElement.remove();
  });
});
