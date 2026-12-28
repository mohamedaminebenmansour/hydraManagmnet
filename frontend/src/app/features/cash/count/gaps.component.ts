import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { DialogModule } from 'primeng/dialog';
import { RadioButtonModule } from 'primeng/radiobutton';
import { SelectModule } from 'primeng/select';
import { Observable, Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { formatAmount, formatDate, isBox } from '@app/core/models/cash.model';
import { DECISION_LABELS, GapDecision, GapRow, SmallGaps, countLook, decisionNeedsNote, decisionsFor } from '@app/core/models/cash-count.model';
import { localDay } from '@app/core/models/payable.model';
import { UserOptionDto } from '@app/core/models/user.model';
import { serverMessage } from '@app/core/services/bank.service';
import { CashCountService } from '@app/core/services/cash-count.service';
import { CashService } from '@app/core/services/cash.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { UserService } from '@app/core/services/user.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { CountTabsComponent } from './count-tabs.component';

/**
 * V1.4 (D144, `31` ESP-03/04) — « Écarts »: money missing or in excess, from a count or a transfer received in part.
 * The holder explains, the gérant decides. Missing and surplus are totalled apart: one never hides the other.
 */
@Component({
    selector: 'app-cash-gaps',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [CountTabsComponent, PageComponent, ButtonComponent, FormsModule, DialogModule, RadioButtonModule, SelectModule, FilterBarComponent, GridComponent],
    template: `
    <hydra-page class="page" title="Écarts de caisse" sub="Le détenteur explique, le gérant décide. Un écart n'est jamais corrigé en changeant une dépense.">
      <app-count-tabs current="/tresorerie/ecarts" />

      <hydra-filter-bar listKey="cash-gaps" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views"
                        searchPlaceholder="Référence, caisse ou personne…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Lignes filtrées — manquant : <strong>{{ fmt(missing()) }}</strong> · en trop : <strong>{{ fmt(surplus()) }}</strong></p>

      @if (small(); as s) {
        @if (s.items.length) {
          <section class="small" aria-label="Petits manques acceptés sans décision">
            <h2>Petits manques acceptés sans décision <b>{{ fmt(s.total) }}</b></h2>
            <p class="muted">Du {{ date(s.from) }} au {{ date(s.to) }}. Au-delà de {{ fmt(s.limit) }} en 30 jours pour une caisse ou une personne, le suivant attend une décision.</p>
            <ul>@for (r of s.items; track r.potId + r.holderId) {
              <li><span>{{ r.potName }} — {{ r.holderName ?? 'sans détenteur' }}</span><span class="muted">{{ r.counts }} {{ r.counts > 1 ? 'comptages' : 'comptage' }}</span><strong>{{ fmt(r.missing) }}</strong></li>
            }</ul>
          </section>
        }
      }

      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look" emptyText="Aucun écart pour ces filtres."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />

      <p-dialog [header]="'Écart ' + (selected()?.reference ?? '')" [(visible)]="detailVisible" [modal]="true"
                [style]="{ width: 'min(560px, 96vw)' }">
        @if (selected(); as g) {
          <p><strong>{{ g.potName }}</strong> — détenteur : {{ g.holderName ?? 'aucun' }} — {{ date(g.createdAt) }}<br>
            {{ g.amount < 0 ? 'Il manque' : 'Il y a en trop' }} <strong>{{ fmt(abs(g.amount)) }}</strong>
            {{ g.source === 'TRANSIT' ? 'à la réception d\\'un transfert.' : 'au comptage.' }}</p>
          @if (g.explanation) { <p class="muted">Explication du détenteur : {{ g.explanation }}</p> }
          @if (g.state === 'DECIDED') {
            <p><strong>{{ labels[g.decision!] }}</strong>
              @if (g.chargedToName) { — {{ g.chargedToName }} }<br>
              <span class="muted">{{ g.automatic ? 'Automatique, sous la tolérance' : 'Décidé par ' + g.decidedByName }}
                le {{ date(g.decidedAt) }}@if (g.decisionNote) { : {{ g.decisionNote }} }</span></p>
          }
          @if (g.state === 'OPEN' && g.mine) {
            <label class="lbl" for="gap-why">Votre explication</label>
            <textarea id="gap-why" rows="2" [(ngModel)]="text" maxlength="500"></textarea>
            <div class="actions">
              <hydra-button label="Envoyer l'explication" icon="claim" kind="main" [busy]="busy()" [disabled]="!text.trim()" why="Écrivez l'explication." (press)="explain(g)" />
            </div>
          }
          @if (g.state === 'OPEN' && canDecide && (!g.mine || isOwner)) {
            <fieldset>
              <legend>Décision</legend>
              @for (d of choices(); track d) {
                <div class="opt">
                  <p-radioButton [inputId]="'dec-' + d" name="decision" [value]="d" [ngModel]="decision()"
                                 (ngModelChange)="decision.set($event)" />
                  <label [for]="'dec-' + d">{{ labels[d] }}</label>
                </div>
              }
            </fieldset>
            @if (decision() === 'HOLDER') {
              <label class="lbl" for="dec-who">Qui doit cet argent ?</label>
              <p-select inputId="dec-who" [options]="users()" optionLabel="fullName" optionValue="id" [(ngModel)]="chargedTo"
                        [filter]="true" appendTo="body" />
            }
            <label class="lbl" for="dec-note">Motif{{ needsNote(decision()) ? '' : ' (facultatif)' }}</label>
            <textarea id="dec-note" rows="2" [(ngModel)]="note" maxlength="500"></textarea>
            <div class="actions">
              <hydra-button label="Enregistrer la décision" icon="approve" kind="main" [busy]="busy()" [disabled]="!decision() || (needsNote(decision()) && !note.trim())" [why]="decision() ? 'Écrivez le motif.' : 'Choisissez une décision.'" (press)="decide(g)" />
            </div>
          }
        }
      </p-dialog>
    </hydra-page>
  `,
    styles: [`
    .page { display: flex; flex-direction: column; gap: var(--hy-3); }
    .sum { margin: 0; color: var(--hy-ink-2); }
    .small { padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .small h2 { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-2); margin: 0; font-size: var(--hy-text); }
    .small p { margin: var(--hy-1) 0 0; font-size: var(--hy-text-s); }
    .small ul { margin: 0; padding: 0; list-style: none; }
    .small li { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; gap: var(--hy-3); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    .small li:first-child { border-top: 0; }
    .small strong { font-variant-numeric: tabular-nums; white-space: nowrap; }
    .muted { color: var(--hy-ink-2); }
    fieldset { border: 0; padding: 0; margin: var(--hy-3) 0; }
    legend, .lbl { display: block; font-weight: 600; font-size: var(--hy-text-s); margin: var(--hy-2) 0 var(--hy-1); }
    .opt { display: flex; gap: var(--hy-2); align-items: center; margin: 6px 0; }
    textarea { width: 100%; font: inherit; border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); padding: var(--hy-2); }
    .actions { display: flex; justify-content: flex-end; gap: var(--hy-2); margin-top: var(--hy-3); }
  `]
})
export class CashGapsComponent {
  private svc = inject(CashCountService);
  private cash = inject(CashService);
  private userService = inject(UserService);
  private auth = inject(AuthService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly look = countLook;
  readonly labels = DECISION_LABELS;
  readonly needsNote = decisionNeedsNote;
  readonly abs = Math.abs;
  readonly views: ListView[] = [
    { name: 'À décider', params: { state: 'OPEN' } },
    { name: 'À la charge d\'une personne', params: { decision: 'HOLDER' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'reference', label: 'Référence', kind: 'mono' },
    { key: 'createdAt', label: 'Date', kind: 'date' },
    { key: 'potName', label: 'Caisse' },
    { key: 'holderName', label: 'Détenteur' },
    { key: 'amount', label: 'Écart', kind: 'money' },
    { key: 'explanation', label: 'Explication' },
    { key: 'decisionLabel', label: 'Décision' },
  ];
  filters = computed<FilterDef[]>(() => [
    { key: 'potId', label: 'Caisse', icon: 'pi-wallet', kind: 'select',
      options: this.cash.pots().filter(p => isBox(p)).map(p => ({ value: p.id, label: p.name })) },
    { key: 'state', label: 'État', icon: 'pi-flag', kind: 'select',
      options: ['OPEN', 'DECIDED', 'REPLACED'].map(value => ({ value, label: countLook(value).label })) },
    { key: 'decision', label: 'Décision', icon: 'pi-check', kind: 'select',
      options: Object.entries(DECISION_LABELS).map(([value, label]) => ({ value, label })) },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' },
    { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  canDecide = this.auth.can(PERM.CASH_GAP_DECIDE);
  isOwner = this.auth.me()?.isOwner === true;
  query = signal<ListQuery>(emptyQuery());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  missing = signal(0);
  surplus = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  small = signal<SmallGaps | null>(null);
  selected = signal<GapRow | null>(null);
  choices = computed(() => { const g = this.selected(); return g ? decisionsFor(g) : []; });
  detailVisible = signal(false);
  decision = signal<GapDecision | null>(null);
  users = signal<UserOptionDto[]>([]);
  busy = signal(false);
  chargedTo: string | null = null;
  note = '';
  text = '';
  fmt = (a: number) => formatAmount(a);
  date = (d: string | null) => formatDate(d ?? '');

  private pending: Subscription | null = null;

  constructor() {
    this.cash.loadPots().pipe(takeUntilDestroyed()).subscribe();
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['potId', 'state', 'decision', 'from', 'to']);
      this.query.set(q);
      this.load(q);
    });
  }

  go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    const { potId, from, to } = toApiParams(q, false);
    const period = Object.fromEntries(Object.entries({ potId, from, to }).filter(([, v]) => v));
    this.svc.smallGaps(period).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: s => this.small.set(s), error: () => this.small.set(null) });
    this.pending = this.svc.gaps(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(g => ({ ...g, decisionLabel: g.decision ? DECISION_LABELS[g.decision] : '' }) as unknown as Record<string, unknown>));
        this.total.set(page.total);
        this.missing.set(page.missing);
        this.surplus.set(page.surplus);
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.missing.set(0);
        this.surplus.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    const g = row as unknown as GapRow;
    this.selected.set(g);
    this.decision.set(null);
    this.chargedTo = g.holderId;
    this.note = '';
    this.text = g.explanation ?? '';
    this.detailVisible.set(true);
    if (this.canDecide && g.state === 'OPEN' && this.users().length === 0) {
      this.userService.options().subscribe({ next: u => this.users.set(u), error: () => this.users.set([]) });
    }
  }

  explain(g: GapRow): void {
    this.run(this.svc.explain(g.id, this.text.trim()), 'Explication envoyée');
  }

  decide(g: GapRow): void {
    const decision = this.decision();
    if (!decision) return;
    this.run(this.svc.decide(g.id, {
      decision, note: this.note.trim() || null, chargedTo: decision === 'HOLDER' ? this.chargedTo : null,
    }), 'Décision enregistrée');
  }

  private run(call: Observable<unknown>, ok: string): void {
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        this.detailVisible.set(false);
        this.msgs.add({ severity: 'success', summary: ok });
        this.load(this.query());
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Action impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.svc.exportGaps(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `ecarts-de-caisse-${localDay(new Date())}.xlsx`);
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
