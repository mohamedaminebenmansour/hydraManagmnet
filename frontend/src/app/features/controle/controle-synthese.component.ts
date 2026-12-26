import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { CtlAccount, CtlLine } from '@app/core/services/controle.service';
import { ControleStore } from './controle.store';
import { LinesTableComponent } from './lines-table.component';
import { csvAmount, downloadCsv, money, pct } from './controle-format';
import {
  FACTURE_LEVELS, FAMILLES_PAR_PROJET, FAMILLE_ORDER, FactureLevel, MOUVEMENTS_INTERNES,
  factureLevel, isFacturee, projectsOf, recapRubriques, sourceOf, sourcesOf,
} from './controle-groups';

type Tab = 'synthese' | 'recap';

/** Totals of a set of lines, on the Synthèse page rules. */
export interface SynthTotals {
  e: number;              // entrées (transfers excluded)
  d: number;              // sorties (transfers excluded)
  fact: number;           // sorties facturées
  nonFact: number;        // sorties non facturées
  byLevel: Record<FactureLevel, number>;
  alimIn: number;         // transfer lines: e
  alimOut: number;        // transfer lines: d
  n: number;
}

interface Card { acct: CtlAccount; t: SynthTotals; }
interface SourceGroup { source: string; cards: Card[]; }

/** One row of the « Dépenses par famille » table (level 1 famille, 2 rubrique, 3 project). */
interface TreeRow {
  level: 1 | 2 | 3;
  key: string;
  label: string;
  famille: string;
  rubrique: string;
  proj: string;
  t: SynthTotals;
  expandable: boolean;
  open: boolean;
  internal: boolean;
}

interface ProjNode { proj: string; t: SynthTotals; }
interface RubNode { rubrique: string; t: SynthTotals; projs: ProjNode[]; }
interface FamNode { famille: string; t: SynthTotals; rubs: RubNode[]; }

const famOf = (l: CtlLine) => l.famille || 'Non classé';
const rubOf = (l: CtlLine) => l.rubrique || l.article || '(sans rubrique)';

/** The lines panel under the tables (one existing lines table, filtered). */
interface Panel {
  key: string;
  title: string;
  preset: (l: CtlLine) => boolean;
  highlight?: (l: CtlLine) => boolean;
  highlightLabel?: string;
  note?: string;
}

/** One cell of the comparison: one project × one rubrique. */
interface RecapCell { proj: string; recap: number; hydra: number; ecart: number; diff: boolean; }
interface RecapRow { rubrique: string; cells: RecapCell[]; }

/** |écart| from 0,0005 (half a millime) is an écart. */
const isDiff = (x: number) => Math.abs(x) >= 0.0005;

const LEVEL_CLASS: Record<FactureLevel, string> = {
  'Facture': 'lv-f', 'Bon': 'lv-b', 'Bon signé (S)': 'lv-s', 'Non facturée': 'lv-n',
};

/**
 * ControleSyntheseComponent — « Synthèse » of a groupement: one card per account,
 * and the comparison with the Excel recap. The groupement, the project and the
 * inner tab live in the URL (?g=&p=&tab=recap).
 */
@Component({
    selector: 'app-controle-synthese',
    imports: [LinesTableComponent],
    templateUrl: './controle-synthese.component.html',
    styleUrl: './controle-synthese.component.scss'
})
export class ControleSyntheseComponent {
  protected store = inject(ControleStore);
  private route = inject(ActivatedRoute);
  private router = inject(Router);

  protected GROUPEMENTS = this.store.groupements;
  protected LEVELS = FACTURE_LEVELS;
  protected LEVEL_CLASS = LEVEL_CLASS;
  protected pct = pct;

  // ── Selection (from the URL) ─────────────────────────────────────────────
  private wanted = signal('');   // key of the groupement
  grp = computed(() => this.GROUPEMENTS().find(x => x.key === this.wanted()) ?? this.GROUPEMENTS()[0]);
  p = signal('');
  tab = signal<Tab>('synthese');
  panel = signal<Panel | null>(null);
  /** The panel as a 0/1 list: a new key re-creates the lines table with fresh filters. */
  panelList = computed(() => { const pn = this.panel(); return pn ? [pn] : []; });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe(q => {
      this.wanted.set(q.get('g') ?? '');
      this.p.set(q.get('p') ?? '');
      this.tab.set(q.get('tab') === 'recap' ? 'recap' : 'synthese');
    });
  }

  private go(params: { g?: string; p?: string | null; tab?: Tab }): void {
    const next = { g: this.grp().key, p: this.p() || null, tab: this.tab(), ...params };
    this.panel.set(null);
    this.router.navigate([], {
      relativeTo: this.route, replaceUrl: true,
      queryParams: { g: next.g, p: next.p || null, tab: next.tab === 'recap' ? 'recap' : null },
    });
  }

  setGroupement(key: string): void { this.go({ g: key, p: null }); }
  setProject(p: string): void { this.go({ p: p || null }); }
  setTab(t: Tab): void { this.go({ tab: t }); }

  // ── Projects ─────────────────────────────────────────────────────────────
  private allProjects = computed(() => {
    const d = this.store.data();
    return [...(d?.lines ?? []).map(l => l.proj), ...(d?.recap ?? []).map(r => r.proj)];
  });
  projects = computed(() => projectsOf(this.grp(), this.GROUPEMENTS(), this.allProjects()));
  /** Projects shown: the selected one (if it belongs to the groupement), else all of the groupement. */
  shownProjects = computed(() => {
    const p = this.p();
    return p && this.projects().includes(p) ? [p] : this.projects();
  });
  private shownSet = computed(() => new Set(this.shownProjects()));
  selLines = computed(() => {
    const s = this.shownSet();
    return (this.store.data()?.lines ?? []).filter(l => s.has(l.proj));
  });
  private selLabel = computed(() =>
    this.projects().includes(this.p()) ? this.p() : this.grp().label);

  // ── Totals ───────────────────────────────────────────────────────────────
  totalsOf(rows: CtlLine[]): SynthTotals {
    const t: SynthTotals = { e: 0, d: 0, fact: 0, nonFact: 0, alimIn: 0, alimOut: 0, n: 0,
      byLevel: { 'Facture': 0, 'Bon': 0, 'Bon signé (S)': 0, 'Non facturée': 0 } };
    for (const l of rows) {
      const out = this.store.outAmt(l);
      t.e += this.store.inAmt(l);
      t.d += out;
      const lv = factureLevel(l);
      t.byLevel[lv] += out;
      if (isFacturee(lv)) t.fact += out; else t.nonFact += out;
      if (this.store.isTransfer(l)) { t.alimIn += l.e; t.alimOut += l.d; }
      t.n++;
    }
    return t;
  }

  sourceGroups = computed<SourceGroup[]>(() => {
    const byAcct = new Map<string, CtlLine[]>();
    for (const l of this.selLines()) {
      const list = byAcct.get(l.acct) ?? [];
      list.push(l);
      byAcct.set(l.acct, list);
    }
    const groups = new Map<string, Card[]>();
    for (const a of this.store.data()?.accounts ?? []) {
      const rows = byAcct.get(a.id);
      if (!rows) continue;
      const src = sourceOf(a);
      const list = groups.get(src) ?? [];
      list.push({ acct: a, t: this.totalsOf(rows) });
      groups.set(src, list);
    }
    return sourcesOf(this.GROUPEMENTS()).filter(s => groups.has(s)).map(s => ({ source: s, cards: groups.get(s)! }));
  });

  // ── Dépenses par famille ─────────────────────────────────────────────────
  private openKeys = signal<Set<string>>(new Set());

  toggle(key: string): void {
    this.openKeys.update(s => {
      const n = new Set(s);
      if (n.has(key)) n.delete(key); else n.add(key);
      return n;
    });
  }

  private famNodes = computed<FamNode[]>(() => {
    const fam = new Map<string, Map<string, Map<string, CtlLine[]>>>();
    for (const l of this.selLines()) {
      const f = famOf(l), r = rubOf(l);
      if (!fam.has(f)) fam.set(f, new Map());
      const rubs = fam.get(f)!;
      if (!rubs.has(r)) rubs.set(r, new Map());
      const projs = rubs.get(r)!;
      const list = projs.get(l.proj) ?? [];
      list.push(l);
      projs.set(l.proj, list);
    }
    const order = (f: string) => {
      if (f === MOUVEMENTS_INTERNES) return 999;
      const i = FAMILLE_ORDER.indexOf(f);
      return i < 0 ? 900 : i;
    };
    return [...fam.entries()]
      .sort((a, b) => order(a[0]) - order(b[0]) || a[0].localeCompare(b[0], 'fr'))
      .map(([famille, rubs]) => {
        const famLines: CtlLine[] = [];
        const rubNodes: RubNode[] = [...rubs.entries()].map(([rubrique, projs]) => {
          const rubLines = [...projs.values()].flat();
          famLines.push(...rubLines);
          const projNodes = [...projs.entries()]
            .map(([proj, rows]) => ({ proj, t: this.totalsOf(rows) }))
            .sort((a, b) => b.t.d - a.t.d || a.proj.localeCompare(b.proj, 'fr'));
          return { rubrique, t: this.totalsOf(rubLines), projs: projNodes };
        }).sort((a, b) => b.t.d - a.t.d || a.rubrique.localeCompare(b.rubrique, 'fr'));
        return { famille, t: this.totalsOf(famLines), rubs: rubNodes };
      });
  });

  treeRows = computed<TreeRow[]>(() => {
    const open = this.openKeys();
    const rows: TreeRow[] = [];
    for (const f of this.famNodes()) {
      const fk = 'f:' + f.famille;
      const internal = f.famille === MOUVEMENTS_INTERNES;
      rows.push({ level: 1, key: fk, label: f.famille, famille: f.famille, rubrique: '', proj: '', t: f.t,
        expandable: true, open: open.has(fk), internal });
      if (!open.has(fk)) continue;
      const perProj = FAMILLES_PAR_PROJET.has(f.famille);
      for (const r of f.rubs) {
        const rk = 'r:' + f.famille + '|' + r.rubrique;
        rows.push({ level: 2, key: rk, label: r.rubrique, famille: f.famille, rubrique: r.rubrique, proj: '', t: r.t,
          expandable: perProj, open: open.has(rk), internal });
        if (!perProj || !open.has(rk)) continue;
        for (const p of r.projs) {
          rows.push({ level: 3, key: rk + '|' + p.proj, label: p.proj, famille: f.famille, rubrique: r.rubrique,
            proj: p.proj, t: p.t, expandable: false, open: false, internal });
        }
      }
    }
    return rows;
  });

  /** Totals row: Mouvements internes left out. */
  treeTotal = computed(() => this.totalsOf(this.selLines().filter(l => famOf(l) !== MOUVEMENTS_INTERNES)));

  openRubrique(r: TreeRow): void {
    const s = this.shownSet();
    const { famille, rubrique, proj } = r;
    this.openPanel({
      key: 'rub:' + r.key,
      title: `Lignes — ${rubrique} — ${proj || this.selLabel()}`,
      preset: l => famOf(l) === famille && rubOf(l) === rubrique && (proj ? l.proj === proj : s.has(l.proj)),
    });
  }

  exportTree(): void {
    const rows: unknown[][] = [];
    const add = (niveau: string, f: string, r: string, p: string, t: SynthTotals) =>
      rows.push([niveau, f, r, p, csvAmount(t.e), csvAmount(t.d), csvAmount(t.fact), csvAmount(t.nonFact), t.n]);
    for (const f of this.famNodes()) {
      add('Famille', f.famille, '', '', f.t);
      for (const r of f.rubs) {
        add('Rubrique', f.famille, r.rubrique, '', r.t);
        if (FAMILLES_PAR_PROJET.has(f.famille)) {
          for (const p of r.projs) add('Projet', f.famille, r.rubrique, p.proj, p.t);
        }
      }
    }
    add('Total (sans les mouvements internes)', '', '', '', this.treeTotal());
    downloadCsv('synthese-familles-' + this.selLabel(),
      ['Niveau', 'Famille', 'Rubrique', 'Projet', 'Entrées', 'Sorties', 'Facturée', 'Non facturée', 'Lignes'], rows);
  }

  // ── Comparaison avec le Récap Excel ──────────────────────────────────────
  hasRecap = computed(() => (this.store.data()?.recap ?? []).length > 0);

  recapRows = computed<RecapRow[]>(() => {
    const projs = this.shownProjects();
    const s = this.shownSet();
    const recap = new Map<string, number>();
    for (const r of this.store.data()?.recap ?? []) {
      if (!s.has(r.proj)) continue;
      const k = r.proj + '|' + r.rubrique;
      recap.set(k, (recap.get(k) ?? 0) + r.amount);
    }
    const hydra = new Map<string, number>();
    for (const l of this.selLines()) {
      const k = l.proj + '|' + l.rubrique;
      hydra.set(k, (hydra.get(k) ?? 0) + l.d);
    }
    return recapRubriques(this.store.data()?.recap ?? []).map(rubrique => ({
      rubrique,
      cells: projs.map(proj => {
        const rc = recap.get(proj + '|' + rubrique) ?? 0;
        const hy = hydra.get(proj + '|' + rubrique) ?? 0;
        return { proj, recap: rc, hydra: hy, ecart: hy - rc, diff: isDiff(hy - rc) };
      }),
    })).filter(row => row.cells.some(c => c.recap || c.hydra));
  });

  recapTotals = computed<RecapCell[]>(() => this.shownProjects().map((proj, i) => {
    let rc = 0, hy = 0;
    for (const row of this.recapRows()) { rc += row.cells[i].recap; hy += row.cells[i].hydra; }
    return { proj, recap: rc, hydra: hy, ecart: hy - rc, diff: isDiff(hy - rc) };
  }));

  openEcart(rubrique: string, proj: string): void {
    const name = rubrique.toLowerCase();
    this.openPanel({
      key: 'recap:' + proj + '|' + rubrique,
      title: `Lignes — ${rubrique} — ${proj}`,
      preset: l => l.proj === proj && l.rubrique === rubrique,
      highlight: l => (l.cat ?? '').trim().toLowerCase() !== name,
      highlightLabel: "non compté par l'Excel",
      note: "L'Excel additionne seulement les lignes dont le texte est exactement le nom de la rubrique : "
        + "les lignes surlignées ont un autre texte. Un texte avec un espace en trop n'est pas compté non plus "
        + "par l'Excel, mais HYDRA ne voit pas encore ces espaces : ces lignes ne sont pas surlignées.",
    });
  }

  /** Écart with its sign. */
  signed(v: number): string { return (v > 0 ? '+' : '') + money(v); }

  exportRecap(): void {
    const projs = this.shownProjects();
    const head = ['Rubrique', ...projs.flatMap(p => [p + ' — Récap Excel', p + ' — HYDRA', p + ' — Écart'])];
    const cells = (cs: RecapCell[]) => cs.flatMap(c => [csvAmount(c.recap), csvAmount(c.hydra), csvAmount(c.ecart)]);
    const rows: unknown[][] = this.recapRows().map(r => [r.rubrique, ...cells(r.cells)]);
    rows.push(['Total', ...cells(this.recapTotals())]);
    downloadCsv('synthese-recap-excel-' + this.selLabel(), head, rows);
  }

  // ── Lines panel ──────────────────────────────────────────────────────────
  private openPanel(pn: Panel): void {
    this.panel.set(pn);
    setTimeout(() => document.getElementById('ctl-synth-lines')?.scrollIntoView({ behavior: 'smooth', block: 'start' }));
  }

  closePanel(): void { this.panel.set(null); }

  openAccount(a: CtlAccount): void {
    const s = this.shownSet();
    this.openPanel({
      key: 'acct:' + a.id,
      title: `Lignes — ${a.name} — ${this.selLabel()}`,
      preset: l => l.acct === a.id && s.has(l.proj),
    });
  }

  // ── Format and export ────────────────────────────────────────────────────
  m(v: number): string { return money(v) || '—'; }

  exportCards(): void {
    const rows: unknown[][] = [];
    for (const sg of this.sourceGroups()) {
      for (const c of sg.cards) {
        rows.push([sg.source, c.acct.name, csvAmount(c.t.e), csvAmount(c.t.d), csvAmount(c.t.alimIn),
          csvAmount(c.t.alimOut), csvAmount(c.t.fact), csvAmount(c.t.nonFact),
          c.t.d ? (100 * c.t.fact / c.t.d).toFixed(1).replace('.', ',') : '',
          ...FACTURE_LEVELS.map(lv => csvAmount(c.t.byLevel[lv])), c.t.n]);
      }
    }
    downloadCsv('synthese-comptes-' + this.selLabel(),
      ['Source', 'Compte', 'Entrées', 'Sorties', 'Alimentations reçues', 'Alimentations envoyées',
        'Facturée', 'Non facturée', '% facturée', ...FACTURE_LEVELS.map(lv => 'Sorties — ' + lv), 'Lignes'],
      rows);
  }
}
