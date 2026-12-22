import { ChangeDetectionStrategy, Component, computed, inject, input, model, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { qtyText } from '../invoice/match.api';
import { ToPriceApi, ToPriceLine } from './to-price.api';

/** `2026-12-22` → `22/12/2026`. */
export const frDay = (d: string | null): string => d ? d.split('-').reverse().join('/') : '';

/** « Noter le prix » (T37 A8): the price told by the supplier, before the invoice. The last known price is shown, one tap copies it. */
@Component({
  selector: 'app-price-panel',
  imports: [ButtonComponent, FieldComponent, MoneyComponent, MoneyInputComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Prix de la livraison" [(open)]="open" [dirty]="dirty()">
      @if (line(); as l) {
        <div class="form">
          <dl>
            <div><dt>Article</dt><dd>{{ l.itemName }}</dd></div>
            <div><dt>Reste à facturer</dt><dd>{{ qty(l.quantity) }} {{ l.uom }}</dd></div>
            <div><dt>Fournisseur</dt><dd>{{ l.supplierName || 'Non renseigné' }}</dd></div>
            <div><dt>Chantier</dt><dd>{{ l.projectName }}</dd></div>
            <div><dt>Réception</dt><dd>@if (seesDelivery()) { <a [routerLink]="['/stock/receptions', l.deliveryId]">{{ l.delivery }}</a> } @else { {{ l.delivery }} } {{ day(l.receivedOn) }}</dd></div>
          </dl>
          @if (l.knownPrice != null) {
            <p class="known">
              <span>{{ after(l) ? 'Premier prix de ce fournisseur après la livraison' : 'Dernier prix de ce fournisseur au jour de la livraison' }} : <strong><hydra-money [value]="l.knownPrice" [unit]="true" /></strong> par {{ l.uom }}, {{ l.knownFrom || 'sans numéro' }}, {{ day(l.knownOn) }}.</span>
              @if (mayPrice()) { <hydra-button label="Reprendre ce prix" (press)="set(l.knownPrice)" /> }
            </p>
          }
          @if (mayPrice()) {
            <hydra-field [label]="'Prix HT par ' + l.uom" for="tp-price" help="Écrivez 0 si c'est gratuit." [error]="error()">
              <hydra-money-input inputId="tp-price" [value]="price()" [invalid]="!!error()" (valueChange)="set($event)" (unreadable)="unreadable.set($event)" />
            </hydra-field>
            @if (value() != null) { <p>Valeur attendue : <strong><hydra-money [value]="value()" [unit]="true" /></strong> HT.</p> }
            <p class="hint">Ce prix prépare le contrôle. Le stock, la dette et le coût ne changent pas : la facture décidera.</p>
          } @else if (l.unitPrice != null) {
            <p>Prix noté : <strong><hydra-money [value]="l.unitPrice" [unit]="true" /></strong> par {{ l.uom }}.</p>
          }
        </div>
      }
      @if (mayPrice() && line()?.unitPrice != null) { <hydra-button foot label="Effacer le prix" [disabled]="busy()" (press)="send(null)" /> }
      @if (mayPrice()) { <hydra-button foot kind="main" icon="ok" label="Enregistrer le prix" [busy]="busy()" (press)="save()" /> }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    dl { display: grid; gap: var(--hy-2); margin: 0; }
    dl div { display: flex; justify-content: space-between; gap: var(--hy-4); }
    dt { color: var(--hy-ink-2); }
    dd { margin: 0; text-align: right; font-weight: 600; }
    a { color: var(--hy-brand); }
    p { margin: 0; }
    .known { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4);
      border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .known span { flex: 1 1 220px; }
    .hint { color: var(--hy-ink-2); }
  `,
})
export class PricePanelComponent {
  readonly mayPrice = input(false);
  readonly seesDelivery = input(false);
  readonly saved = output<void>();
  readonly open = model(false);
  private readonly api = inject(ToPriceApi);
  private readonly msgs = inject(MessageService);
  protected readonly qty = qtyText;
  /** D183: the price in force on the day of the delivery; with none before it, the first one after. */
  protected after(l: ToPriceLine): boolean { return !!l.knownOn && !!l.receivedOn && l.knownOn > l.receivedOn; }
  protected readonly day = frDay;
  protected readonly line = signal<ToPriceLine | null>(null);
  protected readonly price = signal<number | null>(null);
  protected readonly unreadable = signal(false);
  protected readonly dirty = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly value = computed(() => {
    const p = this.price(), l = this.line();
    return p == null || p < 0 || !l ? null : Math.round(p * l.quantity * 1000) / 1000;
  });
  protected readonly error = computed(() => {
    if (!this.tried()) return '';
    if (this.unreadable()) return "Ce n'est pas un prix.";
    const p = this.price();
    return p == null ? 'Écrivez le prix.' : p < 0 ? 'Le prix ne peut pas être négatif.' : '';
  });

  show(line: ToPriceLine): void {
    this.line.set(line);
    this.price.set(line.unitPrice);
    this.unreadable.set(false);
    this.dirty.set(false);
    this.tried.set(false);
    this.open.set(true);
  }

  protected set(price: number | null): void {
    this.price.set(price);
    this.dirty.set(true);
  }

  protected save(): void {
    this.tried.set(true);
    if (!this.error()) this.send(this.price());
  }

  protected send(price: number | null): void {
    const l = this.line();
    if (!l || this.busy()) return;
    this.busy.set(true);
    this.api.price(l.lineId, price).subscribe({
      next: () => {
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.msgs.add({ severity: 'success', summary: price == null ? 'Prix effacé' : 'Prix enregistré', detail: price == null ? l.itemName : `${l.itemName} : ${moneyText(price)} TND` });
        this.saved.emit();
      },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
