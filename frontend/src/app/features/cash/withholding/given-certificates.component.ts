import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, isFiltered } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PaperFormComponent, newPaper, paperOk } from './paper-form.component';
import { WithheldLine, WrongPaper, WithholdingApi } from './withholding.api';
import { GivenGroup, dayText, givenGroups, givenLook, monthText, pageOf, total } from './withholding-words';

/** « Attestations à donner » (RS11): one line per supplier and month, with everything to copy on TEJ; then its number comes back here. */
@Component({
  selector: 'app-given-certificates',
  imports: [ButtonComponent, FieldComponent, FilterBarComponent, GridComponent, IconComponent, MoneyComponent, PanelComponent, PaperFormComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="stack">
      <hydra-filter-bar listKey="withholding-given" [query]="query()" [filters]="filters()" [total]="shown().found.length" searchPlaceholder="Fournisseur, facture, n°…" [exporting]="exporting()"
                        (queryChange)="queryChange.emit($event)" (exportClick)="exportClick.emit()" />
      <hydra-grid [columns]="columns" [rows]="rows()" [total]="shown().found.length" [page]="query().page" [size]="query().size" [statusVisual]="look" [totals]="sums()" [filtered]="filtered()"
                  (clearFilters)="queryChange.emit(clear())" emptyText="Aucune attestation à faire." (rowClick)="show($any($event['key']))" (pageChange)="queryChange.emit({ ...query(), page: $event })" />
    </div>

    <hydra-panel [title]="one()?.party ?? ''" [(open)]="open" [dirty]="!!paper().number || !!reason()">
      @if (one(); as g) {
        <div class="form">
          <dl>
            <div><dt>Mois des paiements</dt><dd>{{ month(g.month) }}</dd></div>
            <div><dt>Matricule fiscal</dt><dd>@if (g.taxId) { {{ g.taxId }} } @else { <a [routerLink]="['/tresorerie/parties', g.partyId]">À compléter</a> }</dd></div>
            <div><dt>Montant de base</dt><dd><hydra-money [value]="g.base" /></dd></div>
            <div><dt>Retenue</dt><dd><strong><hydra-money [value]="g.amount" [unit]="true" /></strong></dd></div>
          </dl>
          <ul>
            @for (l of g.lines; track l.id) {
              <li><span><a [routerLink]="['/tresorerie/operations', l.movementId]">{{ l.number || 'Paiement en validation' }}</a>, {{ day(l.date) }}<small>{{ l.invoice ? 'Facture ' + l.invoice : 'Sans facture' }}. {{ l.rule }}</small></span>
                <span class="num">{{ rate(l) }} de <hydra-money [value]="l.base" /><br /><strong><hydra-money [value]="l.amount" /></strong></span></li>
            }
          </ul>
          @if (g.state === 'DONE' || g.state === 'WRONG') {
            @if (g.state === 'WRONG') {
              <p class="bad"><hydra-icon name="late" /> <span>L'attestation n° {{ g.certificate }} du {{ day(g.certificateOn) }} dit <hydra-money [value]="g.written!" /> TND, mais ses paiements ne gardent plus que
                <hydra-money [value]="g.amount" /> TND : un paiement a été annulé après. Annulez-la ici et sur TEJ{{ g.lines.length ? ', puis faites-en une nouvelle' : '' }}, et prévenez le fournisseur.</span></p>
            } @else { <p class="ok"><hydra-icon name="ok" /> <span>Attestation n° {{ g.certificate }} du {{ day(g.certificateOn) }}.</span></p> }
            @if (canWrite()) {
              @if (cancelling()) {
                <hydra-field label="Pourquoi l'annuler ?" for="gc-why" [error]="tried() && reason().trim().length < 3 ? 'Écrivez la raison.' : ''" help="Annulez-la aussi sur TEJ. Les paiements attendront une nouvelle attestation.">
                  <input #w id="gc-why" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(w.value)" /></hydra-field>
              } @else { <div><hydra-button kind="quiet" icon="remove" label="Annuler cette attestation" (press)="cancelling.set(true)" /></div> }
            }
          } @else if (g.state === 'WAITING') { <p class="note">L'attestation se fait quand le paiement est validé.</p> }
          @else {
            <p class="note">Faites l'attestation sur la plateforme TEJ avec ces chiffres, puis écrivez son numéro ici. HYDRA n'envoie rien à l'administration. À faire avant le {{ day(g.by) }}.</p>
            @if (canWrite()) { <app-paper-form [(paper)]="paper" [tried]="tried()" help="Celui donné par TEJ." /> }
          }
        </div>
      }
      <div foot>
        @if (canWrite() && one(); as g) {
          @if (g.state === 'TO_GIVE' || g.state === 'LATE') { <hydra-button kind="main" icon="ok" label="Attestation faite" [busy]="busy()" (press)="certify(g)" /> }
          @if (cancelling()) { <hydra-button kind="danger" icon="remove" label="Annuler l'attestation" [busy]="busy()" (press)="cancel(g)" /> }
        }
      </div>
    </hydra-panel>
  `,
  styles: `
    dd a, li a { color: var(--hy-brand); }
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .form { display: grid; gap: var(--hy-4); }
    dl { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); margin: 0; }
    dt, small, .note { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd, p { margin: 0; }
    ul { display: grid; margin: 0; padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; gap: var(--hy-3); padding-block: var(--hy-2); border-block-start: 1px solid var(--hy-line); }
    small { display: block; }
    .num { text-align: end; white-space: nowrap; font-size: var(--hy-text-s); }
    .bad { display: flex; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-bad-soft); color: var(--hy-bad); }
    .ok { display: flex; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ok-soft); color: var(--hy-ok); font-weight: 600; }
  `,
})
export class GivenCertificatesComponent {
  readonly lines = input.required<WithheldLine[]>();
  readonly wrong = input<WrongPaper[]>([]);
  readonly query = input.required<ListQuery>();
  readonly canWrite = input(false);
  readonly exporting = input(false);
  readonly queryChange = output<ListQuery>();
  readonly exportClick = output<void>();
  readonly changed = output<void>();
  private readonly api = inject(WithholdingApi);
  private readonly msgs = inject(MessageService);

  protected readonly month = monthText;
  protected readonly day = dayText;
  protected readonly look = givenLook;
  protected readonly rate = (l: WithheldLine) => String(l.rate).replace('.', ',') + '\u00a0%';
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly cancelling = signal(false);
  protected readonly reason = signal('');
  protected readonly paper = signal(newPaper());
  protected readonly one = signal<GivenGroup | null>(null);

  private readonly groups = computed(() => givenGroups(this.lines(), this.wrong()));
  protected readonly shown = computed(() => pageOf(this.groups(), this.query(), g => [g.party, g.certificate, ...g.lines.flatMap(l => [l.invoice, l.number])].join(' '), (g, k) => (k === 'month' ? g.month : g.state)));
  protected readonly sums = computed(() => ({ base: total(this.shown().found, g => g.base), amount: total(this.shown().found, g => g.amount) }));
  protected readonly rows = computed(() => this.shown().page.map(g => ({ ...g, monthText: monthText(g.month), by: g.state === 'DONE' || g.state === 'WRONG' ? '' : dayText(g.by) } as Record<string, unknown>)));
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'select', options: (['TO_GIVE', 'LATE', 'WRONG', 'DONE', 'WAITING'] as const).map(value => ({ value, label: givenLook(value).label })) },
    { key: 'month', label: 'Mois', icon: 'pi-calendar', kind: 'select', options: [...new Set(this.groups().map(g => g.month))].sort().reverse().map(value => ({ value, label: monthText(value) })) },
  ]);
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'party', label: 'Fournisseur' }, { key: 'monthText', label: 'Mois' }, { key: 'payments', label: 'Paiements' },
    { key: 'base', label: 'Base', kind: 'money' }, { key: 'amount', label: 'Retenue', kind: 'money' }, { key: 'by', label: 'À faire avant le' }, { key: 'certificate', label: 'N° d\'attestation' },
  ];

  protected clear(): ListQuery { return cleared(this.query()); }

  protected show(key: string): void {
    this.one.set(this.groups().find(g => g.key === key) ?? null);
    this.paper.set(newPaper());
    this.reason.set('');
    this.tried.set(false);
    this.cancelling.set(false);
    this.open.set(true);
  }

  protected certify(g: GivenGroup): void {
    this.tried.set(true);
    const p = this.paper();
    if (this.busy() || !paperOk(p)) return;
    this.busy.set(true);
    this.api.certify(g.lines.map(l => l.id), p.number.trim(), p.day).subscribe({ next: () => this.done('Attestation enregistrée'), error: e => this.fail(e) });
  }

  protected cancel(g: GivenGroup): void {
    this.tried.set(true);
    if (this.busy() || this.reason().trim().length < 3) return;
    this.busy.set(true);
    this.api.cancelGiven(g.certificateId!, this.reason().trim()).subscribe({ next: () => this.done('Attestation annulée'), error: e => this.fail(e) });
  }

  private done(summary: string): void { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary }); this.changed.emit(); }
  private fail(e: unknown): void { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); }
}
