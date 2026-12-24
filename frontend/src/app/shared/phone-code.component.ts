import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, output, signal } from '@angular/core';
import { serverMessage } from '@app/core/services/bank.service';
import { PhoneCode, PhonesService } from '@app/core/services/phones.service';
import { ButtonComponent } from './ui/button.component';
import { QrComponent } from './ui/qr.component';

/** T142 (D264): one press shows the image and the numbers that connect a phone. Nobody types an e-mail or a password on site. */
@Component({
  selector: 'hydra-phone-code',
  imports: [ButtonComponent, DatePipe, QrComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (error()) { <p class="bad" role="alert">{{ error() }}</p> }
    @if (shown(); as s) {
      @if (over()) {
        <p role="status">Ce code n'est plus bon.</p>
        <div class="acts"><hydra-button label="Nouveau code" kind="main" [busy]="busy()" (press)="make()" /><hydra-button label="Fermer" kind="quiet" (press)="close()" /></div>
      } @else {
        <p>Sur le téléphone{{ person() ? ' de ' + s.personName : '' }}, ouvrez l'application HYDRA et visez cette image. Sans caméra, tapez les chiffres.</p>
        <hydra-qr [rows]="s.rows" label="Image à viser avec l'application HYDRA du téléphone" />
        <p class="code"><strong>{{ s.code }}</strong></p>
        <p>Bon une seule fois, jusqu'à {{ s.until | date: 'HH:mm' }}. Ne l'envoyez à personne d'autre.</p>
        <div class="acts"><hydra-button label="C'est fait" kind="main" (press)="close()" /></div>
      }
    } @else {
      <div class="acts"><hydra-button [label]="label()" [kind]="kind()" [busy]="busy()" [disabled]="disabled()" (press)="make()" /></div>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    p { margin: 0; color: var(--hy-ink-2); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-3); }
    .code { font-size: 32px; letter-spacing: .08em; color: var(--hy-ink); font-variant-numeric: tabular-nums; }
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
  protected readonly over = signal(false);
  private clock?: ReturnType<typeof setTimeout>;

  constructor() {
    // The code of one person is never left on the screen for another.
    effect(() => { this.person(); this.hide(); this.error.set(''); });
    inject(DestroyRef).onDestroy(() => clearTimeout(this.clock));
  }

  protected make(): void {
    this.busy.set(true);
    this.error.set('');
    const person = this.person();
    (person ? this.api.codeFor(person) : this.api.myCode()).subscribe({
      next: c => { this.busy.set(false); if (person === this.person()) this.show(c); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Le code ne peut pas être fait. Réessayez.')); },
    });
  }

  protected close(): void {
    this.hide();
    this.done.emit();
  }

  private show(code: PhoneCode): void {
    this.hide();
    this.shown.set(code);
    this.clock = setTimeout(() => this.over.set(true), Date.parse(code.until) - Date.now());
  }

  private hide(): void {
    clearTimeout(this.clock);
    this.over.set(false);
    this.shown.set(null);
  }
}
