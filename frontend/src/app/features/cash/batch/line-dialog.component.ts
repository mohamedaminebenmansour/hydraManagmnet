import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { NATURE_LABEL, MovementNature } from '@app/core/models/cash.model';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { moneyText } from '@app/shared/ui/money.component';
import { BatchApi, BatchDetail, NewLine } from './batch.api';
import { hasDelivery, newLineErrors } from './batch-words';

/**
 * « Ajouter un ticket » (CB2): a ticket typed from paper. The panel stays open after each ticket, so a stack of 20 papers is typed in a row;
 * the photo of the stack is added once on the relevé.
 */
@Component({
  selector: 'app-batch-line-dialog',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, MoneyInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ajouter un ticket" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <p class="hint">Plafond d'un ticket : {{ capText() }} TND. Au-dessus, c'est un bon pour paiement.</p>
        <div class="two">
          <hydra-field label="Date du ticket" for="bl-date" [error]="shown('date')">
            <hydra-date-input inputId="bl-date" [value]="date()" (valueChange)="date.set($event); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="Montant" for="bl-amount" [error]="shown('amount')">
            <hydra-money-input inputId="bl-amount" [value]="amount()" [invalid]="!!shown('amount')" (valueChange)="amount.set($event); dirty.set(true)" />
          </hydra-field>
        </div>
        <hydra-field label="Ce qui a été payé" for="bl-label" [error]="shown('label')" help="Par exemple : Gasoil 20 L, Cadenas, Repas de l'équipe.">
          <input #l id="bl-label" class="hy-input" maxlength="200" [value]="label()" (input)="label.set(l.value); dirty.set(true)" />
        </hydra-field>
        <div class="two">
          <hydra-field label="Payé à" for="bl-party" [optional]="true">
            <input #p id="bl-party" class="hy-input" maxlength="120" [value]="partyName()" (input)="partyName.set(p.value); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="Nature" for="bl-nature" [optional]="true" help="Proposée d'après le même bénéficiaire si vide.">
            <select #n id="bl-nature" class="hy-input" (change)="nature.set(n.value); dirty.set(true)">
              <option value="" [selected]="!nature()">À choisir plus tard</option>
              @for (x of natures(); track x) { <option [value]="x" [selected]="x === nature()">{{ natureLabel(x) }}</option> }
            </select>
          </hydra-field>
        </div>
        @if (hasDelivery(nature())) {
          <hydra-field label="N° du bon de livraison" for="bl-ref" [optional]="true" help="Avec « Payé à », HYDRA voit si la même livraison est déjà payée.">
            <input #r id="bl-ref" class="hy-input" autocomplete="off" [value]="refs()" (input)="refs.set(r.value); dirty.set(true)" />
          </hydra-field>
        }
        @if (added()) { <p class="added" role="status">{{ added() }} ticket{{ added() > 1 ? 's' : '' }} ajouté{{ added() > 1 ? 's' : '' }}.</p> }
      </div>
      <div foot class="foot">
        <hydra-button kind="main" icon="add" label="Ajouter et continuer" [busy]="busy()" (press)="save(true)" />
        <hydra-button icon="ok" label="Ajouter et fermer" [busy]="busy()" (press)="save(false)" />
      </div>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-5); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4); }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .added { margin: 0; color: var(--hy-ok); font-weight: 600; }
    .foot { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class BatchLineDialogComponent {
  readonly batchId = input.required<string>();
  readonly cap = input(500);
  readonly natures = input<string[]>([]);
  readonly saved = output<BatchDetail>();
  private readonly api = inject(BatchApi);
  private readonly msgs = inject(MessageService);

  protected readonly open = signal(false);
  protected readonly date = signal('');
  protected readonly amount = signal<number | null>(null);
  protected readonly label = signal('');
  protected readonly partyName = signal('');
  protected readonly nature = signal('');
  protected readonly refs = signal('');
  protected readonly hasDelivery = hasDelivery;
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly added = signal(0);
  private readonly tried = signal(false);
  private get today(): string { return new Date().toLocaleDateString('sv-SE'); }      // asked at each opening: the page of a batch stays open for days
  protected readonly capText = computed(() => moneyText(this.cap()));
  protected readonly natureLabel = (n: string) => NATURE_LABEL[n as MovementNature] ?? n;

  private readonly body = computed<NewLine>(() => ({
    date: this.date(), label: this.label(), partyName: this.partyName().trim() || null, nature: this.nature() || null, amount: this.amount(),
    deliveryRefs: hasDelivery(this.nature()) ? this.refs().trim() || null : null,
  }));
  private readonly errors = computed(() => newLineErrors(this.body(), this.today, this.cap()));

  show(): void {
    this.date.set(this.today);
    this.clear();
    this.added.set(0);
    this.open.set(true);
  }

  protected shown(key: string): string { return this.tried() ? this.errors()[key] ?? '' : ''; }

  protected save(more: boolean): void {
    this.tried.set(true);
    if (Object.keys(this.errors()).length) return;
    this.busy.set(true);
    this.api.addLine(this.batchId(), this.body()).subscribe({
      next: d => {
        this.busy.set(false);
        this.added.update(n => n + 1);
        this.saved.emit(d);
        if (more) { this.clear(); setTimeout(() => document.getElementById('bl-amount')?.focus()); } else { this.dirty.set(false); this.open.set(false); }
      },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Ticket non ajouté', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  /** The date stays: the next paper is usually of the same day. */
  private clear(): void {
    this.amount.set(null);
    this.label.set('');
    this.partyName.set('');
    this.nature.set('');
    this.refs.set('');
    this.dirty.set(false);
    this.tried.set(false);
  }
}
