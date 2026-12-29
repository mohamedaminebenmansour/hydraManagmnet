import { fifths, groundSay, groundsOf } from './ground-words';

describe('earth, rock and sand of a stretch (T369)', () => {
  const points = [{ label: 'P1', pk: 0, lat: null, lng: null }, { label: 'P2', pk: 100, lat: null, lng: null }];

  it('cuts five pieces that cover the stretch exactly', () => {
    expect(fifths(0, 100).map(p => p.to)).toEqual([20, 40, 60, 80, 100]);
    expect(fifths(3.5, 47.25)[0].from).toBe(3.5);
    expect(fifths(3.5, 47.25).at(-1)!.to).toBe(47.25);
    expect(fifths(10, 12).length).toBe(2);
    expect(fifths(10, 10.4)).toEqual([{ from: 10, to: 10.4 }]);
  });

  it('sends one word for all, or piece by piece, and the sand where the rock is', () => {
    expect(groundsOf('EARTH', 0, 100, new Set(), false)).toEqual([{ kind: 'EARTH', from: 0, to: 100 }]);
    expect(groundsOf('ROCK', 0, 100, new Set(), true).map(g => g.kind)).toEqual(['ROCK', 'SAND']);
    const both = groundsOf('BOTH', 0, 100, new Set([2]), true), sum = (k: string) => both.filter(g => g.kind === k).reduce((a, g) => a + g.to - g.from, 0);
    expect([sum('EARTH'), sum('ROCK'), sum('SAND')]).toEqual([80, 20, 20]);
  });

  it('says where the rock is, and what nobody said', () => {
    const said = { earth: 40, rock: 20, sand: 20, pieces: [{ kind: 'ROCK' as const, from: 40, to: 60 }] };
    expect(groundSay(said, 100, points)).toBe('Terre 40 m · Rocher 20 m (de P1 + 40 m à P1 + 60 m) · Sable 20 m · 40 m sans terre ni rocher dit');
    expect(groundSay(null, 100, points)).toBe('');
  });
});
