import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked, viewChild } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { PurchaseTax, PurchaseTaxService, TaxValue, taxLimitsText, taxValueText } from '@app/core/services/purchase-tax.service';
import { dateText } from '@app/shared/forms/date-text';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { PurchaseTaxFormComponent } from './purchase-tax-form.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const today = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' });

/** T93 (docs/modules/purchase/taxes-achat.md): « Taxes sur les achats » of the page Entreprise → Taux: what the form of a supplier invoice proposes. */
@Component({
  selector: 'app-purchase-taxes',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, PurchaseTaxFormComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section>
      <h2>Taxes sur les achats et retenues</h2>
      <p class="hint">Les taxes sont proposées quand on saisit une facture de fournisseur. Une facture prend la valeur en vigueur à sa date ; celles déjà saisies ne changent pas. Les retenues sont proposées quand on paie. À confirmer par votre comptable.</p>
      @if (failed()) { <hydra-error text="Impossible de lire les taxes." (retry)="load()" /> }
      @else if (!taxes()) { <hydra-loading shape="small" /> }
      @for (g of groups(); track g.title) {
      <div class="title"><h3>{{ g.title }}</h3><hydra-button icon="add" [label]="g.add" (press)="form().show(null, g.withholding)" /></div>
      <ul>
        @for (t of g.list; track t.id) {
          <li>
            <div class="what">
              <strong>{{ t.name }}</strong>
              <small>{{ kind(t) }}</small>
              @if (limits(t); as l) { <small>{{ l }}</small> }
              @if (t.family === 'OTHER') {
                <label class="tick"><input type="checkbox" [checked]="t.withheldOn" [disabled]="busy() === t.id" (change)="run(t, api.withheldOn(t.id, !t.withheldOn), 'Base de la retenue changée')" /> La retenue à la source se calcule aussi sur elle</label>
              }
              @if (coming(t); as c) { <small class="next">{{ text(t, c.value) }}{{ limitsOf(c) }} à partir du {{ day(c.from) }}</small> }
              @if (t.stoppedFrom; as s) { <hydra-status [tone]="s > now ? 'info' : 'off'" [label]="(s > now ? 'S\\'arrête le ' : 'Arrêtée depuis le ') + day(s)" /> }
            </div>
            <span class="value">{{ t.now == null ? '—' : text(t, t.now) }}</span>
            <div class="do">
              @if (t.stoppedFrom) { <hydra-button kind="quiet" icon="redo" label="Proposer de nouveau" [busy]="busy() === t.id" (press)="run(t, api.resume(t.id), 'Taxe proposée de nouveau')" /> }
              @else {
                <hydra-button kind="quiet" icon="sign" label="Changer" (press)="t.followsVat ? changeVat.emit() : form().show(t)" />
                <hydra-button kind="quiet" icon="close" label="Arrêter" [busy]="busy() === t.id" (press)="stop(t)" />
              }
            </div>
            @if (t.values.length > 1) {
              <details>
                <summary>{{ t.values.length }} valeurs</summary>
                @for (v of t.values; track v.id) {
                  <div class="old"><span>{{ text(t, v.value) }}{{ limitsOf(v) }} à partir du {{ day(v.from) }}<small>{{ v.reason }}{{ v.by ? ' · saisi par ' + v.by : '' }}</small></span>
                    <hydra-button kind="quiet" icon="remove" label="Annuler" (press)="cancel(t, v)" /></div>
                }
              </details>
            }
          </li>
        } @empty { <li class="none">Aucune pour l'instant.</li> }
      </ul>
      }
    </section>
    <app-purchase-tax-form (saved)="load()" />
  `,
  styles: `
    :host { display: block; margin-block: var(--hy-6); }
    section { display: grid; gap: var(--hy-3); max-width: 860px; }
    h2, h3, p, ul { margin: 0; }
    h3 { font-size: var(--hy-text-m); }
    h2 { font-size: var(--hy-text-l); }
    .title { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-3); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; gap: var(--hy-2) var(--hy-4); align-items: center; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r);
      background: var(--hy-surface); }
    .what { display: grid; gap: 2px; justify-items: start; min-width: 0; }
    .value { font-size: var(--hy-text-l); font-weight: 700; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .do { display: flex; flex-wrap: wrap; justify-content: flex-end; min-width: 220px; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .tick { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); font-size: var(--hy-text-s); cursor: pointer; }
    .tick input { width: 18px; height: 18px; accent-color: var(--hy-brand); }
    .none { display: block; color: var(--hy-ink-2); }
    .next { color: var(--hy-brand-strong); font-weight: 600; }
    details { grid-column: 1 / -1; }
    summary { min-height: var(--hy-touch); display: flex; align-items: center; color: var(--hy-brand-strong); cursor: pointer; }
    .old { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); padding-block: var(--hy-2); border-block-start: 1px solid var(--hy-line); }
    @media (max-width: 720px) { li { grid-template-columns: minmax(0, 1fr) auto; } .do { grid-column: 1 / -1; justify-content: flex-start; } }
  `,
})
export class PurchaseTaxesComponent {
  /** Read again when it moves. */
  readonly version = input(0);
  /** The normal TVA is the one of the company: it is changed there. */
  readonly changeVat = output<void>();

  protected readonly api = inject(PurchaseTaxService);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  protected readonly form = viewChild.required(PurchaseTaxFormComponent);
  protected readonly taxes = signal<PurchaseTax[] | null>(null);
  protected readonly groups = computed(() => {
    const all = this.taxes();
    return all ? [{ title: 'Taxes des factures', add: 'Ajouter une taxe', withholding: false, list: all.filter(t => t.family !== 'WITHHOLDING') },
      { title: 'Retenues à la source', add: 'Ajouter une retenue', withholding: true, list: all.filter(t => t.family === 'WITHHOLDING') }] : [];
  });
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  protected readonly now = today();
  protected readonly day = dateText;

  constructor() { effect(() => { this.version(); untracked(() => this.load()); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.all().subscribe({ next: list => this.taxes.set(list), error: () => this.failed.set(true) });
  }

  protected text(t: PurchaseTax, value: number): string { return taxValueText(t.mode, value); }

  protected kind(t: PurchaseTax): string {
    if (t.followsVat) return 'Suit la TVA de la société';
    if (t.family === 'WITHHOLDING') return 'Gardée sur le paiement et versée à l\'État';
    return t.family === 'VAT' ? 'TVA' : t.inVatBase ? 'Autre taxe, entre dans la base de la TVA' : 'Autre taxe, hors base de la TVA';
  }

  protected limitsOf(v: TaxValue): string { const t = taxLimitsText(v.fromAmount, v.belowAmount); return t && ', ' + t; }

  /** The limits of today's value; the newest is first. */
  protected limits(t: PurchaseTax): string {
    const v = t.values.find(x => x.from <= this.now), text = v ? taxLimitsText(v.fromAmount, v.belowAmount) : '';
    return text && `Seulement ${text}`;
  }

  /** The next value to come; the newest is first. */
  protected coming(t: PurchaseTax): TaxValue | undefined { return t.values.filter(v => v.from > this.now).at(-1); }

  protected async stop(t: PurchaseTax): Promise<void> {
    if (!(await this.asker.ask({ title: `Arrêter « ${t.name} »`, text: t.family === 'WITHHOLDING' ? 'Elle ne sera plus proposée sur les paiements d\'aujourd\'hui ou après. Ceux déjà faits la gardent.' : 'Elle ne sera plus proposée sur les factures datées d\'aujourd\'hui ou après. Les factures déjà saisies la gardent.', yes: 'Oui, l\'arrêter', no: 'Non, la garder' }))) return;
    this.run(t, this.api.stop(t.id), 'Taxe arrêtée');
  }

  protected async cancel(t: PurchaseTax, v: TaxValue): Promise<void> {
    if (!(await this.asker.ask({ title: 'Annuler cette valeur', text: `${t.name} ${this.text(t, v.value)} à partir du ${dateText(v.from)}. ${t.family === 'WITHHOLDING' ? 'Les paiements qui l\'ont prise la gardent' : 'Les factures qui l\'ont prise la gardent'}.`, yes: 'Oui, annuler cette valeur', no: 'Non, la garder' }))) return;
    this.run(t, this.api.cancel(t.id, v.id), 'Valeur annulée');
  }

  protected run(t: PurchaseTax, call: Observable<void>, done: string): void {
    this.busy.set(t.id);
    call.subscribe({
      next: () => { this.busy.set(''); this.msgs.add({ severity: 'success', summary: done }); this.load(); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); this.load(); },
    });
  }
}
