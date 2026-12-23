import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, isFiltered } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PaperFormComponent, newPaper, paperOk } from './paper-form.component';
import { ClientBoard, ClientRow, ReceivedPaper, WithholdingApi } from './withholding.api';
import { clientLook, dayText, pageOf, total } from './withholding-words';

const left = (a: number, b: number) => Math.max(0, Math.round((a - b) * 1000) / 1000);

/** « Attestations à recevoir » (RS12): the tax the clients kept on our décomptes. Without their paper, it is paid twice. */
@Component({
  selector: 'app-received-certificates',
  imports: [ButtonComponent, FieldComponent, FilterBarComponent, GridComponent, IconComponent, MoneyComponent, MoneyInputComponent, PanelComponent, PaperFormComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="stack">
      <hydra-filter-bar listKey="withholding-received" [query]="query()" [filters]="filters" [total]="shown().found.length" searchPlaceholder="Client, marché, chantier…" [exporting]="exporting()"
                        (queryChange)="queryChange.emit($event)" (exportClick)="exportClick.emit()" />
      <hydra-grid [columns]="columns" [rows]="rows()" [total]="shown().found.length" [page]="query().page" [size]="query().size" [statusVisual]="look" [totals]="sums()" [filtered]="filtered()"
                  (clearFilters)="queryChange.emit(clear())" emptyText="Aucun décompte avec une retenue." (rowClick)="show($any($event['billId']))" (pageChange)="queryChange.emit({ ...query(), page: $event })" />
    </div>

    <hydra-panel [title]="one() ? 'Décompte n° ' + one()!.number + ', ' + one()!.client : ''" [(open)]="open" [dirty]="!!paper().number || !!reason()">
      @if (one(); as r) {
        <div class="form">
          <dl>
            <div><dt>Marché</dt><dd><a [routerLink]="['/marches', r.marketId]">{{ r.market || r.project }}</a></dd></div>
            <div><dt>Payé le</dt><dd>{{ r.paidOn ? day(r.paidOn) : 'Pas encore en entier' }}</dd></div>
            <div><dt>Retenue à la source</dt><dd><hydra-money [value]="r.tax" /></dd></div>
            <div><dt>Retenue de TVA</dt><dd><hydra-money [value]="r.vat" /></dd></div>
          </dl>
          @for (c of r.certificates; track c.id) {
            <div class="paper"><span><strong>N° {{ c.number }}</strong> du {{ day(c.issuedOn) }}<small>{{ money(c.amount) }} de retenue, {{ money(c.vatAmount) }} de TVA{{ c.note ? '. ' + c.note : '' }}</small></span>
              @if (mayWrite()) { <hydra-button kind="quiet" icon="remove" label="Annuler" (press)="reason.set(''); tried.set(false); gone.set(c)" /> }</div>
          }
          @if (r.state === 'GAP') { <p class="bad"><hydra-icon name="late" /> <span>Les attestations reçues et le décompte ne disent pas le même montant. Demandez au client ce qui manque ou l'explication.</span></p> }
          @if (gone(); as c) {
            <hydra-field [label]="'Pourquoi annuler l\\'attestation n° ' + c.number + ' ?'" for="rc-why" [error]="tried() && reason().trim().length < 3 ? 'Écrivez la raison.' : ''">
              <input #w id="rc-why" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(w.value)" /></hydra-field>
          } @else if (mayWrite() && r.state !== 'RECEIVED') {
            <h3>Attestation reçue</h3>
            <app-paper-form [(paper)]="paper" [tried]="tried()" help="Écrit sur le papier du client." />
            <div class="two">
              <hydra-field label="Retenue à la source" for="rc-tax"><hydra-money-input inputId="rc-tax" [value]="tax()" (valueChange)="tax.set($event)" /></hydra-field>
              <hydra-field label="Retenue de TVA" for="rc-vat" [error]="tried() && !(tax() ?? 0) && !(vat() ?? 0) ? 'Recopiez au moins un montant.' : ''"><hydra-money-input inputId="rc-vat" [value]="vat()" (valueChange)="vat.set($event)" /></hydra-field>
            </div>
            <p class="note">Les montants viennent du décompte. Corrigez-les si le papier dit autre chose.</p>
          }
        </div>
      }
      <div foot>
        @if (mayWrite() && one(); as r) {
          @if (gone(); as c) { <hydra-button kind="danger" icon="remove" label="Annuler l'attestation" [busy]="busy()" (press)="cancel(c)" /> }
          @else if (r.state !== 'RECEIVED') { <hydra-button kind="main" icon="ok" label="Enregistrer l'attestation" [busy]="busy()" (press)="save(r)" /> }
        }
      </div>
    </hydra-panel>
  `,
  styles: `
    dd a { color: var(--hy-brand); }
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .form { display: grid; gap: var(--hy-4); }
    dl { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); margin: 0; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); align-items: start; }
    dt, small, .note { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd, p, h3 { margin: 0; }
    h3 { font-size: var(--hy-text); }
    small { display: block; }
    .paper { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .bad { display: flex; gap: var(--hy-2); color: var(--hy-bad); font-weight: 600; }
  `,
})
export class ReceivedCertificatesComponent {
  readonly board = input.required<ClientBoard>();
  readonly query = input.required<ListQuery>();
  readonly exporting = input(false);
  readonly queryChange = output<ListQuery>();
  readonly exportClick = output<void>();
  readonly changed = output<void>();
  private readonly api = inject(WithholdingApi);
  private readonly msgs = inject(MessageService);

  protected readonly day = dayText;
  protected readonly money = moneyText;
  protected readonly look = clientLook;
  protected readonly mayWrite = computed(() => this.board().mayWrite);
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly one = signal<ClientRow | null>(null);
  /** The certificate being cancelled. */
  protected readonly gone = signal<ReceivedPaper | null>(null);
  protected readonly reason = signal('');
  protected readonly paper = signal(newPaper());
  protected readonly tax = signal<number | null>(null);
  protected readonly vat = signal<number | null>(null);

  protected readonly shown = computed(() => pageOf(this.board().rows, this.query(), r => [r.client, r.market, r.project, ...r.certificates.map(c => c.number)].join(' '), r => r.state));
  protected readonly sums = computed(() => ({ tax: total(this.shown().found, r => r.tax), vat: total(this.shown().found, r => r.vat) }));
  protected readonly rows = computed(() => this.shown().page.map(r => ({ ...r, bill: 'n° ' + r.number, paid: dayText(r.paidOn), papers: r.certificates.map(c => c.number).join(', ') } as Record<string, unknown>)));
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly filters: FilterDef[] = [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'select', options: (['TO_CLAIM', 'GAP', 'RECEIVED', 'NOT_PAID'] as const).map(value => ({ value, label: clientLook(value).label })) },
  ];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'client', label: 'Client' }, { key: 'market', label: 'Marché' }, { key: 'bill', label: 'Décompte' }, { key: 'paid', label: 'Payé le' },
    { key: 'tax', label: 'Retenue à la source', kind: 'money' }, { key: 'vat', label: 'Retenue de TVA', kind: 'money' }, { key: 'papers', label: 'N° d\'attestation' },
  ];

  protected clear(): ListQuery { return cleared(this.query()); }

  protected show(billId: string): void {
    const r = this.board().rows.find(x => x.billId === billId) ?? null;
    this.one.set(r);
    this.paper.set(newPaper());
    this.tax.set(r && left(r.tax, r.receivedTax));
    this.vat.set(r && left(r.vat, r.receivedVat));
    this.reason.set('');
    this.gone.set(null);
    this.tried.set(false);
    this.open.set(true);
  }

  protected save(r: ClientRow): void {
    this.tried.set(true);
    const p = this.paper(), amount = this.tax() ?? 0, vatAmount = this.vat() ?? 0;
    if (this.busy() || !paperOk(p) || amount + vatAmount <= 0) return;
    this.busy.set(true);
    this.api.receive({ billId: r.billId, number: p.number.trim(), issuedOn: p.day, amount, vatAmount, note: null }).subscribe({ next: () => this.done('Attestation enregistrée'), error: e => this.fail(e) });
  }

  protected cancel(c: ReceivedPaper): void {
    this.tried.set(true);
    if (this.busy() || this.reason().trim().length < 3) return;
    this.busy.set(true);
    this.api.cancelReceived(c.id, this.reason().trim()).subscribe({ next: () => this.done('Attestation annulée'), error: e => this.fail(e) });
  }

  private done(summary: string): void { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary }); this.changed.emit(); }
  private fail(e: unknown): void { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); }
}
