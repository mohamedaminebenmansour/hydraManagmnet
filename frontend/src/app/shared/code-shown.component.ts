import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, effect, input, output, signal } from '@angular/core';
import { PhoneCode } from '@app/core/services/phones.service';
import { ButtonComponent } from './ui/button.component';
import { QrComponent } from './ui/qr.component';

/** T142, T381: the image and the numbers that connect a phone, until the hour they stop. Used for a person of the company and for a subcontractor. */
@Component({
  selector: 'hydra-code-shown',
  imports: [ButtonComponent, DatePipe, QrComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (over()) {
      <p role="status">Ce code n'est plus bon.</p>
      <div class="acts"><hydra-button label="Nouveau code" kind="main" [busy]="busy()" (press)="again.emit()" /><hydra-button label="Fermer" kind="quiet" (press)="closed.emit()" /></div>
    } @else {
      <p>Sur le téléphone{{ mine() ? '' : ' de ' + code().personName }}, ouvrez l'application HYDRA et visez cette image. Sans caméra, tapez les chiffres.</p>
      <hydra-qr [rows]="code().rows" label="Image à viser avec l'application HYDRA du téléphone" />
      <p class="code"><strong>{{ code().code }}</strong></p>
      <p>Bon une seule fois, jusqu'à {{ code().until | date: 'HH:mm' }}. Ne l'envoyez à personne d'autre.</p>
      <div class="acts"><hydra-button label="C'est fait" kind="main" (press)="closed.emit()" /></div>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    p { margin: 0; color: var(--hy-ink-2); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
    .code { font-size: 32px; letter-spacing: .08em; color: var(--hy-ink); font-variant-numeric: tabular-nums; }
  `,
})
export class CodeShownComponent {
  readonly code = input.required<PhoneCode>();
  /** My own phone: my name is not said. */
  readonly mine = input(false);
  readonly busy = input(false);
  readonly again = output<void>();
  readonly closed = output<void>();
  protected readonly over = signal(false);

  constructor() {
    effect(stop => {
      const clock = setTimeout(() => this.over.set(true), Date.parse(this.code().until) - Date.now());
      this.over.set(false);
      stop(() => clearTimeout(clock));
    });
  }
}
