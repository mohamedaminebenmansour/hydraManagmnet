import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { CheckApi, CheckDetail } from './check.api';

/** « Accepter l'écart » (DC5): the reason everybody will read, or the decision already taken and its cancellation. */
@Component({
  selector: 'app-check-decision',
  imports: [ButtonComponent, FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (detail(); as d) {
      @if (d.decision; as x) {
        <div class="taken" [class.old]="!d.decisionHolds">
          <p><strong>{{ d.decisionHolds ? 'Écart accepté' : "Accepté avant, mais l'écart ou les documents ont changé" }}</strong></p>
          <p>« {{ x.reason }} »</p>
          <p class="soft">{{ x.by }}, le {{ x.on.split('-').reverse().join('/') }}</p>
          @if (d.decisionHolds && d.mayDecide) { <hydra-button label="Annuler cette décision" [busy]="busy()" (press)="cancel(x.id)" /> }
        </div>
      }
      @if (d.line.state === 'GAP') {
        @if (d.mayDecide) {
          <hydra-field label="Pourquoi cet écart est-il normal ?" for="ck-why" [error]="wrong() ? 'Écrivez pourquoi, en quelques mots.' : ''"
                       help="Si c'est une erreur, corrigez le paiement ou la facture : l'écart disparaît seul.">
            <textarea #t id="ck-why" class="hy-input" rows="3" maxlength="300" [value]="reason()" [attr.aria-invalid]="wrong() || null"
                      [attr.aria-describedby]="wrong() ? 'ck-why-error' : null" (input)="reason.set(t.value)"></textarea>
          </hydra-field>
          <hydra-button kind="main" icon="ok" label="Accepter l'écart" [busy]="busy()" (press)="accept()" />
        } @else if (d.whyNot) { <p class="soft">{{ d.whyNot }}</p> }
      }
    }
  `,
  styles: `
    :host { display: grid; justify-items: start; gap: var(--hy-3); }
    hydra-field { width: 100%; }
    p { margin: 0; }
    .soft { color: var(--hy-ink-2); }
    .taken { display: grid; justify-items: start; gap: var(--hy-2); box-sizing: border-box; width: 100%; padding: var(--hy-3) var(--hy-4); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .old { background: var(--hy-wait-soft); }
  `,
})
export class CheckDecisionComponent {
  readonly code = input.required<string>();
  readonly detail = input.required<CheckDetail>();
  readonly done = output<void>();
  private readonly api = inject(CheckApi);
  private readonly msgs = inject(MessageService);
  readonly reason = signal('');
  private readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly wrong = computed(() => this.tried() && this.reason().trim().length < 3);

  protected accept(): void {
    this.tried.set(true);
    const l = this.detail().line;
    if (this.wrong() || l.gap == null) return;
    this.send(this.api.accept(this.code(), l.key, l.gap, this.reason().trim()), 'Écart accepté');
  }

  protected cancel(id: string): void { this.send(this.api.cancel(this.code(), id), 'Décision annulée'); }

  private send(call: Observable<void>, said: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.reason.set(''); this.msgs.add({ severity: 'success', summary: said }); this.done.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
