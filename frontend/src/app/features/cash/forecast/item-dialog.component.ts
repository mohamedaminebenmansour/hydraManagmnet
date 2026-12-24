import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { catchError, of } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ProjectService } from '@app/core/services/project.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ForecastApi, ForecastItem, ItemRequest } from './forecast.api';
import { day } from './forecast-words';

/** Pure checks of the form (PV3), the same as the server; tested in forecast.spec.ts. today: a new line may not be in the past. */
export function itemErrors(r: ItemRequest, today: string | null): Record<string, string> {
  const e: Record<string, string> = {};
  const label = r.label.trim();
  if (label.length < 2 || label.length > 120) e['label'] = 'Écrivez un libellé de 2 à 120 caractères.';
  if (r.amount == null || r.amount <= 0) e['amount'] = 'Écrivez un montant positif.';
  if (!r.dueDate) e['dueDate'] = 'Écrivez la date prévue (jj/mm/aaaa).';
  else if (today && r.dueDate < today) e['dueDate'] = 'La date prévue ne peut pas être passée.';
  if (r.repeatUntil !== null && (!r.repeatUntil || (r.dueDate && r.repeatUntil < r.dueDate))) e['repeatUntil'] = 'Écrivez une date après la date prévue.';
  return e;
}

/**
 * « Ajouter une prévision » and its change (PV3, PV6): what HYDRA cannot know, typed by a person. A client's money goes at the date this person
 * expects, not at the date of the contract.
 */
@Component({
  selector: 'app-forecast-item',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, MoneyInputComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="item() ? 'Changer la prévision' : 'Ajouter une prévision'" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-choice label="Sens" [options]="directions" [value]="direction()" (valueChange)="direction.set($any($event)); dirty.set(true)" />
        <hydra-field label="Libellé" for="fi-label" [error]="shown('label')" help="Par exemple : Décompte n°3 du client, Salaires, Échéance du crédit.">
          <input #l id="fi-label" class="hy-input" maxlength="120" [value]="label()" [attr.aria-invalid]="!!shown('label') || null"
                 [attr.aria-describedby]="shown('label') ? 'fi-label-error' : null" (input)="label.set(l.value); dirty.set(true)" />
        </hydra-field>
        <div class="two">
          <hydra-field label="Montant" for="fi-amount" [error]="shown('amount')">
            <hydra-money-input inputId="fi-amount" [value]="amount()" [invalid]="!!shown('amount')" (valueChange)="amount.set($event); dirty.set(true)" />
          </hydra-field>
          <hydra-field label="Date prévue" for="fi-date" [error]="shown('dueDate')" [help]="direction() === 'IN' ? 'Le jour où vous pensez être payé.' : ''">
            <hydra-date-input inputId="fi-date" quick="due" [value]="dueDate()" (valueChange)="dueDate.set($event); dirty.set(true)" />
          </hydra-field>
        </div>
        <label class="check"><input type="checkbox" [checked]="monthly()" (change)="monthly.set(!monthly()); dirty.set(true)" /> Chaque mois, le même jour</label>
        @if (monthly()) {
          <hydra-field label="Jusqu'au" for="fi-until" [error]="shown('repeatUntil')" help="Un jour qui n'existe pas dans un mois court devient son dernier jour.">
            <hydra-date-input inputId="fi-until" [value]="until()" (valueChange)="until.set($event); dirty.set(true)" />
          </hydra-field>
        }
        <hydra-field label="Chantier" for="fi-site" [optional]="true">
          <select #s id="fi-site" class="hy-input" [value]="projectId()" (change)="projectId.set(s.value); dirty.set(true)">
            <option value="">Aucun : toute la société</option>
            @for (p of sites(); track p.id) { <option [value]="p.id" [selected]="p.id === projectId()">{{ p.name }}</option> }
          </select>
        </hydra-field>
        <hydra-field label="Note" for="fi-note" [optional]="true" help="Pourquoi cette date : « le client paie en 40 jours en moyenne ».">
          <textarea #n id="fi-note" class="hy-input" rows="2" maxlength="500" [value]="note()" (input)="note.set(n.value); dirty.set(true)"></textarea>
        </hydra-field>
        @if (item(); as i) { <p class="by">Ajoutée par {{ i.createdBy }}. Prévue le {{ dayText(i.dueDate) }}.</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" [label]="item() ? 'Enregistrer' : 'Ajouter'" [busy]="busy()" (press)="save()" />
      @if (item()) { <hydra-button foot kind="danger" icon="remove" label="Retirer de la prévision" [busy]="busy()" (press)="remove()" /> }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-5); }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-4); }
    .check { display: flex; gap: var(--hy-2); align-items: center; font-weight: 600; }
    .check input { width: 20px; height: 20px; }
    .by { margin: 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    hydra-button[kind="danger"] { margin-inline-start: var(--hy-2); }
    @media (max-width: 600px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class ForecastItemComponent {
  readonly done = output<void>();
  private readonly api = inject(ForecastApi);
  private readonly msgs = inject(MessageService);
  protected readonly directions: ChoiceOption[] = [
    { value: 'IN', label: 'Entrée d\'argent', icon: 'receive' }, { value: 'OUT', label: 'Sortie d\'argent', icon: 'pay' },
  ];
  protected readonly open = signal(false);
  protected readonly item = signal<ForecastItem | null>(null);
  protected readonly direction = signal<'IN' | 'OUT'>('IN');
  protected readonly label = signal('');
  protected readonly amount = signal<number | null>(null);
  protected readonly dueDate = signal('');
  protected readonly monthly = signal(false);
  protected readonly until = signal('');
  protected readonly projectId = signal('');
  protected readonly note = signal('');
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  private readonly tried = signal(false);
  private readonly today = signal('');
  protected readonly sites = signal<{ id: string; name: string }[]>([]);
  protected readonly dayText = day;

  private readonly request = computed<ItemRequest>(() => ({
    direction: this.direction(), label: this.label(), amount: this.amount(), dueDate: this.dueDate(), repeatUntil: this.monthly() ? this.until() : null,
    projectId: this.projectId() || null, note: this.note().trim() || null, version: this.item()?.version ?? null,
  }));
  private readonly errors = computed(() => itemErrors(this.request(), this.item() ? null : this.today()));

  constructor() {
    inject(ProjectService).options().pipe(catchError(() => of([]))).subscribe(list => this.sites.set(list));
  }

  /** A new line (item null), or the change of a typed line. */
  show(item: ForecastItem | null, today: string): void {
    this.item.set(item);
    this.today.set(today);
    this.direction.set(item?.direction ?? 'IN');
    this.label.set(item?.label ?? '');
    this.amount.set(item?.amount ?? null);
    this.dueDate.set(item?.dueDate ?? '');
    this.monthly.set(!!item?.repeatUntil);
    this.until.set(item?.repeatUntil ?? '');
    this.projectId.set(item?.projectId ?? '');
    this.note.set(item?.note ?? '');
    this.dirty.set(false);
    this.tried.set(false);
    this.open.set(true);
  }

  protected shown(key: string): string { return this.tried() ? this.errors()[key] ?? '' : ''; }

  protected save(): void {
    this.tried.set(true);
    if (Object.keys(this.errors()).length) return;
    const i = this.item();
    this.busy.set(true);
    (i ? this.api.change(i.id, this.request()) : this.api.add(this.request())).subscribe({
      next: () => this.finish(i ? 'Prévision changée' : 'Prévision ajoutée'),
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected remove(): void {
    const i = this.item();
    if (!i) return;
    this.busy.set(true);
    this.api.remove(i.id, i.version).subscribe({
      next: () => this.finish('Prévision retirée'),
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Retrait impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  private finish(summary: string): void {
    this.busy.set(false);
    this.dirty.set(false);
    this.open.set(false);
    this.done.emit();
    this.msgs.add({ severity: 'success', summary });
  }
}
