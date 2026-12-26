import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { formatAmount, formatDate } from '@app/core/models/cash.model';
import { localDay } from '@app/core/models/payable.model';
import { serverMessage } from '@app/core/services/bank.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { MonthCheck, MonthReview, PeriodService } from '@app/core/services/period.service';
import { AccountantMonthComponent } from './accountant-month.component';
import { MonthCompareComponent } from './month-compare.component';
import { MonthProofsComponent } from './month-proofs.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';

/** Where to fix a check, or null. Pure: tested in month-review.spec.ts. */
export function checkLink(code: string, month = '', target: string | null = null): { path: string; query: Record<string, string>; label: string } | null {
  switch (code) {
    case 'GAP_OPEN': return { path: '/tresorerie/ecarts', query: { state: 'OPEN' }, label: 'Voir les écarts' };
    case 'BOX_NOT_COUNTED': return { path: '/tresorerie/caisses', query: {}, label: 'Voir les caisses' };
    case 'NO_STATEMENT': return { path: '/tresorerie/caisses', query: {}, label: 'Voir les comptes' };
    case 'BANK_UNEXPLAINED': return { path: '/tresorerie/a-expliquer', query: {}, label: 'Expliquer les lignes' };
    case 'NOT_AT_BANK': return { path: '/tresorerie/non-vues', query: {}, label: 'Voir les opérations' };
    case 'NO_INVOICE': return { path: '/tresorerie/a-payer/sans-facture', query: {}, label: 'Lier les factures' };
    case 'TRANSIT_OPEN': case 'DRAFT_LEFT': return { path: '/tresorerie', query: {}, label: 'Voir les opérations' };
    case 'NO_RIB': return { path: '/tresorerie/parties', query: {}, label: 'Voir les tiers' };
    case 'FIELD_TODO': return { path: '/terrain', query: { status: 'PENDING' }, label: 'Vérifier les saisies' };
    case 'COST_TODO': return { path: '/couts/depenses', query: { place: 'TODO' }, label: 'Imputer les dépenses' };
    case 'PROOFS_OPEN': case 'PROOFS_BLOCK': return { path: '/deux-preuves', query: { status: 'GAP', period: 'ALL' }, label: 'Voir les écarts' };
    case 'MONTH_DELIVERY': return target ? { path: '/stock/receptions/' + target, query: {}, label: 'Voir la livraison' }
      : { path: '/stock/receptions', query: { todo: 'INVOICE', from: month + '-01', to: lastDay(month) }, label: 'Voir les livraisons' };
    case 'MONTH_ATTACHMENT': return target ? { path: '/sous-traitants/' + target, query: { onglet: 'attachements' }, label: 'Voir l\'attachement' } : { path: '/sous-traitants', query: {}, label: 'Voir les sous-traitants' };
    case 'MONTH_MESSAGE': return { path: '/a-ecouter', query: target ? { message: target } : { state: 'WAITING', from: month + '-01', to: lastDay(month) }, label: target ? 'Voir le message' : 'Voir les messages' };
    case 'FUEL_GAP': return { path: '/engins/gasoil', query: { mois: month }, label: 'Expliquer les litres' };
    case 'PREVIOUS_OPEN': case 'PREVIOUS_BLOCKED': return { path: '/clotures', query: {}, label: 'Voir les mois' };
    default: return null;
  }
}

/** « 2026-02 » → « 2026-02-28 ». */
function lastDay(month: string): string {
  const [y, m] = month.split('-').map(Number);
  return `${month}-${new Date(Date.UTC(y, m, 0)).getUTCDate()}`;
}

/** The person writes a reason: something blocks (gérant alone), or a control of the company asks one (T42). */
export function asksReason(r: Pick<MonthReview, 'blocks' | 'warnings' | 'canForce'>): boolean {
  return r.blocks.length ? r.canForce : r.warnings.some(w => w.level === 'REASON');
}

/**
 * V1.6 (D146, `44` §6.3) — « Valider le mois »: what blocks, what deserves a look, the money of each box and account,
 * what was done alone or against a control, then one button. The Excel pack is for the external accountant.
 */
@Component({
    selector: 'app-month-review',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [FormsModule, RouterLink, ButtonModule, LoadErrorComponent, AccountantMonthComponent, MonthCompareComponent, MonthProofsComponent],
    template: `
    <section class="page">
      <a class="back" [routerLink]="'/clotures'"><i class="pi pi-arrow-left" aria-hidden="true"></i> Clôtures</a>
      @if (review(); as r) {
        <header class="head">
          <h1>{{ r.state.closed ? 'Mois clôturé' : 'Valider le mois' }} : {{ r.state.label }}</h1>
          <button pButton label="Exporter Excel (contrôles)" icon="pi pi-file-excel" [outlined]="true"
                  [loading]="exporting()" (click)="exportExcel()"></button>
        </header>
        @if (projectId) { <p class="muted">Un seul chantier. La banque et les dérogations se regardent pour toute la société.</p> }
        @if (r.state.closed) {
          <p class="box ok"><i class="pi pi-lock" aria-hidden="true"></i> Clôturé par {{ r.state.closedBy }} le {{ date(r.state.closedAt) }}.</p>
        }

        @if (r.state.closedWith) {
          <p class="box ok"><i class="pi pi-lock" aria-hidden="true"></i> Fermé par la clôture de {{ r.state.closedWith }}.</p>
        }

        @if (r.missing; as m) {
          <h2>Ce qui manquait à la clôture ({{ m.lines.length }})</h2>
          @if (m.reason) { <p class="muted">Clôturé quand même : « {{ m.reason }} »</p> }
          <ul class="ov">@for (l of m.lines; track $index) { <li>{{ l }}</li> }</ul>
        }

        <h2>{{ r.state.closed ? 'Ce qui manque encore' : 'Contrôles' }}</h2>
        @if (!r.blocks.length) {
          <p class="box ok"><i class="pi pi-check-circle" aria-hidden="true"></i> Rien ne bloque ce mois.</p>
        }
        @for (c of r.blocks; track c.code) {
          <div class="box bad"><span><i class="pi pi-times-circle" aria-hidden="true"></i> <strong>Bloquant</strong> : {{ c.message }}</span>
            @if (link(c); as l) { <a [routerLink]="l.path" [queryParams]="l.query">{{ l.label }}</a> }</div>
        }
        @for (c of r.warnings; track c.code) {
          <div class="box warn"><span><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> <strong>{{ c.level === 'REASON' ? 'Motif demandé' : 'À regarder' }}</strong> : {{ c.message }}</span>
            @if (c.code === 'MONTH_EXCEL') { <a [routerLink]="[]" queryParamsHandling="preserve" fragment="excel" (click)="toExcel()">Nommer les écarts</a> }
            @else if (link(c); as l) { <a [routerLink]="l.path" [queryParams]="l.query">{{ l.label }}</a> }</div>
        }

        @if (r.proofs?.length) { <app-month-proofs [rows]="r.proofs!" /> }

        @if (r.pots.length) {
          <h2>Caisses et comptes</h2>
          <div class="scroll">
            <table>
              <thead><tr><th>Caisse ou compte</th><th class="n">Solde début</th><th class="n">Entrées</th><th class="n">Sorties</th><th class="n">Solde fin</th></tr></thead>
              <tbody>
                @for (p of r.pots; track p.id) {
                  <tr><td><a [routerLink]="['/tresorerie/caisses', p.id]">{{ p.name }}</a></td><td class="n">{{ fmt(p.opening) }}</td>
                    <td class="n">{{ fmt(p.in) }}</td><td class="n">{{ fmt(p.out) }}</td><td class="n"><strong>{{ fmt(p.closing) }}</strong></td></tr>
                }
              </tbody>
            </table>
          </div>
          <p class="muted">Un transfert entre deux caisses compte dans les deux : les entrées ne sont pas un chiffre d'affaires.</p>
        }

        @if (!projectId) {
          <app-accountant-month [month]="r.state.month" [closed]="r.state.closed || !!r.state.closedWith" />
          <app-month-compare id="excel" [month]="r.state.month" (saved)="load()" />
          <h2>Dérogations du mois ({{ r.overrideCount }})</h2>
          @if (!r.overrides.length) { <p class="muted">Aucune : chaque contrôle a été respecté.</p> }
          <ul class="ov">
            @for (o of r.overrides; track $index) {
              <li>{{ date(o.at) }} — <strong>{{ o.person }}</strong> : {{ o.kind }}{{ o.subject ? ' (' + o.subject + ')' : '' }}{{ o.amount != null ? ', ' + fmt(o.amount) : '' }}
                @if (o.reason) { — « {{ o.reason }} » }</li>
            }
          </ul>
          @if (r.overrideCount > r.overrides.length) { <p class="muted">Les {{ r.overrides.length }} dernières. La liste complète est dans l'Excel.</p> }
        }

        @if (!r.state.closed && !r.state.closedWith && started(r)) {
          <div class="close">
            @if (asks(r)) {
              <label for="mr-why">{{ r.blocks.length ? 'Clôturer quand même : motif (obligatoire, enregistré dans les dérogations)' : 'Votre entreprise demande un motif (gardé avec la liste ci-dessus)' }}</label>
              <textarea id="mr-why" rows="2" [ngModel]="reason()" (ngModelChange)="reason.set($event)" maxlength="500"></textarea>
            }
            @if (r.blocks.length && !r.canForce) {
              <p class="muted">Réglez les points bloquants. Seul le gérant peut clôturer malgré eux.</p>
            }
            <p class="muted">Après la clôture, plus rien ne change jusqu'à la fin de ce mois, mois d'avant compris. Une erreur se corrige par « Contre-passer » dans un mois ouvert.</p>
            <button pButton [label]="r.blocks.length ? 'Clôturer quand même' : 'Valider et clôturer ' + r.state.label" icon="pi pi-lock"
                    [severity]="r.blocks.length ? 'warn' : 'success'" [loading]="busy()"
                    [disabled]="r.blocks.length > 0 && !r.canForce || asks(r) && reason().trim().length < 3" (click)="close(r)"></button>
          </div>
        }
      } @else if (error()) {
        <app-load-error message="Impossible de charger ce mois." (retry)="load()" />
      } @else {
        <p class="muted"><i class="pi pi-spin pi-spinner" aria-hidden="true"></i> Chargement…</p>
      }
    </section>
  `,
    styles: [`
    .page { display: flex; flex-direction: column; gap: 10px; max-width: 1000px; }
    .back { color: #475569; text-decoration: none; }
    .head { display: flex; flex-wrap: wrap; gap: 12px; justify-content: space-between; align-items: center; }
    h1 { margin: 0; font-size: 22px; font-weight: 800; }
    h2 { margin: 14px 0 0; font-size: 16px; }
    .muted { color: #64748b; margin: 0; }
    .box { margin: 0; border: 1px solid; border-radius: 10px; padding: 10px 14px; display: flex; flex-wrap: wrap; gap: 8px; justify-content: space-between; }
    .box i { margin-inline-end: 4px; }
    .box a { font-weight: 600; color: inherit; }
    .ok { border-color: #bbf7d0; background: #f0fdf4; color: #166534; justify-content: flex-start; align-items: center; }
    .bad { border-color: #fca5a5; background: #fef2f2; color: #991b1b; }
    .warn { border-color: #fde68a; background: #fffbeb; color: #92400e; }
    .scroll { overflow-x: auto; }
    table { width: 100%; border-collapse: collapse; background: #fff; }
    th, td { padding: 8px 10px; border-bottom: 1px solid #e2e8f0; text-align: start; }
    th { font-size: 13px; color: #475569; }
    .n { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .ov { margin: 0; padding-inline-start: 18px; }
    .ov li { margin: 4px 0; }
    .close { border-top: 2px solid #e2e8f0; padding-top: 12px; display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
    textarea { width: 100%; font: inherit; border: 1px solid #cbd5e1; border-radius: 8px; padding: 8px; }
    label { font-weight: 600; font-size: 13px; }
  `]
})
export class MonthReviewComponent {
  private periods = inject(PeriodService);
  private route = inject(ActivatedRoute);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  private month = '';
  projectId: string | null = null;
  review = signal<MonthReview | null>(null);
  error = signal(false);
  busy = signal(false);
  exporting = signal(false);
  reason = signal('');
  fmt = (a: number) => formatAmount(a);
  date = (d: string | null) => formatDate(d ?? '');
  link = (c: MonthCheck) => checkLink(c.code, this.month, c.target);
  asks = asksReason;
  toExcel(): void { document.getElementById('excel')?.scrollIntoView({ behavior: 'smooth' }); }

  constructor() {
    this.month = this.route.snapshot.paramMap.get('month') ?? '';
    this.projectId = this.route.snapshot.queryParamMap.get('projectId');
    this.load();
  }

  /** A month that has not started cannot be closed. */
  started(r: MonthReview): boolean {
    return r.state.month <= localDay(new Date()).slice(0, 7);
  }

  load(): void {
    this.error.set(false);
    this.periods.review(this.month, this.projectId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => this.review.set(r),
      error: () => { this.review.set(null); this.error.set(true); },
    });
  }

  close(r: MonthReview): void {
    this.busy.set(true);
    this.periods.close(this.month, this.projectId, this.asks(r) ? this.reason().trim() : null)
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.busy.set(false);
          this.msgs.add({ severity: 'success', summary: `${r.state.label} clôturé` });
          this.load();
        },
        error: err => {
          this.busy.set(false);
          this.msgs.add({ severity: 'error', summary: 'Clôture impossible', detail: serverMessage(err, 'Réessayez.') });
          this.load();   // something changed since the page was opened: show the new controls
        },
      });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.periods.exportReview(this.month, this.projectId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `cloture-${this.month}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => {
        this.exporting.set(false);
        this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' });
      },
    });
  }
}
