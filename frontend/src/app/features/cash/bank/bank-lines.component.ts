import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { Subscription } from 'rxjs';
import { BankCreateBody, BankService, serverCode, serverMessage } from '@app/core/services/bank.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { BankLine, BankProposal, BankTwin, bankLineLook, bankLineState } from '@app/core/models/bank.model';
import { formatAmount, formatDate } from '@app/core/models/cash.model';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { BankCreateComponent } from './bank-create.component';
import { BankTabsComponent } from './bank-tabs.component';
import { BankTwinsComponent } from './bank-twins.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';

const STATUS_OPTIONS = [
  { value: 'UNEXPLAINED', label: 'À expliquer' },
  { value: 'MATCHED', label: 'Rapprochées' },
  { value: 'TO_REVIEW', label: 'À vérifier (créées depuis la banque)' },
  { value: 'TO_APPROVE', label: 'À valider (deuxième personne)' },
  { value: 'ALL', label: 'Toutes' },
];
const AGE_OPTIONS = [
  { value: '0_30', label: 'Moins de 30 jours' },
  { value: '31_90', label: '31 à 90 jours' },
  { value: 'OVER_90', label: 'Plus de 90 jours' },
];

/**
 * V1.2 (R4, R16, `39` §9.1-4) — « À expliquer »: bank lines not yet linked to a HYDRA movement, aged. One click on a
 * line opens what can be done: « Rapprocher » with a proposed movement, « Créer l'opération » (fees, a transfer
 * nobody entered), or « Délier » for a linked line. Filters in the URL, total of the filtered rows, Excel export.
 */
@Component({
    selector: 'app-bank-lines',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [RouterLink, ButtonModule, DialogModule, BankCreateComponent, BankTwinsComponent, FilterBarComponent, GridComponent, BankTabsComponent],
    template: `
    <section class="bl">
      <header class="head">
        <div>
          <h1><i class="pi pi-question-circle" aria-hidden="true"></i> À expliquer</h1>
          <p>Lignes des relevés bancaires sans opération HYDRA. La banque fait foi.</p>
        </div>
        <a class="back" [routerLink]="'/tresorerie/caisses'"><i class="pi pi-arrow-left" aria-hidden="true"></i> Caisses et banques</a>
      </header>

      <app-bank-tabs />

      <hydra-filter-bar listKey="bank-lines" [query]="query()" [filters]="filters()" [total]="total()"
                        [defaultViews]="views" searchPlaceholder="Libellé de la banque…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Total des lignes filtrées : <strong>{{ fmt(totalAmount()) }}</strong></p>

      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look"
                  emptyText="Rien à expliquer pour ces filtres."
                  (rowClick)="openLine($event)" (pageChange)="toPage($event)" (retry)="load(query())" />

      <p-dialog [header]="'Ligne du ' + (line()?.opDate ? date(line()!.opDate) : '')" [(visible)]="lineVisible"
                [modal]="true" [style]="{ width: 'min(640px, 96vw)' }">
        @if (line(); as l) {
          <p><strong>{{ l.label }}</strong> — {{ fmt(l.amount) }} ({{ l.potName }})</p>
          @if (l.status === 'UNMATCHED' && l.proposedBy) {
            <div class="prop-wait">
              <p><i class="pi pi-user-plus" aria-hidden="true"></i> Opération proposée par <strong>{{ l.proposedBy }}</strong>
                @if (l.proposedLabel) { : « {{ l.proposedLabel }} »}@if (l.proposedParty) {, payée à <strong>{{ l.proposedParty }}</strong>}@if (l.proposedRefs) {, bon de livraison <strong>{{ l.proposedRefs }}</strong>}. Une autre personne la valide.</p>
              @for (w of deliveries(); track w) { <p class="warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ w }}</p> }
              @if (entered().length) {
                <p class="warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Attention : HYDRA a déjà
                  {{ entered().length === 1 ? 'une opération' : entered().length + ' opérations' }} de ce montant. La valider
                  compterait peut-être cet argent deux fois.</p>
              }
              @if (twins().length) { <app-bank-twins [line]="l" [twins]="twins()" [busy]="busy()" (link)="match(l, $event)" /> }
              <p-button label="Valider l'opération" icon="pi pi-check" [loading]="busy()"
                        (onClick)="create(l)" />
              <p-button label="Retirer la proposition" icon="pi pi-times" severity="secondary" [text]="true"
                        [loading]="busy()" (onClick)="drop(l)" />
            </div>
          } @else if (l.status === 'UNMATCHED') {
            <h3>Rapprocher avec une opération HYDRA</h3>
            @if (proposals().length === 0) {
              <p class="muted">Aucune opération validée de ce compte avec ce montant à moins d'un mois.</p>
            }
            <ul class="props">
              @for (p of proposals(); track p.movementId) {
                <li>
                  <span>{{ p.number || 'Sans n°' }} · {{ date(p.movementDate) }} · {{ p.label || '' }}
                    @if (p.partyName) { · {{ p.partyName }} } · {{ p.daysApart }} j d'écart</span>
                  <button pButton label="Rapprocher" icon="pi pi-link" size="small" [loading]="busy()"
                          (click)="match(l, p)"></button>
                </li>
              }
            </ul>
            @if (entered().length > 1) {
              <div class="entered">
                <p><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Ces {{ entered().length }} opérations déjà
                  saisies font ensemble {{ fmt(l.amount) }} :</p>
                <ul>
                  @for (p of entered(); track p.movementId) {
                    <li>{{ p.number || 'Sans n°' }} · {{ date(p.movementDate) }} · {{ fmt(p.amount) }}
                      @if (p.partyName) { · {{ p.partyName }} }</li>
                  }
                </ul>
                <p-button label="Rapprocher avec ces opérations" icon="pi pi-link" [loading]="busy()" (onClick)="matchGroup(l)" />
              </div>
            }
            @if (twins().length) { <app-bank-twins [line]="l" [twins]="twins()" [busy]="busy()" (link)="match(l, $event)" /> }
            <h3>Ou créer l'opération</h3>
            <p class="muted">Pour ce que la banque montre et que personne n'a saisi (frais, virement). Elle sera
              validée à la date de la banque et liée à cette ligne.</p>
            <app-bank-create [line]="l" [doubled]="entered().length + twins().length > 0" [busy]="busy()" (create)="create(l, $event)" />
          } @else {
            <p><i class="pi pi-check-circle ok" aria-hidden="true"></i> Rapprochée
              @if (l.matchedAuto) { automatiquement } avec
              @if (l.parts > 0) { {{ l.parts }} opérations : {{ l.movementNumber }}. } @else {
                <a [routerLink]="['/tresorerie/operations', l.movementId]">{{ l.movementNumber || "l'opération" }}</a>.
              }</p>
            @if (l.toReview) {
              <p class="muted"><i class="pi pi-eye" aria-hidden="true"></i> Créée depuis la banque au-delà du seuil :
                à vérifier (fournisseur, chantier, type d'argent). En cas d'erreur : « Contre-passer » sur l'opération.</p>
              @if (canReview) {
                <p-button label="Vu" icon="pi pi-eye" [loading]="busy()" (onClick)="reviewed(l)" />
              }
            }
            <p-button label="Délier" icon="pi pi-times" severity="danger" [outlined]="true" [loading]="busy()"
                      (onClick)="unmatch(l)" />
          }
        }
      </p-dialog>
    </section>
  `,
    styles: [`
    .bl { display: flex; flex-direction: column; gap: 12px; }
    .head { display: flex; justify-content: space-between; align-items: flex-end; gap: 8px; flex-wrap: wrap; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .back { color: #475569; text-decoration: none; font-size: 13px; font-weight: 600; }
    .sum { margin: 0; color: #475569; }
    .props { list-style: none; padding: 0; display: flex; flex-direction: column; gap: 6px; }
    .props li { display: flex; justify-content: space-between; gap: 8px; align-items: center;
                border: 1px solid #e2e8f0; border-radius: 8px; padding: 6px 10px; }
    .entered { border: 1px solid #fcd34d; background: #fffbeb; border-radius: 8px; padding: 8px 12px; margin-top: 12px; }
    .entered p { margin: 0 0 6px; } .entered ul { margin: 0 0 10px; padding-inline-start: 18px; }
    .warn { color: #b45309; font-weight: 600; }
    .muted { color: #64748b; }
    .ok { color: #15803d; }
    .prop-wait { border: 1px solid #ddd6fe; background: #f5f3ff; border-radius: 8px; padding: 8px 12px; }
    h3 { font-size: 14px; margin: 14px 0 6px; }
  `]
})
export class BankLinesComponent {
  private bank = inject(BankService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);
  private auth = inject(AuthService);
  canReview = this.auth.can(PERM.PERIOD_CLOSE);

  readonly look = bankLineLook;
  readonly views: ListView[] = [
    { name: 'Plus de 90 jours', params: { age: 'OVER_90' } },
    { name: 'Déjà rapprochées', params: { status: 'MATCHED' } },
    { name: 'À vérifier', params: { status: 'TO_REVIEW' } },
    { name: 'À valider', params: { status: 'TO_APPROVE' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'opDate', label: 'Date', kind: 'date' },
    { key: 'potName', label: 'Compte' },
    { key: 'label', label: 'Libellé', card: 'title' },
    { key: 'amount', label: 'Montant', kind: 'money' },
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'movementNumber', label: 'Opération', kind: 'mono' },
  ];

  private accountOptions = signal<{ value: string; label: string }[]>([]);
  filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-tag', kind: 'select', options: STATUS_OPTIONS },
    { key: 'age', label: 'Ancienneté', icon: 'pi-clock', kind: 'select', options: AGE_OPTIONS },
    { key: 'potId', label: 'Compte', icon: 'pi-building-columns', kind: 'select', options: this.accountOptions() },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' },
    { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  query = signal<ListQuery>(emptyQuery());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  totalAmount = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  busy = signal(false);
  line = signal<BankLine | null>(null);
  proposals = signal<BankProposal[]>([]);
  /** D154: operations already entered that make this amount, alone or together. */
  entered = signal<BankProposal[]>([]);
  /** T133: what may be this line on another date, another account or with another amount. */
  twins = signal<BankTwin[]>([]);
  lineVisible = signal(false);
  /** BL9: what the delivery note of a waiting proposal says, for who validates it. */
  deliveries = signal<string[]>([]);
  fmt = (a: number) => formatAmount(a);
  date = formatDate;

  private pending: Subscription | null = null;

  constructor() {
    const keys = ['status', 'age', 'potId', 'from', 'to'];
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, keys);
      this.query.set(q);
      this.load(q);
    });
    this.bank.accounts().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.accountOptions.set(list.map(a => ({ value: a.potId, label: a.name }))),
      error: () => this.accountOptions.set([]),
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
    this.pending = this.bank.lines(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(l => ({ ...l, state: bankLineState(l) })) as unknown as Record<string, unknown>[]);
        this.total.set(page.total);
        this.totalAmount.set(page.totalAmount);
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.totalAmount.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  openLine(row: Record<string, unknown>): void {
    const l = row as unknown as BankLine;
    this.line.set(l);
    this.deliveries.set([]);
    if (l.status === 'UNMATCHED' && l.proposedPartyId && l.proposedRefs) {
      this.bank.deliveries(l.proposedPartyId, l.proposedRefs).subscribe({ next: w => this.deliveries.set(w), error: () => this.deliveries.set([]) });
    }
    this.proposals.set([]);
    this.entered.set([]);
    this.twins.set([]);
    this.lineVisible.set(true);
    if (l.status === 'UNMATCHED') {
      this.bank.proposals(l.id).subscribe({ next: p => this.proposals.set(p), error: () => this.proposals.set([]) });
      this.loadEntered(l);
    }
  }

  private loadEntered(l: BankLine): void {
    this.bank.alreadyEntered(l.id).subscribe({
      next: p => { if (this.line()?.id === l.id) this.entered.set(p); },
      error: () => this.entered.set([]),      // the server still refuses to create the double
    });
    this.bank.twins(l.id).subscribe({
      // Same account, same amount, within a month: already in the list above.
      next: list => { if (this.line()?.id === l.id) this.twins.set(list.filter(t => !this.shown(l, t))); },
      error: () => this.twins.set([]),
    });
  }

  private shown(l: BankLine, t: BankTwin): boolean {
    return t.canLink && Math.abs(Date.parse(t.movementDate) - Date.parse(l.opDate)) <= 31 * 86_400_000;
  }

  matchGroup(l: BankLine): void {
    this.act(this.bank.matchGroup(l.id, this.entered().map(p => p.movementId)), 'Ligne rapprochée');
  }

  match(l: BankLine, p: { movementId: string }): void {
    this.act(this.bank.match(l.id, p.movementId), 'Ligne rapprochée');
  }

  create(l: BankLine, body: BankCreateBody = {}): void {
    this.busy.set(true);
    this.bank.createMovement(l.id, { ...body, notEntered: this.entered().length + this.twins().length > 0 }).subscribe({
      next: r => {
        this.busy.set(false);
        this.lineVisible.set(false);
        this.msgs.add(r.status === 'PROPOSED'
          ? { severity: 'info', summary: 'Opération proposée', detail: 'Une autre personne doit la valider.' }
          : { severity: 'success', summary: 'Opération créée et rapprochée' });
        this.load(this.query());
      },
      error: err => {
        this.busy.set(false);
        if (serverCode(err) === 'ALREADY_ENTERED' || serverCode(err) === 'MAYBE_ENTERED') this.loadEntered(l);
        this.msgs.add({ severity: 'error', summary: 'Action impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }

  reviewed(l: BankLine): void {
    this.act(this.bank.reviewed(l.id), 'Opération vérifiée');
  }

  drop(l: BankLine): void {
    this.act(this.bank.dropProposal(l.id), 'Proposition retirée');
  }

  unmatch(l: BankLine): void {
    this.act(this.bank.unmatch(l.id), 'Ligne déliée');
  }

  private act(call: import('rxjs').Observable<unknown>, ok: string): void {
    this.busy.set(true);
    call.subscribe({
      next: () => {
        this.busy.set(false);
        this.lineVisible.set(false);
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
    this.bank.exportLines(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `banque-a-expliquer-${new Date().toISOString().slice(0, 10)}.xlsx`);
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
