import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, model, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { CashService } from '@app/core/services/cash.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** « Exporter une période »: the operations of the accounts in one file, for the accounting office. Opens on the month that ended, the one they ask for. */
@Component({
  selector: 'app-period-export',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, FormsModule, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Exporter une période" [(open)]="open">
      <div class="form">
        <p>Toutes les opérations de la période, à donner au cabinet comptable.</p>
        <hydra-field label="Du" for="export-from"><hydra-date-input inputId="export-from" [(value)]="from" /></hydra-field>
        <hydra-field label="Au" for="export-to" [error]="backwards() ? 'La fin est avant le début.' : ''"><hydra-date-input inputId="export-to" [(value)]="to" /></hydra-field>
        <hydra-field label="Caisse ou compte" for="export-pot">
          <select id="export-pot" class="hy-input" [ngModel]="pot()" (ngModelChange)="pot.set($event)">
            <option value="">Tous</option>
            @for (p of pots(); track p.id) { <option [value]="p.id">{{ p.name }}</option> }
          </select>
        </hydra-field>
        <hydra-field label="État" for="export-state">
          <select id="export-state" class="hy-input" [ngModel]="state()" (ngModelChange)="state.set($event)">
            <option value="">Tous</option><option value="POSTED">Validé</option><option value="DRAFT">Brouillon</option><option value="VOID">Annulé</option>
          </select>
        </hydra-field>
      </div>
      <div foot><hydra-button label="Exporter" icon="download" kind="main" [busy]="busy()" [disabled]="backwards()" why="La fin est avant le début." (press)="run()" /></div>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    p { margin: 0; color: var(--hy-ink-2); }
  `,
})
export class PeriodExportComponent {
  private readonly cash = inject(CashService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly open = model(false);
  protected readonly pots = this.cash.visiblePots;
  protected readonly from = signal(lastMonth(new Date()).from);
  protected readonly to = signal(lastMonth(new Date()).to);
  protected readonly pot = signal('');
  protected readonly state = signal('');
  protected readonly busy = signal(false);
  protected readonly backwards = computed(() => !!this.from() && !!this.to() && this.to() < this.from());

  protected run(): void {
    this.busy.set(true);
    this.cash.exportMovementsCsv({ from: this.from() || undefined, to: this.to() || undefined, potId: this.pot() || undefined, status: this.state() || undefined })
      .pipe(takeUntilDestroyed(this.gone)).subscribe(csv => {
        this.busy.set(false);
        if (csv == null) return;                       // the service has said why
        const name = ['operations', this.from(), this.to()].filter(Boolean).join('-') + '.csv';
        CashService.downloadCsv(csv, name);
        this.msgs.add({ severity: 'success', summary: 'Export prêt', detail: `${name} : ouvrez-le dans Excel.` });
        this.open.set(false);
      });
  }
}

/** The whole month before this day. */
export function lastMonth(today: Date): { from: string; to: string } {
  const iso = (d: Date) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  return { from: iso(new Date(today.getFullYear(), today.getMonth() - 1, 1)), to: iso(new Date(today.getFullYear(), today.getMonth(), 0)) };
}
