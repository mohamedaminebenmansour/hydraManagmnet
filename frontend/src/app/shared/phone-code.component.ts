import { ChangeDetectionStrategy, Component, effect, inject, input, output, signal } from '@angular/core';
import { serverMessage } from '@app/core/services/bank.service';
import { PhoneCode, PhonesService } from '@app/core/services/phones.service';
import { CodeShownComponent } from './code-shown.component';
import { ButtonComponent } from './ui/button.component';

/** T142 (D264): one press shows the image and the numbers that connect a phone. Nobody types an e-mail or a password on site. */
@Component({
  selector: 'hydra-phone-code',
  imports: [ButtonComponent, CodeShownComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) { <p class="bad" role="alert">{{ error() }}</p> }
    @if (shown(); as s) { <hydra-code-shown [code]="s" [mine]="!person()" [busy]="busy()" (again)="make()" (closed)="close()" /> }
    @else { <div class="acts"><hydra-button [label]="label()" [kind]="kind()" [busy]="busy()" [disabled]="disabled()" (press)="make()" /></div> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    .bad { margin: 0; color: var(--hy-bad); font-weight: 600; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
  `,
})
export class PhoneCodeComponent {
  /** The id of the person; nothing: my own phone. */
  readonly person = input<string | null>(null);
  readonly label = input('Connecter un téléphone');
  readonly kind = input<'main' | 'plain'>('main');
  readonly disabled = input(false);
  /** The code was closed: a phone may have entered. */
  readonly done = output<void>();

  private readonly api = inject(PhonesService);
  protected readonly shown = signal<PhoneCode | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  constructor() {
    // The code of one person is never left on the screen for another.
    effect(() => { this.person(); this.shown.set(null); this.error.set(''); });
  }

  protected make(): void {
    this.busy.set(true);
    this.error.set('');
    const person = this.person();
    (person ? this.api.codeFor(person) : this.api.myCode()).subscribe({
      next: c => { this.busy.set(false); if (person === this.person()) this.shown.set(c); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Le code ne peut pas être fait. Réessayez.')); },
    });
  }

  protected close(): void {
    this.shown.set(null);
    this.done.emit();
  }
}
