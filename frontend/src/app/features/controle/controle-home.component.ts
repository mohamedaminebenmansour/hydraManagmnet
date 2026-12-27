import { Component, computed, inject } from '@angular/core';
import { Router } from '@angular/router';
import { ControleStore } from './controle.store';
import { SourceMatrixComponent } from './source-matrix.component';
import { LinesTableComponent } from './lines-table.component';
import { CtlLine } from '@app/core/services/controle.service';
import { FLAGS, money, money0, pct, slug } from './controle-format';

interface FlagCount { flag: string; count: number; }

interface AcctJustif {
  id: string; name: string;
  d: number; j: number; p: number; x: number;
}

/**
 * ControleHomeComponent — port of pageHome() + justifByAcct() from the prototype.
 * Everything recomputes when the scope switch changes (computed signals).
 */
@Component({
    selector: 'app-controle-home',
    imports: [SourceMatrixComponent],
    template: `
    <div>
      <h1>Où est l'argent de {{ store.scopeName() }}</h1>
      <p class="lead">Chaque ligne de chaque compte, avec la feuille et la ligne de l'Excel. Cliquez sur une ligne pour voir son détail et noter son justificatif (facture, attachement, reçu…).</p>
    </div>

    <!-- KPIs -->
    <div class="kpis">
      <div class="kpi"><span>Entrées</span><b class="pos">{{ money(totals().e) }}</b><small>TND, y compris l'argent mis par un partenaire dans ses caisses</small></div>
      <div class="kpi"><span>Sorties</span><b class="neg">{{ money(totals().d) }}</b><small>TND, hors transferts entre comptes</small></div>
      <div class="kpi"><span>Lignes</span><b>{{ totals().n.toLocaleString('fr-FR') }}</b><small>dans tous les comptes</small></div>
      <div class="kpi"><span>Sorties justifiées</span><b>{{ totals().d ? pct(totals().dj / totals().d) : '—' }}</b><small>{{ money(totals().dj) }} TND justifiés</small></div>
    </div>

    <!-- Source matrix by project -->
    <div class="card">
      <h2>Qui a payé quoi, projet par projet</h2>
      <p class="muted">Les sorties de chaque compte pour chaque projet. Les alimentations de caisse chantier ne sont pas comptées ici : la dépense est comptée quand la caisse chantier paie.</p>
      <ctl-source-matrix [data]="scopeLines()" [groupBy]="groupByProj" [onClick]="goToProj" />
    </div>

    <!-- Split: À vérifier + Justificatifs par compte -->
    <div class="split">
      <!-- À vérifier en priorité -->
      <div class="card">
        <h2>À vérifier en priorité</h2>
        <div class="ctl-tw">
          <table>
            <tbody>
              @for (fc of flagCounts(); track fc.flag) {
                <tr class="click" tabindex="0" (click)="goToJustif(fc.flag)" (keydown)="onKey($event, fc.flag)">
                  <td><span class="chip flag">{{ FLAGS[fc.flag][0] }}</span></td>
                  <td class="muted">{{ FLAGS[fc.flag][1] }}</td>
                  <td class="num">{{ fc.count }} lignes</td>
                </tr>
              }
              <tr class="click" tabindex="0" (click)="goToSt()" (keydown)="onKeySt($event)">
                <td><span class="chip red">{{ FLAGS['non-retrouve'][0] }}</span></td>
                <td class="muted">{{ FLAGS['non-retrouve'][1] }}</td>
                <td class="num">{{ stNotFound() }} lignes</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <!-- Justificatifs par compte -->
      <div class="card">
        <h2>Justificatifs par compte</h2>
        <div class="legend">
          <span><i style="background:var(--ctl-ok)"></i> Justifié</span>
          <span><i style="background:var(--ctl-warn)"></i> Partiel</span>
          <span><i style="background:var(--ctl-bad)"></i> Non justifié ou contesté</span>
          <span><i style="background:var(--ctl-panel-2);border:1px solid var(--ctl-line)"></i> Pas encore vérifié</span>
        </div>
        @for (a of acctJustifs(); track a.id) {
          <div class="click acct-bar" tabindex="0" (click)="goToAcct(a.id)" (keydown)="onKeyAcct($event, a.id)">
            <div class="bar-row">
              <span>{{ a.name }}</span>
              <span class="muted num">{{ pct(a.j / a.d) }} de {{ money0(a.d) }} TND</span>
            </div>
            <div class="bar" role="img" [attr.aria-label]="a.name + ' : ' + pct(a.j / a.d) + ' justifié'">
              <i [style.width.%]="a.j / a.d * 100" [style.background]="'var(--ctl-ok)'"></i>
              <i [style.width.%]="a.p / a.d * 100" [style.background]="'var(--ctl-warn)'"></i>
              <i [style.width.%]="a.x / a.d * 100" [style.background]="'var(--ctl-bad)'"></i>
            </div>
          </div>
        }
      </div>
    </div>
  `,
    styles: [`
    h1 { font-size: var(--hy-title); margin: 0 0 var(--hy-1); color: var(--ctl-ink); letter-spacing: -.015em; }
    .lead { color: var(--ctl-muted); max-width: 80ch; font-size: var(--hy-text); margin: 0; }
    .muted { color: var(--ctl-muted); }
    .num { font-family: var(--ctl-font-num); font-variant-numeric: tabular-nums; }
    .pos { color: var(--ctl-ok); }
    .neg { color: var(--ctl-bad); }

    .kpis { display: grid; gap: var(--hy-3); grid-template-columns: repeat(auto-fit, minmax(min(100%, 190px), 1fr)); }
    .kpi { background: var(--ctl-panel); border: 1px solid var(--ctl-line);
      border-radius: var(--ctl-radius, 10px); padding: 14px var(--hy-4); }
    .kpi span { display: block; font-size: var(--hy-text-s); color: var(--ctl-muted); }
    .kpi b { display: block; font-family: var(--ctl-font-num); font-weight: 500; font-size: var(--hy-title);
      margin-top: var(--hy-1); font-variant-numeric: tabular-nums; }
    .kpi small { color: var(--ctl-muted); font-size: var(--hy-text-s); }

    .card { background: var(--ctl-panel); border: 1px solid var(--ctl-line);
      border-radius: var(--ctl-radius, 10px); padding: var(--hy-4); display: flex; flex-direction: column; gap: var(--hy-3); min-width: 0; }
    h2 { font-size: var(--hy-text); margin: 0; }

    .split { display: grid; gap: var(--hy-3); grid-template-columns: repeat(auto-fit, minmax(min(100%, 420px), 1fr)); }

    .ctl-tw { overflow-x: auto; border: 1px solid var(--ctl-line);
      border-radius: var(--ctl-radius, 10px); background: var(--ctl-panel); }
    table { border-collapse: collapse; width: 100%; font-size: var(--hy-text-s); }
    th { text-align: left; font-weight: 600; color: var(--ctl-muted); font-size: var(--hy-text-s);
      padding: var(--hy-2) 10px; border-bottom: 1px solid var(--ctl-line); background: var(--ctl-panel-2); white-space: nowrap; }
    th.num, td.num { font-family: var(--ctl-font-num); font-variant-numeric: tabular-nums; text-align: right; white-space: nowrap; }
    td { padding: var(--hy-2) 10px; border-bottom: 1px solid var(--ctl-line); }
    tr:last-child td { border-bottom: 0; }
    tbody tr.click { cursor: pointer; }
    tbody tr.click:hover td { background: var(--ctl-accent-soft); }

    .chip { display: inline-flex; align-items: center; gap: var(--hy-1); font-size: var(--hy-text-s); padding: 1px 7px;
      border-radius: 999px; background: var(--ctl-panel-2); color: var(--ctl-muted);
      border: 1px solid var(--ctl-line); white-space: nowrap; }
    .chip.flag { background: var(--ctl-warn-soft); color: var(--ctl-warn); border-color: transparent; }
    .chip.red { background: var(--ctl-bad-soft); color: var(--ctl-bad); border-color: transparent; }

    .legend { display: flex; flex-wrap: wrap; gap: var(--hy-1) 14px; font-size: var(--hy-text-s); color: var(--ctl-muted); }
    .legend i { display: inline-block; width: 9px; height: 9px; border-radius: 2px; margin-right: 5px; vertical-align: -1px; }

    .acct-bar { cursor: pointer; }
    .acct-bar:hover { background: var(--ctl-accent-soft); border-radius: var(--hy-r-s); }
    .bar-row { display: flex; justify-content: space-between; gap: var(--hy-2); font-size: var(--hy-text-s); }
    .bar { height: 8px; border-radius: 999px; background: var(--ctl-panel-2); overflow: hidden; display: flex; margin-top: var(--hy-1); }
    .bar i { display: block; height: 100%; }

    @media (max-width: 400px) {
      .kpi b { font-size: var(--hy-text-l); }
      h1 { font-size: var(--hy-text-l); }
      .split { grid-template-columns: 1fr; }
    }
  `]
})
export class ControleHomeComponent {
  protected store = inject(ControleStore);
  private router = inject(Router);

  protected FLAGS = FLAGS;
  protected money = money;
  protected money0 = money0;
  protected pct = pct;

  // Group-by function for source matrix (by project)
  groupByProj = (l: CtlLine) => l.proj;

  // Navigation callbacks for source matrix
  goToProj = (p: string) => this.router.navigate(['/controle/projets', slug(p)]);

  // ── Computed data ────────────────────────────────────────────────────────
  scopeLines = computed(() => this.store.scopeLines());

  totals = computed(() => this.store.totals(this.scopeLines()));

  flagCounts = computed<FlagCount[]>(() => {
    const rows = this.scopeLines();
    const fcount: Record<string, number> = {};
    for (const l of rows) {
      for (const f of l.flags) {
        fcount[f] = (fcount[f] || 0) + 1;
      }
    }
    return Object.entries(fcount)
      .map(([flag, count]) => ({ flag, count }))
      .sort((a, b) => b.count - a.count);
  });

  stNotFound = computed(() => {
    const data = this.store.data();
    if (!data) return 0;
    return data.stLines.filter(s => {
      if (!s.flags.includes('non-retrouve')) return false;
      const a = this.store.stAcctById().get(s.st);
      return a ? this.store.inScope(a.proj) : false;
    }).length;
  });

  acctJustifs = computed<AcctJustif[]>(() => {
    const rows = this.scopeLines();
    const m = new Map<string, AcctJustif>();
    for (const l of rows) {
      const o = m.get(l.acct) || { id: l.acct, name: this.store.acctById().get(l.acct)?.name ?? l.acct, d: 0, j: 0, p: 0, x: 0 };
      const v = this.store.outAmt(l);
      o.d += v;
      const s = this.store.jStatus(l.id);
      if (s === 'justifie') o.j += v;
      else if (s === 'partiel') o.p += v;
      else if (s === 'non-justifie' || s === 'conteste') o.x += v;
      m.set(l.acct, o);
    }
    const accounts = this.store.data()?.accounts ?? [];
    return accounts
      .map(a => m.get(a.id))
      .filter((o): o is AcctJustif => !!o && o.d > 0);
  });

  // ── Navigation ───────────────────────────────────────────────────────────
  goToJustif(flag: string): void {
    this.router.navigate(['/controle/justificatifs'], { queryParams: { flag } });
  }

  goToSt(): void {
    this.router.navigate(['/controle/sous-traitants']);
  }

  goToAcct(id: string): void {
    this.router.navigate(['/controle/comptes', id]);
  }

  onKey(ev: KeyboardEvent, flag: string): void {
    if (ev.key === 'Enter') this.goToJustif(flag);
  }

  onKeySt(ev: KeyboardEvent): void {
    if (ev.key === 'Enter') this.goToSt();
  }

  onKeyAcct(ev: KeyboardEvent, id: string): void {
    if (ev.key === 'Enter') this.goToAcct(id);
  }
}
