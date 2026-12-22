import { ACTIONS, ENTITIES, actionLook, detailText, entityLook, readable } from './audit-words';

const flat = (s: string) => s.replace(/[\s\u00a0\u202f]+/g, ' ');

describe("Journal d'activité: words", () => {
  it('no code reaches the screen: every label is French words', () => {
    for (const label of [...Object.values(ACTIONS), ...Object.values(ENTITIES).map(e => e.label)]) {
      expect(label).not.toMatch(/_|[A-Z]{6,}/);
      expect(label.length).toBeGreaterThan(2);
    }
    expect(actionLook('FOLDER_ACCESS_SEEDED').label).toBe('Accès aux dossiers préparés');
    expect(entityLook('cash_movement').label).toBe('Opération');
  });

  it('a code nobody translated stays readable', () => {
    expect(readable('STOCK_NEW_ACT')).toBe('Stock new act');
    expect(actionLook('STOCK_NEW_ACT').label).toBe('Stock new act');
    expect(actionLook(null).label).toBe('—');
  });

  it('the same act has the same look; undoing a match is not a success', () => {
    expect(actionLook('STOCK_BC_CANCELLED').color).toBe('var(--hy-bad)');
    expect(actionLook('CASH_MOVEMENT_POSTED').color).toBe('var(--hy-ok)');
    expect(actionLook('LOGIN_FAILURE').color).toBe('var(--hy-bad)');
    for (const code of ['BANK_LINE_UNMATCHED', 'USER_DEACTIVATED', 'PROJECT_ROLE_UNASSIGNED', 'SUB_CHARGE_UNLINKED']) {
      expect(actionLook(code).color).withContext(code).not.toBe('var(--hy-ok)');
      expect(actionLook(code).icon).withContext(code).not.toBe('pi-plus-circle');
    }
  });

  it('details: facts in words, no JSON, no technical id', () => {
    expect(flat(detailText('{"type":"IN","toPot":"54e07e8c-4561-46e8-a55c-f7b542c6edb6","amount":120000.000,"number":"OP-2026-0001"}')))
      .toBe('N° OP-2026-0001 · Montant : 120 000,000 TND');
    expect(detailText('{"grants": 39}')).toBe('Accès donnés : 39');
    expect(detailText('{"absentUntil":"2026-12-29"}')).toBe("Absent jusqu'au : 29/12/2026");
    expect(detailText('{"name":"54e07e8c-4561-46e8-a55c-f7b542c6edb6"}')).toBe('');
    expect(detailText('{"projectId":"x"}')).toBe('');
    expect(detailText('{broken')).toBe('');
    expect(detailText('Texte simple')).toBe('Texte simple');
    expect(detailText(null)).toBe('');
  });
});
