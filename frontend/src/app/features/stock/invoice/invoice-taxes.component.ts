import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, signal, untracked } from '@angular/core';
import { toObservable, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap } from 'rxjs';
import { PurchaseTaxService, TaxInForce, taxLimitsText, taxValueText } from '@app/core/services/purchase-tax.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { TAX_GAP, TaxDraft, baseOf, byHand, calculate, emptyVat, expectedOf, fromList, onAnotherDay, totalTaxes } from './invoice-taxes';

/**
 * T93: the taxes of an invoice. One tap takes a tax of the company's list, with its amount calculated; the amount of the paper can be written instead.
 * Its parts stand in the grid of the form (`display: contents`).
 */
@Component({
  selector: 'app-invoice-taxes',
  imports: [ButtonComponent, FieldComponent, IconComponent, MoneyInputComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-field label="TVA" for="f-tva" [optional]="true" [help]="said(first())">
      <hydra-money-input inputId="f-tva" [value]="first().amount" [invalid]="first().bad" (valueChange)="write(first(), $event)" (unreadable)="readable(first(), $event)" />
      @if (vatList().length) {
        <div class="chips" role="group" aria-label="Taux de TVA">
          @for (t of vatList(); track t.name) {
            <button type="button" [class.on]="isFirst(t)" [attr.aria-pressed]="isFirst(t)" [title]="t.name" (click)="takeVat(t)">{{ text(t) }}</button>
          }
          @if (first().value != null && ht() && vatList().length > 1) { <button type="button" class="quiet" (click)="secondVat()">+ autre TVA</button> }
        </div>
      }
    </hydra-field>

    @for (t of extraVats(); track t.key) {
      <div class="line">
        <hydra-field [label]="'TVA n° ' + n(t) + ', sur quel HT'" [for]="'t-base-' + t.key"><hydra-money-input [inputId]="'t-base-' + t.key" [value]="t.base" (valueChange)="patch(t, { base: $event })" /></hydra-field>
        <hydra-field label="Montant" [for]="'t-' + t.key" [help]="said(t)">
          <hydra-money-input [inputId]="'t-' + t.key" [value]="t.amount" [invalid]="t.bad" (valueChange)="write(t, $event)" (unreadable)="readable(t, $event)" />
        </hydra-field>
        <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="remove(t)" />
        <div class="chips" role="group" [attr.aria-label]="'Taux de la TVA ' + n(t)">
          @for (x of vatList(); track x.name) { <button type="button" [class.on]="t.id === x.id && t.value === x.value" [title]="x.name" (click)="swap(t, x)">{{ text(x) }}</button> }
        </div>
      </div>
    }

    <div class="others">
      <span id="t-others">Autres taxes <small>facultatif</small></span>
      <div class="chips" role="group" aria-labelledby="t-others">
        @for (t of otherList(); track t.id) {
          <button type="button" [class.on]="has(t)" [attr.aria-pressed]="has(t)" (click)="toggle(t)">{{ t.name }} {{ text(t) }}</button>
        }
        <button type="button" class="quiet" (click)="add()">+ autre taxe</button>
      </div>
      @if (failed()) { <p class="wait"><hydra-icon name="late" /><span>La liste des taxes n'a pas pu être chargée : recopiez les montants, ou <button type="button" class="link" (click)="again.update(up)">réessayez</button>.</span></p> }
      @if (gone().length) { <p class="wait"><hydra-icon name="info" /><span>{{ gone().join(', ') }} : pas en vigueur à cette date dans votre liste. Le montant écrit est gardé.</span></p> }
      @for (o of outside(); track o) { <p class="wait"><hydra-icon name="info" /><span>{{ o }}</span></p> }
    </div>
    @for (t of others(); track t.key) {
      <div class="line">
        @if (isHand(t)) {
          <hydra-field label="Nom de la taxe" [for]="'t-name-' + t.key"><input #n [id]="'t-name-' + t.key" class="hy-input" maxlength="60" [value]="t.name" (input)="patch(t, { name: n.value })" /></hydra-field>
        } @else { <p class="name"><strong>{{ t.name }}</strong><small>{{ t.inVatBase ? 'Entre dans la base de la TVA' : 'Hors base de la TVA' }}</small></p> }
        <hydra-field label="Montant" [for]="'t-' + t.key" [help]="said(t)">
          <hydra-money-input [inputId]="'t-' + t.key" [value]="t.amount" [invalid]="t.bad" (valueChange)="write(t, $event)" (unreadable)="readable(t, $event)" />
        </hydra-field>
        <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="remove(t)" />
      </div>
    }
    @if (error()) { <p class="bad wide" tabindex="-1"><hydra-icon name="late" /> {{ error() }}</p> }
  `,
  styles: `
    :host { display: contents; }
    .others, .line, .wide { grid-column: 1 / -1; min-width: 0; }
    .others { display: grid; gap: var(--hy-2); }
    .others > span { font-weight: 600; }
    .others > span small { font-weight: 400; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .line { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto; gap: var(--hy-2) var(--hy-3); align-items: start; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .line > hydra-button { margin-block-start: 28px; } /* level with the control, under its label */
    .line .chips { grid-column: 1 / -1; }
    .name { display: grid; gap: var(--hy-1); margin: 0; }
    .name small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .chips { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .chips button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-brand-strong);
      font: 500 var(--hy-text)/1 var(--hy-font); cursor: pointer; }
    .chips button:hover { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .chips .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); font-weight: 700; }
    .chips .quiet { border-style: dashed; color: var(--hy-ink-2); }
    button:focus-visible { outline: 3px solid var(--hy-focus); }
    .wait, .bad { display: flex; gap: var(--hy-2); margin: 0; font-size: var(--hy-text-s); font-weight: 600; }
    .wait { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
    .link { padding: 0; border: 0; background: none; color: inherit; font: inherit; text-decoration: underline; cursor: pointer; }
    @media (max-width: 640px) { .line { grid-template-columns: minmax(0, 1fr); } .line > hydra-button { margin-block-start: 0; justify-self: start; } }
  `,
})
export class InvoiceTaxesComponent {
  readonly ht = input.required<number | null>();
  /** Day of the invoice: it decides the list and its values (PX2). */
  readonly date = input.required<string>();
  /** The usual TVA of the supplier (T92): proposed first. */
  readonly usual = input<number | null | undefined>(null);
  readonly error = input<string | null | undefined>('');
  /** The first one is always the main TVA. */
  readonly drafts = model.required<TaxDraft[]>();

  private readonly api = inject(PurchaseTaxService);
  private next = 1;
  private readonly list = signal<TaxInForce[]>([]);
  protected readonly failed = signal(false);
  protected readonly gone = signal<string[]>([]);
  protected readonly again = signal(0);
  protected readonly up = (n: number) => n + 1;
  private readonly asked = computed(() => ({ day: this.date(), again: this.again() }));

  protected readonly first = computed(() => this.drafts()[0]);
  protected readonly extraVats = computed(() => this.drafts().slice(1).filter(t => t.family === 'VAT'));
  protected readonly others = computed(() => this.drafts().filter(t => t.family === 'OTHER'));
  protected readonly otherList = computed(() => this.list().filter(t => t.family === 'OTHER'));
  /** T100: a tax kept on a total outside its limits is said, never removed. */
  protected readonly outside = computed(() => {
    const ht = this.ht(), total = (ht ?? 0) + totalTaxes(this.drafts());
    return ht == null ? [] : this.list().filter(t => this.has(t) && ((t.from != null && total < t.from) || (t.below != null && total >= t.below)))
      .map(t => `${t.name} ${taxValueText(t.mode, t.value)} : prévue ${taxLimitsText(t.from, t.below)}. Cette facture fait ${moneyText(total)}.`);
  });
  /** The usual rate of the supplier comes first, also when it is not in the list of the company. */
  protected readonly vatList = computed(() => {
    const all = this.list().filter(t => t.family === 'VAT'), usual = this.usual();
    if (usual == null) return all;
    const known = all.find(t => t.value === usual);
    const mine: TaxInForce = known ?? { id: '', name: `TVA ${taxValueText('PERCENT', usual)}`, family: 'VAT', mode: 'PERCENT', value: usual, inVatBase: false };
    return [mine, ...all.filter(t => t !== known)];
  });

  constructor() {
    toObservable(this.asked).pipe(switchMap(a => this.api.on(a.day).pipe(catchError(() => of(null)))), takeUntilDestroyed()).subscribe(list => {
      this.failed.set(!list);
      if (!list) return;
      this.list.set(list);
      const r = onAnotherDay(this.drafts(), list);
      this.gone.set(r.gone);
      this.set(r.drafts);
    });
    effect(() => { this.ht(); untracked(() => this.set(this.drafts())); });
  }

  protected text(t: TaxInForce): string { return taxValueText(t.mode, t.value); }
  protected n(t: TaxDraft): number { return this.extraVats().indexOf(t) + 2; }
  protected isFirst(t: TaxInForce): boolean { return this.first().value === t.value && this.first().name === t.name; }
  protected has(t: TaxInForce): boolean { return this.drafts().some(d => d.id === t.id); }
  protected isHand(t: TaxDraft): boolean { return !t.id; }

  /** « 19 % sur 1 010,000 », and the calculation when the paper says something else (PX6). */
  protected said(t: TaxDraft): string {
    const right = expectedOf(this.ht(), this.drafts(), t);
    if (t.value == null || right == null) return '';
    const how = t.mode === 'PERCENT' ? `${taxValueText('PERCENT', t.value)} sur ${moneyText(baseOf(this.ht(), this.drafts(), t)!)}` : '';
    return t.typed && Math.abs((t.amount ?? 0) - right) > TAX_GAP ? `Calcul${how ? ' ' + how : ''} : ${moneyText(right)}. Le montant du papier est gardé.` : how;
  }

  protected takeVat(t: TaxInForce): void { this.swap(this.first(), t); }

  protected swap(old: TaxDraft, t: TaxInForce): void {
    this.set(this.drafts().map(d => (d.key === old.key ? { ...fromList(t, d.key), id: t.id || null, base: d.base } : d)));
  }

  protected secondVat(): void {
    const used = this.drafts().filter(d => d.family === 'VAT').map(d => d.value);
    const t = this.vatList().find(x => !used.includes(x.value) && x.value > 0) ?? this.vatList()[0];
    this.set([...this.drafts(), { ...fromList(t, this.next++), id: t.id || null }]);
  }

  protected toggle(t: TaxInForce): void {
    this.set(this.has(t) ? this.drafts().filter(d => d.id !== t.id) : [...this.drafts(), fromList(t, this.next++)]);
  }

  protected add(): void { this.set([...this.drafts(), byHand(this.next++)]); }
  protected remove(t: TaxDraft): void { this.set(this.drafts().filter(d => d.key !== t.key)); }
  protected patch(t: TaxDraft, change: Partial<TaxDraft>): void { this.set(this.drafts().map(d => (d.key === t.key ? { ...d, ...change } : d))); }

  /** The paper wins (PX6). The main TVA emptied by hand is a TVA not chosen. */
  protected write(t: TaxDraft, amount: number | null): void {
    const now = this.drafts().find(d => d.key === t.key);
    if (!now || amount === now.amount) return;
    this.patch(now, amount == null && !now.bad && now.key === this.first().key ? emptyVat(now.key) : { amount, typed: true });
  }
  protected readable(t: TaxDraft, bad: boolean): void { if (bad !== t.bad) this.patch(t, { bad }); }

  private set(all: TaxDraft[]): void {
    const now = calculate(this.ht(), all);
    if (now.some((t, i) => t !== this.drafts()[i]) || now.length !== this.drafts().length) this.drafts.set(now);
  }
}
