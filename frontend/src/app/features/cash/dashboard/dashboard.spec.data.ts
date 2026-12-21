import { CompanyBoard, SiteBoard } from './dashboard.api';

/** Invented figures for the dashboard tests (SOC-A, PRJ-A, PRJ-B). */
export const CompanyComponentHarness = {
  board: (o: Partial<CompanyBoard> = {}): CompanyBoard => ({
    today: '2026-12-20', sentence: ['Argent disponible : 73 000,000 TND.', 'Aucune décision ne vous attend.'], part: false,
    money: { available: 73000, banks: 73000, boxes: 0, road: 0, accountsBefore: 60000, beforeDay: '2026-11-30', oldestBank: 'BQ-1', oldestStatement: '2026-12-15', countFirst: false },
    month: { from: '2026-12-01', to: '2026-12-20', beforeFrom: '2026-11-01', beforeTo: '2026-11-20', in: 100000, inBefore: 60000, out: 80000, outBefore: 70000 },
    toPay: { amount: 12000, invoices: 3, late: 1 }, watch: { red: 1, orange: 2 }, decisions: [], decisionCount: 0,
    sites: [
      { id: 'b', name: 'PRJ-B', client: null, market: null, committed: 0, cost: 0, in: 0, out: 30000, balance: -30000, alert: true, snoozed: false },
      { id: 'a', name: 'PRJ-A', client: 'MO-A', market: 400000, committed: 80000, cost: 80000, in: 160000, out: 80000, balance: 80000, alert: false, snoozed: false },
    ],
    siteLimit: 20000, seesCost: true,
    low: { amount: 41000, week: 4, from: '2027-01-11', state: 'NEAR', minimum: 30000, weekOut: 12500 }, weeks: [], ...o,
  }),
  site: (o: Partial<SiteBoard> = {}): SiteBoard => ({
    id: 'p1', name: 'PRJ-A', client: 'MO-A', status: 'ACTIF', today: '2026-12-20', sentence: ['Engagé : 20 % du marché.'], seesCost: true, seesMoney: true,
    market: 400000, committed: 80000, committedPercent: 20, cost: 80000, in: 160000, out: 80000, advanced: 7000, balance: 80000,
    from: '2026-12-01', beforeFrom: '2026-11-01', beforeTo: '2026-11-20', inMonth: 100000, inBefore: 60000, outMonth: 80000, outBefore: 0,
    months: [{ month: '2026-11', in: 60000, out: 0, net: 60000, running: 60000 }, { month: '2026-12', in: 100000, out: 80000, net: 20000, running: 80000 }],
    alert: false, siteLimit: 20000, ...o,
  }),
};
