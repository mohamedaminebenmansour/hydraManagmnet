import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { tooFarAhead } from '@app/shared/forms/date-text';
import { AuthService } from '@app/core/auth.service';
import { MONEY_KIND_LABELS, NATURE_OPTIONS } from '@app/core/models/cash.model';
import { PERM } from '@app/core/permissions';
import { PurchaseService } from '@app/core/services/purchase.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PaymentModeFieldsComponent } from '../voucher/payment-mode-fields.component';
import { OperationState } from './operation.state';

/**
 * « Plus d'options »: what is right without being touched in the usual case. The closed line says what is inside (date, mode),
 * so nothing is hidden, and it opens by itself when something in it is missing.
 */
@Component({
  selector: 'app-operation-options',
  imports: [DateInputComponent, FieldComponent, FileInputComponent, IconComponent, MoneyInputComponent, PaymentModeFieldsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button type="button" class="head" [attr.aria-expanded]="open()" aria-controls="op-more" (click)="open.set(!open())">
      <span>Plus d'options</span><em>{{ summary() }}</em><hydra-icon name="more" [class.up]="open()" />
    </button>
    <div id="op-more" class="in" [hidden]="!open()">
      <hydra-field label="Date" for="op-date" [error]="(s.kind() === 'OUT' && far(s.date())) || (s.tried() ? s.problems().date : '')">
        <hydra-date-input inputId="op-date" quick="past" [value]="s.date()" (valueChange)="s.date.set($event)" />
      </hydra-field>

      @if (s.kind() === 'OUT') {
        <app-payment-mode-fields [preferred]="s.firstMode()" [reference]="s.paymentRef()" [resetKey]="s.invoice()?.id" (changed)="s.pay.set($event)" />
        @if (s.tried() && s.problems().mode; as p) { <p class="bad"><hydra-icon name="late" /> {{ p }}</p> }
      }
      @if (s.kind() === 'IN') {
        <hydra-field label="Type d'argent" for="op-kind" help="Un prêt, une caution ou une avance seront à rendre : ils ne comptent pas comme de l'argent gagné. L'argent rendu sur une avance : « Avance ».">
          <select #mk id="op-kind" class="hy-input" (change)="s.setMoneyKind(mk.value)">
            @for (k of kinds; track k.value) { <option [value]="k.value" [selected]="k.value === s.moneyKind()">{{ k.label }}</option> }
          </select>
        </hydra-field>
      }
      @if (s.kind() === 'OUT') {
        <hydra-field label="Type d'argent" for="op-out-kind" [error]="s.tried() ? s.problems().party : ''"
                     help="Une avance à justifier n'est pas une dépense : la personne rapporte des tickets ou rend l'argent (« Avances ouvertes »). Un sous-traitant qui a un contrat la rembourse par son travail, sur son compte.">
          <select #ok id="op-out-kind" class="hy-input" (change)="s.setMoneyKind(ok.value)">
            <option value="REAL" [selected]="!s.advance()">Paiement</option>
            <option value="ADVANCE" [selected]="s.advance()">Avance à justifier</option>
          </select>
        </hydra-field>
      }
      @if (s.kind() !== 'TRANSFER' && !s.forParty()) {
        <hydra-field label="Nature" for="op-nature" [optional]="true">
          <select #nat id="op-nature" class="hy-input" (change)="s.nature.set(nat.value)">
            <option value="">Non précisée</option>
            @for (n of natures; track n.value) { <option [value]="n.value" [selected]="n.value === s.nature()">{{ n.label }}</option> }
          </select>
        </hydra-field>
      }
      @if (s.kind() === 'OUT') {
        <hydra-field label="Montant demandé" for="op-claimed" [optional]="true" help="Si le bénéficiaire demande un autre montant que celui payé.">
          <hydra-money-input inputId="op-claimed" [value]="s.claimed()" (valueChange)="s.claimed.set($event)" />
        </hydra-field>
        @if (s.hasVariance()) {
          <hydra-field label="Motif de l'écart" for="op-variance" [error]="s.tried() ? s.problems().variance : ''">
            <input #why id="op-variance" class="hy-input" maxlength="300" placeholder="Retenue de garantie, pénalité…" [value]="s.variance()" (input)="s.variance.set(why.value)" />
          </hydra-field>
        }
        @if (orders().length) {
          <hydra-field label="Bon de commande" for="op-bc" [optional]="true" help="Compare le paiement avec ce qui a été commandé et livré.">
            <select #bc id="op-bc" class="hy-input" (change)="s.bc.set(bc.value || null)">
              <option value="">Aucun</option>
              @for (o of orders(); track o.id) { <option [value]="o.id" [selected]="o.id === s.bc()">{{ o.label }}</option> }
            </select>
          </hydra-field>
        }
      }
      @if (!s.invoice()) {
        <hydra-field label="Référence de la pièce" for="op-ref" [optional]="true" help="Numéro de facture ou de situation, si elle n'est pas dans HYDRA.">
          <input #ref id="op-ref" class="hy-input" maxlength="80" [value]="s.invoiceRef()" (input)="s.invoiceRef.set(ref.value)" />
        </hydra-field>
      }
      @if (!s.ownBon()) {
      <hydra-field label="N° du bon papier" for="op-paper" [optional]="true" help="Le numéro imprimé sur le papier. HYDRA donne aussi le sien : « N° HYDRA ».">
        <input #paper id="op-paper" class="hy-input" maxlength="60" [value]="s.voucherNo()" (input)="s.voucherNo.set(paper.value)" />
      </hydra-field>
      }
      <hydra-field label="Remarque" for="op-note" [optional]="true">
        <textarea #note id="op-note" class="hy-input" rows="2" [value]="s.note()" (input)="s.note.set(note.value)"></textarea>
      </hydra-field>
      @if (s.kind() !== 'OUT' || s.invoice() && !s.ownBon()) {
        <hydra-field label="Pièce jointe" for="op-file2" [optional]="true"><hydra-file-input inputId="op-file2" [(file)]="s.file" /></hydra-field>
      }
    </div>
  `,
  styles: `
    :host { display: block; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .head { display: flex; align-items: center; gap: var(--hy-3); width: 100%; min-height: 52px; padding: 0 var(--hy-4); border: 0; background: none;
      color: var(--hy-ink); font: 600 var(--hy-text)/1.3 var(--hy-font); text-align: left; cursor: pointer; }
    .head:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; border-radius: var(--hy-r-l); }
    .head em { flex: 1; min-width: 0; font-style: normal; font-weight: 400; color: var(--hy-ink-2); text-align: right; }
    .up { transform: rotate(180deg); }
    .in { display: grid; gap: var(--hy-4); padding: var(--hy-2) var(--hy-4) var(--hy-4); }
    .in[hidden] { display: none; }
    .bad { margin: 0; font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-bad); }
  `,
})
export class OperationOptionsComponent {
  protected readonly s = inject(OperationState);
  protected readonly far = tooFarAhead;
  private readonly purchases = inject(PurchaseService);
  private readonly seesOrders = inject(AuthService).can(PERM.PURCHASE_READ);
  readonly open = signal(false);
  protected readonly natures = NATURE_OPTIONS;
  protected readonly kinds = Object.entries(MONEY_KIND_LABELS).filter(([k]) => k !== 'INTERNAL').map(([value, label]) => ({ value, label }));
  protected readonly orders = signal<{ id: string; label: string }[]>([]);

  private static readonly MODES: Record<string, string> = {
    ESPECE: 'Espèces', CHEQUE: 'Chèque', VIREMENT: 'Virement', VERSEMENT: 'Versement', MANDAT: 'Mandat', AUTRE: 'Autre mode' };
  protected readonly summary = computed(() => {
    const [y, m, d] = this.s.date().split('-');
    const day = this.s.date() === new Date().toLocaleDateString('sv-SE') ? "Aujourd'hui" : `${d}/${m}/${y}`;
    const how = this.s.kind() === 'OUT' ? OperationOptionsComponent.MODES[this.s.pay()?.kind ?? ''] : '';
    const said = how ? `${day}, ${how.toLowerCase()}` : day;
    return this.s.advance() ? `${said}, avance à justifier` : said;
  });

  constructor() {
    // Something missing in here must never be hidden.
    effect(() => {
      const p = this.s.problems();
      if (this.s.tried() && (p.mode || p.date || p.variance || p.party) || this.s.pay()?.problem || this.s.advance()) this.open.set(true);
    });
    effect(onCleanup => {
      const site = this.s.kind() === 'OUT' && this.seesOrders ? this.s.project() : null;
      if (!site) { this.orders.set([]); return; }
      const call = this.purchases.loadBcs(true, site, 'CONFIRMED').subscribe(list => this.orders.set(list.map(o => ({ id: o.id, label: o.number || o.reference || 'Sans numéro' }))));
      onCleanup(() => call.unsubscribe());
    });
  }
}
