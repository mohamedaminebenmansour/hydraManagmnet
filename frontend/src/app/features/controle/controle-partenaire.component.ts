import { Component, computed, inject } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { ControleStore } from './controle.store';
import { LinesTableComponent } from './lines-table.component';
import { ValidationBlockComponent } from './validation-block.component';
import { CtlLine, CtlAccount } from '@app/core/services/controle.service';
import { money, pct, slug } from './controle-format';

interface PartnerSection {
  project: string;
  box: CtlAccount;
  partnerOut: number;
  ownOut: number;
  encT: number;
  byPoste: { poste: string; total: number }[];
  entries: { label: string; amount: number }[];
  boxPreset: (l: CtlLine) => boolean;
  bankPreset: ((l: CtlLine) => boolean) | null;
}

/**
 * ControlePartenaireComponent — port of the partner meeting page from the prototype.
 * For each project shared with the main partner of the file: KPIs, category
 * breakdown, entries, lines table of the partner box (sens=out), partner bank
 * lines, and a validation block.
 */
@Component({
    selector: 'app-controle-partenaire',
    imports: [RouterLink, ButtonModule, LinesTableComponent, ValidationBlockComponent],
    template: `
    <div class="no-print">
      <button class="ctl-btn" type="button" (click)="print()">
        <i class="pi pi-print"></i> Version imprimable
      </button>
    </div>
    <div>
      <h1>Réunion avec {{ store.partner() ?? 'le partenaire' }}</h1>
      <p class="lead">Pour chaque projet du groupement : ce que le partenaire a payé directement, ce que notre société a payé, et ce qui est entré sur les comptes. Les décomptes payés par le client ne sont pas dans l'Excel : la marge et la part de chacun restent à établir avec lui.</p>
    </div>
    @for (s of sections(); track s.project) {
      <section class="card">
        <div class="sheet-head">
          <h2>{{ s.project }}</h2>
          <a routerLink="/controle/projets" [queryParams]="{ slug: slug(s.project) }">Voir tout le projet</a>
        </div>

        <!-- KPIs -->
        <div class="kpis">
          <div class="kpi"><span>Payé par {{ store.partner() }} (sa caisse)</span><b>{{ money(s.partnerOut) }}</b><small>TND</small></div>
          <div class="kpi"><span>Payé depuis les banques, la caisse du bureau et la caisse chantier</span><b>{{ money(s.ownOut) }}</b><small>TND</small></div>
          <div class="kpi"><span>Coût total</span><b>{{ money(s.partnerOut + s.ownOut) }}</b><small>{{ pct(s.partnerOut / (s.partnerOut + s.ownOut || 1)) }} payé par {{ store.partner() }}</small></div>
          <div class="kpi"><span>Reçu sur nos comptes</span><b class="pos">{{ money(s.encT) }}</b><small>encaissements du projet</small></div>
        </div>

        <!-- Split: category breakdown + entries -->
        <div class="split">
          <div>
            <h3>Ce que {{ store.partner() }} a payé, par catégorie</h3>
            <div class="ctl-tw">
              <table>
                <tbody>
                  @for (row of s.byPoste; track row.poste) {
                    <tr><td>{{ row.poste }}</td><td class="num">{{ money(row.total) }}</td></tr>
                  }
                </tbody>
              </table>
            </div>
          </div>
          <div>
            <h3>Ce qui est entré pour ce projet</h3>
            <div class="ctl-tw">
              <table>
                <tbody>
                  @for (row of s.entries; track row.label) {
                    <tr><td>{{ row.label }}</td><td class="num pos">{{ money(row.amount) }}</td></tr>
                  }
                </tbody>
              </table>
            </div>
          </div>
        </div>

        <!-- Partner box lines (sorties only) -->
        <ctl-lines-table [preset]="s.boxPreset" [hideAcct]="true" [hideProj]="true"
                         title="Lignes de la caisse {{ store.partner() }} {{ s.project }}"
                         [initialFilters]="{ sens: 'out' }" />

        <!-- Lines of the partner's bank account (if any) -->
        @if (s.bankPreset) {
          <ctl-lines-table [preset]="s.bankPreset" [hideAcct]="true" [hideProj]="true"
                           title="Lignes de la banque {{ store.partner() }} pour {{ s.project }}" />
        }

        <!-- Validation -->
        <ctl-validation-block [key]="partnerKey() + '-' + slug(s.project)"
                               [label]="'Validation avec ' + store.partner() + ' — ' + s.project"
                               [suggestedBalance]="null" />
      </section>
    }
    @if (sections().length === 0) {
      <div class="empty">Aucune caisse de partenaire dans les données importées.</div>
    }
  `,
    styles: [`
    h1 { font-size: 22px; margin: 0 0 4px; color: var(--ctl-ink, #16212b); letter-spacing: -.015em; }
    .lead { color: var(--ctl-muted, #58656f); max-width: 80ch; font-size: 14px; margin: 0; }
    .muted { color: var(--ctl-muted, #58656f); }
    .num { font-family: var(--ctl-font-num); font-variant-numeric: tabular-nums; }
    .pos { color: var(--ctl-ok, #1d7348); }
    .no-print { display: flex; justify-content: flex-end; }
    .ctl-btn { font: inherit; font-size: 13px; font-weight: 600; border-radius: 8px;
      padding: 7px 14px; border: 1px solid var(--ctl-line, #dbe1df);
      background: var(--ctl-panel, #fff); color: var(--ctl-ink, #16212b); cursor: pointer;
      display: inline-flex; align-items: center; gap: 6px; }
    .card { background: var(--ctl-panel, #fff); border: 1px solid var(--ctl-line, #dbe1df);
      border-radius: var(--ctl-radius, 10px); padding: 16px; display: flex; flex-direction: column;
      gap: 12px; min-width: 0; }
    h2 { font-size: 15px; margin: 0; }
    h3 { font-size: 13px; margin: 0 0 8px; text-transform: uppercase; letter-spacing: .06em;
      color: var(--ctl-muted, #58656f); font-weight: 600; }
    .sheet-head { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 8px; align-items: baseline; }
    .sheet-head a { color: var(--ctl-accent, #0d5c6e); text-decoration: none; font-size: 13px; }
    .kpis { display: grid; gap: 12px; grid-template-columns: repeat(auto-fit, minmax(min(100%, 190px), 1fr)); }
    .kpi { background: var(--ctl-panel, #fff); border: 1px solid var(--ctl-line, #dbe1df);
      border-radius: var(--ctl-radius, 10px); padding: 14px 16px; }
    .kpi span { display: block; font-size: 12px; color: var(--ctl-muted, #58656f); }
    .kpi b { display: block; font-family: var(--ctl-font-num); font-weight: 500; font-size: 21px;
      margin-top: 4px; font-variant-numeric: tabular-nums; }
    .kpi small { color: var(--ctl-muted, #58656f); font-size: 12px; }
    .split { display: grid; gap: 12px; grid-template-columns: repeat(auto-fit, minmax(min(100%, 420px), 1fr)); }
    .ctl-tw { overflow-x: auto; border: 1px solid var(--ctl-line, #dbe1df);
      border-radius: var(--ctl-radius, 10px); background: var(--ctl-panel, #fff); }
    table { border-collapse: collapse; width: 100%; font-size: 13px; }
    td { padding: 8px 10px; border-bottom: 1px solid var(--ctl-line, #dbe1df); }
    tr:last-child td { border-bottom: 0; }
    td.num { font-family: var(--ctl-font-num); font-variant-numeric: tabular-nums; text-align: right; white-space: nowrap; }
    .empty { padding: 24px; text-align: center; color: var(--ctl-muted, #58656f); }
    @media print {
      .no-print, .ctl-filters, .ctl-more, .ctl-btn, button { display: none !important; }
    }
  `]
})
export class ControlePartenaireComponent {
  protected store = inject(ControleStore);

  protected money = money;
  protected pct = pct;
  protected slug = slug;
  /** Start of the validation key: it may hold no « - » (ControleValidationService). */
  protected partnerKey = computed(() => slug(this.store.partner() ?? '').replace(/-/g, ''));

  sections = computed<PartnerSection[]>(() => {
    const data = this.store.data();
    if (!data) return [];
    const lines = data.lines;
    const accounts = data.accounts;

    const partner = this.store.partner();
    const partnerBankIds = accounts
      .filter(a => a.kind === 'banque' && a.owner === partner)
      .map(a => a.id);

    return this.store.partnerProjects().map(project => {
      // Find the partner's box for this project
      const box = accounts.find(a => a.kind === 'partenaire' && a.owner === partner && a.project === project);
      if (!box) return null;

      const boxLines = lines.filter(l => l.acct === box.id);
      const own = lines.filter(l => l.proj === project && l.acct !== box.id);
      const enc = own.filter(l => this.store.inAmt(l) > 0);

      // Payments of the partner by category
      const byPosteMap = new Map<string, number>();
      for (const l of boxLines) {
        byPosteMap.set(l.poste, (byPosteMap.get(l.poste) ?? 0) + l.d);
      }

      // Entries
      const encMap = new Map<string, number>();
      for (const l of enc) {
        const acctName = this.store.acctById().get(l.acct)?.name ?? 'Sans compte';
        const k = acctName + ' · ' + l.poste;
        encMap.set(k, (encMap.get(k) ?? 0) + this.store.inAmt(l));
      }

      const partnerOut = boxLines.reduce((s, l) => s + l.d, 0);
      const ownOut = this.store.totals(own).d;
      const encT = enc.reduce((s, l) => s + this.store.inAmt(l), 0);

      // Lines of the partner's bank accounts, if they have one
      const bankPreset = partnerBankIds.length > 0
        ? ((l: CtlLine) => partnerBankIds.includes(l.acct) && l.proj === project)
        : null;

      return {
        project,
        box,
        partnerOut,
        ownOut,
        encT,
        byPoste: [...byPosteMap.entries()].map(([poste, total]) => ({ poste, total })).sort((a, b) => b.total - a.total),
        entries: [...encMap.entries()].map(([label, amount]) => ({ label, amount })).sort((a, b) => b.amount - a.amount),
        boxPreset: (l: CtlLine) => l.acct === box.id,
        bankPreset,
      };
    }).filter((s): s is PartnerSection => s !== null);
  });

  print(): void {
    window.print();
  }
}
