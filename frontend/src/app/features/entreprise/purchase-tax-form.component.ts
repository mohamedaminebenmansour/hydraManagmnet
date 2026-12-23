import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { PurchaseTax, PurchaseTaxService, TaxFamily, TaxMode, taxValueText } from '@app/core/services/purchase-tax.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** Empty: no limit; NaN: not an amount. */
const limit = (text: string): number | null => {
  const t = text.replace(/\s/g, '');
  return !t ? null : /^\d{1,12}([.,]\d{1,3})?$/.test(t) ? Number(t.replace(',', '.')) : NaN;
};

/** « Ajouter une taxe » or « Changer » one (PX1, PX2): its value, its first day, and why. */
@Component({
  selector: 'app-purchase-tax-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="tax() ? 'Changer « ' + tax()!.name + ' »' : withholding() ? 'Ajouter une retenue à la source' : 'Ajouter une taxe'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        @if (!tax()) {
          @if (!withholding()) { <hydra-choice label="Sorte" [options]="families" [value]="family()" (valueChange)="setFamily($any($event))" /> }
          <hydra-field label="Nom" for="pt-name" [error]="tried() && nameBad() ? 'Écrivez le nom.' : ''" [help]="withholding() ? 'Pour qui elle est : par exemple « Fournisseur, société à 20 % ».' : 'Comme il est écrit sur les factures.'">
            <input #n id="pt-name" class="hy-input" maxlength="60" [value]="name()" (input)="name.set(n.value); dirty.set(true)" />
          </hydra-field>
          @if (family() === 'OTHER') {
            <hydra-choice label="Calcul" [options]="modes" [value]="mode()" (valueChange)="mode.set($any($event)); dirty.set(true)" />
            <label class="tick"><input type="checkbox" [checked]="inBase()" (change)="inBase.set(!inBase()); dirty.set(true)" />
              <span><strong>Entre dans la base de la TVA</strong><small>La TVA est alors calculée sur le HT plus cette taxe, comme pour la FODEC.</small></span></label>
          }
        }
        <div class="two">
          <hydra-field [label]="mode() === 'PERCENT' ? 'Valeur (%)' : 'Montant (TND)'" for="pt-value" [error]="tried() && valueBad() ? (mode() === 'PERCENT' ? 'Entre 0 et 100, deux décimales au plus.' : 'Un montant, trois décimales au plus.') : ''"
                       [help]="tax()?.now == null ? '' : 'Aujourd\\'hui : ' + text(tax()!.now!)">
            <input #v id="pt-value" class="hy-input num" inputmode="decimal" maxlength="12" [value]="value()" (input)="value.set(v.value); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="À partir du" for="pt-from" [error]="tried() && !from() ? 'Indiquez le premier jour.' : ''" [help]="withholding() ? 'La date du paiement décide.' : 'Les factures d\\'avant gardent leur valeur.'">
            <hydra-date-input inputId="pt-from" [value]="from()" (valueChange)="from.set($event); dirty.set(true)" />
          </hydra-field>
        </div>
        <div class="two">
          <hydra-field label="Seulement à partir de (TND TTC)" for="pt-min" [error]="tried() && limitsBad() ? 'Deux montants, le premier plus petit que le deuxième.' : ''" [help]="withholding() ? 'Le total de la facture. Vide : toujours.' : 'Vide : toujours.'">
            <input #a id="pt-min" class="hy-input num" inputmode="decimal" maxlength="14" [value]="min()" (input)="min.set(a.value); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="Et moins de (TND TTC)" for="pt-max" help="Vide : pas de limite.">
            <input #b id="pt-max" class="hy-input num" inputmode="decimal" maxlength="14" [value]="max()" (input)="max.set(b.value); dirty.set(true)" />
          </hydra-field>
        </div>
        <hydra-field label="Texte ou raison" for="pt-reason" [error]="tried() && reason().trim().length < 3 ? 'Écrivez la loi ou la raison.' : ''" help="Par exemple : loi de finances 2027, art. 12.">
          <input #r id="pt-reason" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(r.value); dirty.set(true)" />
        </hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .num { text-align: end; }
    .tick { display: flex; gap: var(--hy-3); align-items: flex-start; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); cursor: pointer; }
    .tick input { width: 20px; height: 20px; flex: none; accent-color: var(--hy-brand); }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class PurchaseTaxFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(PurchaseTaxService);
  private readonly msgs = inject(MessageService);

  protected readonly families: ChoiceOption[] = [{ value: 'OTHER', label: 'Autre taxe', icon: 'taxes' }, { value: 'VAT', label: 'TVA', icon: 'taxes' }];
  protected readonly modes: ChoiceOption[] = [{ value: 'PERCENT', label: 'Pourcentage du HT', icon: 'taxes' }, { value: 'AMOUNT', label: 'Montant fixe', icon: 'money' }];
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  /** null: a new one. */
  protected readonly tax = signal<PurchaseTax | null>(null);
  protected readonly family = signal<TaxFamily>('OTHER');
  protected readonly mode = signal<TaxMode>('PERCENT');
  protected readonly name = signal('');
  protected readonly inBase = signal(false);
  protected readonly value = signal('');
  protected readonly from = signal('');
  /** T100: only for a total from this amount, and under this one. */
  protected readonly min = signal('');
  protected readonly max = signal('');
  protected readonly withholding = computed(() => this.family() === 'WITHHOLDING');
  protected readonly reason = signal('');

  private readonly number = computed(() => {
    const t = this.value().trim();
    return (this.mode() === 'PERCENT' ? /^\d{1,3}([.,]\d{1,2})?$/ : /^\d{1,7}([.,]\d{1,3})?$/).test(t) ? Number(t.replace(',', '.')) : NaN;
  });
  protected readonly valueBad = computed(() => Number.isNaN(this.number()) || (this.mode() === 'PERCENT' && this.number() > 100));
  private readonly limits = computed(() => [this.min(), this.max()].map(limit));
  protected readonly limitsBad = computed(() => {
    const [from, below] = this.limits();
    return Number.isNaN(from) || Number.isNaN(below) || (below !== null && below! <= (from ?? 0));
  });
  protected readonly nameBad = computed(() => !this.tax() && this.name().trim().length < 2);

  /** withholding: a new one is a withholding rule. */
  show(tax: PurchaseTax | null, withholding = false): void {
    this.tax.set(tax);
    this.family.set(tax?.family ?? (withholding ? 'WITHHOLDING' : 'OTHER'));
    this.mode.set(tax?.mode ?? 'PERCENT');
    for (const s of [this.name, this.value, this.from, this.reason]) s.set('');
    for (const s of [this.inBase, this.dirty, this.tried]) s.set(false);
    // The limits of today stay, unless the person changes them.
    const last = tax?.values[0];
    this.min.set(last?.fromAmount ? String(last.fromAmount).replace('.', ',') : '');
    this.max.set(last?.belowAmount ? String(last.belowAmount).replace('.', ',') : '');
    this.open.set(true);
  }

  protected text(v: number): string { return taxValueText(this.mode(), v); }

  protected setFamily(f: TaxFamily): void {
    this.family.set(f);
    if (f === 'VAT') { this.mode.set('PERCENT'); this.inBase.set(false); }
    this.dirty.set(true);
  }

  protected save(): void {
    this.tried.set(true);
    if (this.busy() || this.nameBad() || this.valueBad() || this.limitsBad() || !this.from() || this.reason().trim().length < 3) return;
    const [fromAmount, belowAmount] = this.limits();
    const change = { value: this.number(), from: this.from(), reason: this.reason().trim(), fromAmount, belowAmount }, tax = this.tax();
    this.busy.set(true);
    (tax ? this.api.change(tax.id, change) : this.api.add({ ...change, name: this.name().trim(), family: this.family(), mode: this.mode(), inVatBase: this.inBase() })).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Enregistré' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
