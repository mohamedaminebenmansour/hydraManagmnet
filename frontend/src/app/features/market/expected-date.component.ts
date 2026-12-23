import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ComingApi, Expected, Retention } from './coming.api';

/** T65 (AA2, AA8): the day a person expects this money. Empty = back to what HYDRA calculates. */
@Component({
  selector: 'app-expected-date',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="'Attendu le : ' + label()" kind="window" [(open)]="open">
      <div class="form">
        @if (retention()) {
          <hydra-field label="Réception définitive" for="ed-final" help="Prévue ou faite. La retenue est attendue 4 mois après (décret 2014-1039, art. 111).">
            <hydra-date-input inputId="ed-final" [value]="final()" (valueChange)="final.set($event)" />
          </hydra-field>
        }
        <hydra-field [label]="retention() ? 'Ou la date que vous attendez' : 'Argent attendu le'" for="ed-day" help="Laissez vide pour revenir au calcul de HYDRA.">
          <hydra-date-input inputId="ed-day" [value]="day()" (valueChange)="day.set($event)" />
        </hydra-field>
        @if (!retention()) {
          <hydra-field label="Qui l'a dit (facultatif)" for="ed-note"><input #n id="ed-note" class="hy-input" maxlength="300" [value]="note()" (input)="note.set(n.value)" /></hydra-field>
        }
      </div>
      <hydra-button foot label="Annuler" (press)="open.set(false)" />
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la date" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `.form { display: grid; gap: var(--hy-4); }`,
})
export class ExpectedDateComponent {
  readonly saved = output<void>();
  private readonly api = inject(ComingApi);
  private readonly msgs = inject(MessageService);
  private market = '';
  private bill: string | null = null;
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly retention = signal(false);
  protected readonly label = signal('');
  protected readonly day = signal('');
  protected readonly final = signal('');
  protected readonly note = signal('');

  showBill(market: string, e: Expected): void {
    this.start(market, e.label, false, e.when.said ? (e.when.date ?? '') : '');
    this.bill = e.refId;
  }

  showRetention(market: string, r: Retention): void {
    this.start(market, 'retenue de garantie', true, r.expectedOn ?? '');
    this.final.set(r.finalAcceptance ?? '');
  }

  private start(market: string, label: string, retention: boolean, day: string): void {
    this.market = market;
    this.label.set(label);
    this.retention.set(retention);
    this.day.set(day);
    this.note.set('');
    this.open.set(true);
  }

  protected save(): void {
    const day = this.day() || null;
    const call: Observable<void> = this.retention() ? this.api.retention(this.market, this.final() || null, day) : this.api.expect(this.market, this.bill, day, this.note().trim() || null);
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Date enregistrée', detail: 'La prévision en tient compte.' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 }); },
    });
  }
}
