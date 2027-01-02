import { DatePipe } from '@angular/common';
import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { of } from 'rxjs';
import { Facture } from '@app/core/models/stock.model';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dayOfNow } from '@app/shared/forms/day-of-now';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** The TVA of a credit note follows the one of its invoice. A person corrects it when the paper says something else. */
export const creditVat = (ht: number | null, f: Pick<Facture, 'amountHt' | 'amountTva'>) => (ht == null || !f.amountHt ? null : Math.round((ht * (f.amountTva ?? 0) / f.amountHt) * 1000) / 1000);

/** T451 (docs/modules/purchase/avoirs.md): the credit notes of one invoice, and « Saisir un avoir ». */
@Component({
  selector: 'app-credit-note',
  imports: [ButtonComponent, DateInputComponent, DatePipe, FieldComponent, FileInputComponent, MoneyComponent, MoneyInputComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let f = invoice();
    @if (f.credits?.length) {
      <ul aria-label="Avoirs de cette facture">
        @for (c of f.credits; track c.id) {
          <li><span>Avoir <a [routerLink]="['/stock/factures', c.id]">{{ c.reference }}</a> du {{ c.date | date: 'dd/MM/yyyy' }}</span><strong>− <hydra-money [value]="c.amount" /></strong></li>
        }
      </ul>
    }
    @if (mayWrite()) {
      <hydra-button kind="quiet" icon="redo" label="Saisir un avoir" (press)="show()" />
      <hydra-panel title="Avoir du fournisseur" [(open)]="open" [dirty]="ht() != null || !!number()">
        <div class="form">
          <p>Un avoir diminue ce qu'il faut payer sur la facture {{ f.reference }}.</p>
          <hydra-field label="Numéro de l'avoir" for="cn-number" [error]="tried() && !number().trim() ? 'Écrivez le numéro du papier.' : ''">
            <input #n id="cn-number" class="hy-input" maxlength="60" [value]="number()" (input)="number.set(n.value)" /></hydra-field>
          <hydra-field label="Montant HT" for="cn-ht" [error]="tried() && !ht() ? 'Écrivez le montant, sans le signe moins.' : ''"><hydra-money-input inputId="cn-ht" [value]="ht()" (valueChange)="setHt($event)" /></hydra-field>
          <hydra-field label="TVA" for="cn-vat" help="Calculée comme sur la facture. Corrigez-la si le papier est différent."><hydra-money-input inputId="cn-vat" [value]="vat()" (valueChange)="vat.set($event)" /></hydra-field>
          <p class="sum"><span>Total à déduire</span> <strong><hydra-money [value]="total()" [unit]="true" /></strong></p>
          <p class="sum"><span>Il restera à payer</span> <strong><hydra-money [value]="after()" [unit]="true" /></strong></p>
          <hydra-field label="Pourquoi" for="cn-why" [error]="tried() && why().trim().length < 3 ? 'Écrivez pourquoi.' : ''" help="Par exemple : 1 tube manquant, 1 tube cassé.">
            <input #w id="cn-why" class="hy-input" maxlength="300" [value]="why()" (input)="why.set(w.value)" /></hydra-field>
          <hydra-field label="Date de l'avoir" for="cn-day"><hydra-date-input inputId="cn-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
          <hydra-field label="Le papier (photo ou PDF)" for="cn-file"><hydra-file-input inputId="cn-file" [(file)]="file" /></hydra-field>
        </div>
        <hydra-button foot kind="main" icon="ok" label="Enregistrer l'avoir" [busy]="busy()" (press)="save()" />
      </hydra-panel>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); justify-items: start; }
    ul { display: grid; gap: var(--hy-2); width: 100%; margin: 0; padding: 0; list-style: none; }
    li, .sum { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-2); }
    a { color: var(--hy-brand); font-weight: 600; }
    p { margin: 0; }
    .form { display: grid; gap: var(--hy-4); }
  `,
})
export class CreditNoteComponent {
  readonly invoice = input.required<Facture>();
  readonly mayWrite = input(false);
  readonly saved = output<void>();
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly tried = signal(false);
  protected readonly number = signal('');
  protected readonly ht = signal<number | null>(null);
  protected readonly vat = signal<number | null>(null);
  protected readonly why = signal('');
  protected readonly day = dayOfNow();
  protected readonly file = signal<File | null>(null);
  protected readonly total = computed(() => Math.round(((this.ht() ?? 0) + (this.vat() ?? 0)) * 1000) / 1000);
  protected readonly after = computed(() => Math.round(((this.invoice().balance?.leftToPay ?? 0) - this.total()) * 1000) / 1000);

  protected show(): void {
    this.number.set(''); this.ht.set(null); this.vat.set(null); this.why.set(''); this.file.set(null); this.tried.set(false);
    this.open.set(true);
  }

  protected setHt(v: number | null): void {
    this.ht.set(v);
    this.vat.set(creditVat(v, this.invoice()));
  }

  protected save(): void {
    this.tried.set(true);
    if (this.busy() || !this.number().trim() || !this.ht() || this.why().trim().length < 3) return;
    const file = this.file();
    this.busy.set(true);
    this.http.post<{ id: string }>(`/api/factures/${this.invoice().id}/credits`, { reference: this.number().trim(), date: this.day() || null, amountHt: this.ht(), amountTva: this.vat() ?? 0, reason: this.why().trim() }).subscribe({
      next: made => {
        const done = () => { this.busy.set(false); this.open.set(false); this.saved.emit(); };
        const form = new FormData();
        if (file) form.append('file', file, file.name);
        (file ? this.http.post<unknown>(`/api/factures/${made.id}/file`, form) : of(null)).subscribe({
          next: () => { done(); this.msgs.add({ severity: 'success', summary: 'Avoir enregistré', detail: 'Il est déduit de la facture.' }); },
          error: err => { done(); this.msgs.add({ severity: 'warn', summary: 'Avoir enregistré, mais pas son papier', detail: serverMessage(err, 'Ouvrez l\'avoir et joignez-le.'), life: 8000 }); },
        });
      },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Avoir non enregistré', detail: serverMessage(err, 'Réessayez.'), life: 10000 }); },
    });
  }
}
