import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';

/** T201 `/support`: the person of the support comes in with the code of the gérant. No account, no password. */
@Component({
  selector: 'app-support-sign-in',
  imports: [ButtonComponent, ErrorComponent, FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main>
      <form (submit)="$event.preventDefault(); enter()" novalidate>
        <div class="logo"><img src="/img/hydra.svg" alt="" width="30" height="30" />HYDRA</div>
        <h1>Support</h1>
        <p>{{ over ? 'L\\'accès est terminé. Pour revenir, demandez un nouveau code au gérant.' : 'Le gérant vous a donné un code. Vous lirez, sans rien changer, jusqu\\'à l\\'heure qu\\'il a choisie.' }}</p>
        @if (error()) { <hydra-error [text]="error()" [canRetry]="false" /> }
        <hydra-field label="Quel code vous a-t-il donné ?" for="s-code"><input #c id="s-code" class="hy-input" autocomplete="off" autocapitalize="characters" spellcheck="false" placeholder="K7QM-2FXD-9TRA" (input)="code.set(c.value)" /></hydra-field>
        <hydra-field label="Votre nom" for="s-name" help="Le gérant le verra."><input #n id="s-name" class="hy-input" autocomplete="name" maxlength="80" (input)="name.set(n.value)" /></hydra-field>
        <hydra-button kind="main" type="submit" icon="signIn" label="Entrer" [busy]="busy()" [disabled]="code().trim().length < 12 || name().trim().length < 2" [why]="code().trim().length < 12 ? 'Écrivez le code en entier.' : 'Écrivez votre nom.'" />
      </form>
    </main>
  `,
  styles: `
    main { display: grid; align-content: center; min-height: 100vh; padding: var(--hy-5) var(--hy-4); background: var(--hy-surface); }
    form { display: grid; gap: var(--hy-4); width: 100%; max-width: 440px; margin: 0 auto; }
    .logo { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-l); font-weight: 700; }
    h1 { margin: 0; font-size: var(--hy-title-l); line-height: 1.15; }
    p { margin: 0; color: var(--hy-ink-2); }
  `,
})
export class SupportSignInComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly over = new URLSearchParams(location.search).has('fini');
  protected readonly code = signal('');
  protected readonly name = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal('');

  protected enter(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.auth.supportSignIn(this.code().trim(), this.name().trim()).subscribe({
      next: () => void this.router.navigate(['/']),
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Impossible d\'entrer pour le moment. Réessayez.')); },
    });
  }
}
