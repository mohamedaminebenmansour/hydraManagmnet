import { Component, computed, inject } from '@angular/core';
import { Router } from '@angular/router';
import { ControleStore } from './controle.store';
import { CtlLine } from '@app/core/services/controle.service';
import { money, pct, slug } from './controle-format';

interface ProjCard {
  name: string;
  rows: CtlLine[];
  totals: { e: number; d: number; dj: number; n: number };
  payers: string[];
}

/**
 * ControleProjetsComponent — port of pageProjects() from the prototype.
 * One card per project of store.projList() (projects of the
 * main partner first), with Sorties, Entrées, Justifié %,
 * « Payé depuis : <account names> ». Click -> /controle/projets/<slug>.
 */
@Component({
  selector: 'app-controle-projets',
  standalone: true,
  template: `
    <div>
      <h1>Les projets</h1>
      <p class="lead">Pour chaque projet : tout ce qui est entré et sorti, quel que soit le compte qui a payé.</p>
    </div>
    <div class="grid">
      @for (p of projects(); track p.name) {
        <div class="card acct-card" tabindex="0"
             (click)="goProj(p.name)" (keydown)="onKey($event, p.name)">
          <h2>{{ p.name }}</h2>
          <div class="row"><span>Sorties</span><b class="num neg">{{ money(p.totals.d) }}</b></div>
          <div class="row"><span>Entrées</span><b class="num pos">{{ money(p.totals.e) }}</b></div>
          <div class="row"><span>Justifié</span><b class="num">{{ p.totals.d ? pct(p.totals.dj / p.totals.d) : '—' }}</b></div>
          @if (p.payers.length) {
            <p class="muted small">Payé depuis : {{ p.payers.join(', ') }}</p>
          }
        </div>
      }
    </div>
  `,
  styles: [`
    h1 { font-size: var(--hy-title); margin: 0 0 var(--hy-1); color: var(--ctl-ink); letter-spacing: -.015em; }
    .lead { color: var(--ctl-muted); max-width: 80ch; font-size: var(--hy-text); margin: 0; }
    .muted { color: var(--ctl-muted); }
    .small { font-size: var(--hy-text-s); }
    .num { font-family: var(--ctl-font-num); font-variant-numeric: tabular-nums; }
    .pos { color: var(--ctl-ok); }
    .neg { color: var(--ctl-bad); }
    .grid { display: grid; gap: var(--hy-3); grid-template-columns: repeat(auto-fill, minmax(min(100%, 280px), 1fr)); }
    .card { background: var(--ctl-panel); border: 1px solid var(--ctl-line);
      border-radius: var(--ctl-radius, 10px); padding: var(--hy-4); display: flex; flex-direction: column;
      gap: var(--hy-2); min-width: 0; }
    .acct-card { cursor: pointer; }
    .acct-card:hover { border-color: var(--ctl-accent); }
    h2 { font-size: var(--hy-text); margin: 0; }
    .row { display: flex; justify-content: space-between; gap: var(--hy-2); font-size: var(--hy-text-s); }
    .row span { color: var(--ctl-muted); }
    @media (max-width: 400px) { .grid { grid-template-columns: 1fr; } h1 { font-size: var(--hy-text-l); } }
  `]
})
export class ControleProjetsComponent {
  protected store = inject(ControleStore);
  private router = inject(Router);

  protected money = money;
  protected pct = pct;

  projects = computed<ProjCard[]>(() => {
    const projList = this.store.projList();
    const lines = this.store.data()?.lines ?? [];
    return projList.map(name => {
      const rows = lines.filter(l => l.proj === name);
      const totals = this.store.totals(rows);
      const payerSet = new Set<string>();
      for (const l of rows) {
        if (l.d) {
          const acct = this.store.acctById().get(l.acct)?.name;
          if (acct) payerSet.add(acct);
        }
      }
      return { name, rows, totals, payers: [...payerSet] };
    });
  });

  goProj(name: string): void {
    this.router.navigate(['/controle/projets', slug(name)]);
  }

  onKey(ev: KeyboardEvent, name: string): void {
    if (ev.key === 'Enter' || ev.key === ' ') { ev.preventDefault(); this.goProj(name); }
  }
}
