import { newPart, pkOf, pkSay, placeSay, stretchSay } from './stretch-words';

describe('A place on a line, in the words of the site (T360)', () => {
  const points = [{ label: 'P1', pk: 0 }, { label: 'P2', pk: 100 }, { label: 'P3', pk: 300 }];
  it('says points and metres after them, and reads them back', () => {
    expect([pkSay(1352), placeSay(points, 100), placeSay(points, 140)]).toEqual(['1+352', 'P2', 'P2 + 40 m']);
    expect([pkOf(points, 'P2', '40'), pkOf(points, 'P2', ''), pkOf(points, 'P3', '9'), pkOf(points, 'P2', 'x'), pkOf(points, 'P9', '')]).toEqual([140, 100, 300, null, null]);
    expect(stretchSay([{ id: 'l1', name: 'T1', points, steps: [], seen: [] }], { lineId: 'l1', step: 'Pose', fromPk: 0, toPk: 140 })).toBe('T1 — Pose : de P1 à P2 + 40 m (140 m)');
  });
  it('takes out of a quantity the share of the metres already counted, never below zero', () => {
    expect([newPart(100, 100, 60), newPart(50, 100, 50), newPart(100, 100, 120), newPart(100, 0, 0), newPart(null, 10, 5)]).toEqual([40, 25, 0, 100, null]);
  });
});
