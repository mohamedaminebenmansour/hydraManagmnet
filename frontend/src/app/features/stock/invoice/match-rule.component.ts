import { ChangeDetectionStrategy, Component, inject, model, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { MatchApi, MatchMode } from './match.api';

const MODES: { value: MatchMode; label: string; text: string }[] = [
  { value: 'WARN', label: 'Montrer seulement', text: "L'écart est affiché. La validation ne demande rien." },
  { value: 'REASON', label: 'Demander une raison', text: 'La personne qui valide écrit pourquoi. Celle qui paie le lit. Conseillé.' },
  { value: 'BLOCK', label: 'Bloquer', text: 'Seul le gérant peut valider une facture avec un écart, en écrivant pourquoi.' },
];

/** The rule of the company for an invoice that differs: from a small company that trusts to a big one that blocks (ORG_SETTINGS). */
@Component({
  selector: 'app-match-rule',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, MoneyInputComponent, NumberInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Règle de contrôle des factures" [(open)]="open" [dirty]="dirty()">
      @if (open()) {
        @if (failed()) { <hydra-error text="Impossible de lire la règle." (retry)="load()" /> }
        @if (ready()) {
          <div class="form">
            <fieldset>
              <legend>Quand une facture ne correspond pas</legend>
              @for (m of modes; track m.value) {
                <label [class.on]="mode() === m.value">
                  <input type="radio" name="mode" [value]="m.value" [checked]="mode() === m.value" (change)="mode.set(m.value); dirty.set(true)" />
                  <span><strong>{{ m.label }}</strong><em>{{ m.text }}</em></span>
                </label>
              }
            </fieldset>
            <p>Un prix plus haut que celui de la commande compte comme un écart à partir de la première de ces deux limites, par ligne.</p>
            <div class="two">
              <hydra-field label="Pourcentage" for="r-pct" [error]="tried() && !pctOk() ? 'Entre 0 et 100.' : ''">
                <hydra-number-input inputId="r-pct" [decimals]="2" [value]="pct()" (valueChange)="pct.set($event); dirty.set(true)" />
              </hydra-field>
              <hydra-field label="Montant" for="r-max" [error]="tried() && max() == null ? 'Indiquez un montant.' : ''">
                <hydra-money-input inputId="r-max" [value]="max()" (valueChange)="max.set($event); dirty.set(true)" />
              </hydra-field>
            </div>
          </div>
        }
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la règle" [busy]="busy()" [disabled]="!ready()" why="La règle arrive." (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    fieldset { display: grid; gap: var(--hy-2); margin: 0; padding: 0; border: 0; }
    legend { margin-bottom: var(--hy-2); font-weight: 600; }
    label { display: flex; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); cursor: pointer; }
    label:hover { border-color: var(--hy-field-line); }
    .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    label:has(:focus-visible) { outline: 3px solid var(--hy-focus); }
    input[type=radio] { flex: none; width: 18px; height: 18px; margin: 2px 0 0; accent-color: var(--hy-brand); }
    em { display: block; font-style: normal; color: var(--hy-ink-2); }
    p { margin: 0; color: var(--hy-ink-2); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4); align-items: start; }
  `,
})
export class MatchRuleComponent {
  readonly open = model(false);
  private readonly api = inject(MatchApi);
  private readonly msgs = inject(MessageService);
  protected readonly modes = MODES;
  protected readonly mode = signal<MatchMode>('REASON');
  protected readonly pct = signal<number | null>(null);
  protected readonly max = signal<number | null>(null);
  protected readonly ready = signal(false);
  protected readonly failed = signal(false);
  protected readonly dirty = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);

  /** Called by the page that opens it: the rule is read each time, another person may have changed it. */
  show(): void {
    this.ready.set(false);
    this.dirty.set(false);
    this.tried.set(false);
    this.open.set(true);
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    this.api.rule().subscribe({
      next: r => { this.mode.set(r.mode); this.pct.set(r.pricePct); this.max.set(r.priceMax); this.ready.set(true); },
      error: () => this.failed.set(true),
    });
  }

  protected pctOk(): boolean { const p = this.pct(); return p != null && p >= 0 && p <= 100; }

  protected save(): void {
    this.tried.set(true);
    if (!this.pctOk() || this.max() == null) return;
    this.busy.set(true);
    this.api.changeRule({ mode: this.mode(), pricePct: this.pct()!, priceMax: this.max()! }).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Règle enregistrée' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
