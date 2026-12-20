import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ALERTS, amountText, day, detail } from './alert-words';
import { MoneyAlert, MoneyState, StateApi } from './state.api';

/** « Reporter » (AL6): how long, and why. The alert stays readable on the page and comes back at the date, or before if it gets worse. */
@Component({
  selector: 'app-alert-snooze',
  imports: [ButtonComponent, ChoiceComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Reporter l'alerte" [(open)]="open" [dirty]="!!reason().trim()">
      @if (alert(); as a) {
        <div class="form">
          <p><strong>{{ kinds[a.code].title(a) }}</strong>{{ line(a) }}</p>
          <div>
            <hydra-choice label="Pour combien de temps" [options]="lengths" [(value)]="days" />
            <small>Elle revient le {{ day(until()) }}{{ a.amount == null ? '.' : ', ou avant si le montant augmente.' }}</small>
          </div>
          <hydra-field label="Pourquoi" for="s-why" [error]="wrong() ? 'Écrivez pourquoi, en quelques mots.' : ''" help="Tous ceux qui voient ce compte lisent cette raison.">
            <textarea #t id="s-why" class="hy-input" rows="3" maxlength="300" [value]="reason()" [attr.aria-invalid]="wrong() || null"
                      [attr.aria-describedby]="wrong() ? 's-why-error' : null" (input)="reason.set(t.value)"></textarea>
          </hydra-field>
        </div>
      }
      <hydra-button foot kind="main" icon="waiting" label="Reporter" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-5); }
    p { display: grid; gap: 2px; margin: 0; color: var(--hy-ink-2); }
    strong { color: var(--hy-ink); }
    small { display: block; margin-top: var(--hy-2); font-size: var(--hy-text-s); color: var(--hy-ink-2); }
  `,
})
export class AlertSnoozeComponent {
  readonly done = output<MoneyState>();
  private readonly api = inject(StateApi);
  private readonly msgs = inject(MessageService);
  protected readonly lengths: ChoiceOption[] = [
    { value: '3', label: '3 jours', icon: 'waiting' }, { value: '7', label: '1 semaine', icon: 'waiting' },
    { value: '14', label: '2 semaines', icon: 'waiting' }, { value: '30', label: '1 mois', icon: 'month' },
  ];
  protected readonly kinds = ALERTS;
  protected readonly day = day;
  protected readonly open = signal(false);
  protected readonly alert = signal<MoneyAlert | null>(null);
  protected readonly days = signal('7');
  protected readonly reason = signal('');
  private readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly wrong = computed(() => this.tried() && this.reason().trim().length < 3);
  protected readonly until = computed(() => { const d = new Date(); d.setDate(d.getDate() + +this.days()); return d.toLocaleDateString('sv'); });

  show(a: MoneyAlert): void {
    this.alert.set(a);
    this.days.set('7');
    this.reason.set('');
    this.tried.set(false);
    this.open.set(true);
  }

  protected line(a: MoneyAlert): string { const amount = amountText(a.code, a.amount); return detail(a) + (amount ? ' · ' + amount : ''); }

  protected save(): void {
    const a = this.alert();
    this.tried.set(true);
    if (!a || this.wrong()) return;
    this.busy.set(true);
    this.api.snooze(a, this.until(), this.reason().trim()).subscribe({
      next: s => { this.busy.set(false); this.reason.set(''); this.open.set(false); this.done.emit(s); this.msgs.add({ severity: 'success', summary: 'Alerte reportée' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Report impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
