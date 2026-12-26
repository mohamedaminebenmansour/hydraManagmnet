import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ForecastApi, Tax } from './forecast.api';
import { MONTHS, SHORT_MONTHS, monthsText } from './forecast-words';

/** Pure checks of the calendar (PV5), the same as the server. Returns the first problem, or ''. */
export function taxError(items: Tax[]): string {
  const seen = new Set<string>();
  for (const t of items) {
    const label = t.label.trim();
    if (label.length < 2 || label.length > 80) return 'Chaque échéance a un nom de 2 à 80 caractères.';
    if (seen.has(label.toLowerCase())) return `Deux échéances portent le nom « ${label} ».`;
    seen.add(label.toLowerCase());
    if (!t.months.length) return `« ${label} » : choisissez au moins un mois.`;
    if (!Number.isInteger(t.day) || t.day < 1 || t.day > 31) return `« ${label} » : le jour doit être entre 1 et 31.`;
    if (t.amount != null && t.amount < 0) return `« ${label} » : le montant doit être positif.`;
  }
  return '';
}

/**
 * « Échéances fiscales » (PV5, `ORG_SETTINGS`): the dates of the company. Until it saves, the defaults of HYDRA, to confirm with its accountant.
 * An empty amount counts 0 in the forecast and is said everywhere (« montant à saisir »).
 */
@Component({
  selector: 'app-tax-calendar',
  imports: [ButtonComponent, IconComponent, MoneyInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Échéances fiscales" [(open)]="open" [dirty]="dirty()">
      @if (defaults()) {
        <p class="note"><hydra-icon name="info" /> Dates proposées par HYDRA, à confirmer avec votre comptable. Les alertes « Déclaration dans 7 jours »
          commencent quand vous enregistrez votre calendrier.</p>
      }
      <ol class="taxes">
        @for (t of items(); track $index; let i = $index) {
          <li>
            <div class="top">
              <label class="sr" [for]="'tx-l-' + i">Nom</label>
              <input class="hy-input" [id]="'tx-l-' + i" maxlength="80" [value]="t.label" (input)="set(i, { label: $any($event.target).value })" />
              <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="drop(i)" />
            </div>
            <fieldset class="months">
              <legend>Mois : {{ monthsOf(t) }}</legend>
              @for (m of months; track $index; let k = $index) {
                <label [class.on]="t.months.includes(k + 1)"><input type="checkbox" [attr.aria-label]="m" [checked]="t.months.includes(k + 1)" (change)="toggle(i, k + 1)" />{{ short[k] }}</label>
              }
            </fieldset>
            <div class="row">
              <label>Jour <input class="hy-input day" type="number" min="1" max="31" [value]="t.day" (input)="set(i, { day: +$any($event.target).value })" /></label>
              <span class="amount"><span>Montant</span>
                <hydra-money-input [inputId]="'tx-a-' + i" placeholder="à saisir" [value]="t.amount" (valueChange)="set(i, { amount: $event })" /></span>
              <label class="check"><input type="checkbox" [checked]="t.active" (change)="set(i, { active: !t.active })" /> Active</label>
            </div>
          </li>
        }
      </ol>
      <hydra-button icon="add" label="Ajouter une échéance" (press)="add()" />
      @if (error()) { <p class="bad" role="alert">{{ error() }}</p> }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer le calendrier" [busy]="busy()" (press)="save(items())" />
      @if (!defaults()) { <hydra-button foot kind="quiet" icon="redo" label="Revenir aux dates proposées" [busy]="busy()" (press)="save([])" /> }
    </hydra-panel>
  `,
  styles: `
    .note { display: flex; gap: var(--hy-2); margin: 0 0 var(--hy-4); padding: var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-info-soft); color: var(--hy-info); }
    .taxes { display: grid; gap: var(--hy-4); margin: 0 0 var(--hy-4); padding: 0; list-style: none; }
    li { display: grid; gap: var(--hy-3); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .top { display: flex; gap: var(--hy-2); align-items: center; }
    .top input { flex: 1; font-weight: 600; }
    .months { display: flex; flex-wrap: wrap; gap: var(--hy-1); margin: 0; padding: 0; border: 0; }
    legend { margin-bottom: var(--hy-1); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .months label { position: relative; padding: var(--hy-1) var(--hy-2); border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); font-size: var(--hy-text-s); cursor: pointer; }
    .months label.on { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 600; }
    .months label:focus-within { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .months input { position: absolute; opacity: 0; width: 1px; height: 1px; }
    .row { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; }
    .row > label { display: flex; gap: var(--hy-2); align-items: center; font-weight: 600; }
    .day { width: 72px; }
    .amount { display: flex; gap: var(--hy-2); align-items: center; font-weight: 600; flex: 1; min-width: 200px; }
    .check input { width: 20px; height: 20px; }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    hydra-button[kind="quiet"] { margin-inline-start: var(--hy-2); }
  `,
})
export class TaxCalendarComponent {
  readonly done = output<void>();
  private readonly api = inject(ForecastApi);
  private readonly msgs = inject(MessageService);
  protected readonly months = MONTHS;
  protected readonly short = SHORT_MONTHS;
  protected readonly open = signal(false);
  protected readonly items = signal<Tax[]>([]);
  protected readonly defaults = signal(true);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  show(): void {
    this.error.set('');
    this.api.taxes().subscribe({
      next: c => { this.items.set(c.items.map(t => ({ ...t, months: [...t.months] }))); this.defaults.set(c.defaults); this.dirty.set(false); this.open.set(true); },
      error: err => this.msgs.add({ severity: 'error', summary: 'Calendrier illisible', detail: serverMessage(err, 'Réessayez.') }),
    });
  }

  protected monthsOf(t: Tax): string { return t.months.length ? monthsText([...t.months].sort((a, b) => a - b)) : 'aucun'; }

  protected set(i: number, change: Partial<Tax>): void {
    this.items.update(list => list.map((t, k) => k === i ? { ...t, ...change } : t));
    this.dirty.set(true);
  }

  protected toggle(i: number, month: number): void {
    const t = this.items()[i];
    this.set(i, { months: t.months.includes(month) ? t.months.filter(m => m !== month) : [...t.months, month].sort((a, b) => a - b) });
  }

  protected add(): void {
    this.items.update(list => [...list, { label: '', months: [], day: 15, amount: null, active: true }]);
    this.dirty.set(true);
  }

  protected drop(i: number): void {
    this.items.update(list => list.filter((_, k) => k !== i));
    this.dirty.set(true);
  }

  protected save(items: Tax[]): void {
    const wrong = taxError(items);
    this.error.set(wrong);
    if (wrong) return;
    this.busy.set(true);
    this.api.saveTaxes(items.map(t => ({ ...t, label: t.label.trim() }))).subscribe({
      next: c => {
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.done.emit();
        this.msgs.add({ severity: 'success', summary: c.defaults ? 'Dates proposées remises' : 'Calendrier enregistré' });
      },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Réessayez.')); },
    });
  }
}
