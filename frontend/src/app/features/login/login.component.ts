import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { ButtonComponent } from '../../shared/ui/button.component';
import { ErrorComponent } from '../../shared/ui/error.component';
import { IconComponent } from '../../shared/ui/icon.component';

/** Only a 401 means a wrong password. 429 = too many attempts: the server's French message. */
export function loginError(err: { status?: number; error?: { message?: string } } | null): string {
  if (err?.status === 401) return 'Email ou mot de passe incorrect';
  if (err?.status === 429 && err.error?.message) return err.error.message;
  return 'Connexion impossible pour le moment. Réessayez dans un instant.';
}

/**
 * Two fields in a real form: password managers fill it, Entrée sends it.
 * The same message for a wrong e-mail or a wrong password, so nobody learns which addresses exist.
 */
@Component({
  selector: 'app-login',
  imports: [FormsModule, RouterLink, ButtonComponent, ErrorComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="picture" aria-hidden="true"></div>
    <main>
      <form (ngSubmit)="submit()" novalidate>
        <div class="logo"><img src="/img/hydra.svg" alt="" width="30" height="30" />HYDRA</div>
        <h1>Bonjour</h1>
        @if (resetOk) { <p class="done" role="status"><hydra-icon name="ok" />Mot de passe modifié. Connectez-vous.</p> }
        @if (error()) { <hydra-error [text]="error()" [canRetry]="false" /> }
        <label for="email">Adresse e-mail
          <input id="email" name="email" type="email" autocomplete="username" inputmode="email" autocapitalize="none" spellcheck="false"
                 [ngModel]="email()" (ngModelChange)="email.set($event)" autofocus /></label>
        <label for="password">Mot de passe
          <input id="password" name="password" type="password" autocomplete="current-password"
                 [ngModel]="password()" (ngModelChange)="password.set($event)" /></label>
        <hydra-button label="Se connecter" icon="signIn" kind="main" type="submit" [busy]="loading()" />
        <a routerLink="/mot-de-passe-oublie">Mot de passe oublié ?</a>
      </form>
    </main>
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(0, 1fr); min-height: 100vh; background: var(--hy-surface); }
    .picture { background: var(--hy-brand-soft) url('/img/connexion.svg') center bottom / cover no-repeat; }
    main { display: grid; align-content: center; padding: var(--hy-6) clamp(20px, 6vw, 88px); }
    form { display: grid; gap: var(--hy-4); width: 100%; max-width: 440px; }
    .logo { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-l); font-weight: 700; }
    h1 { margin: 0; font-size: var(--hy-title-l); line-height: 1.15; }
    label { display: grid; gap: 6px; font-weight: 600; }
    input { width: 100%; min-height: 48px; padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r);
      background: var(--hy-surface); color: var(--hy-ink); font-size: 16px; }
    input:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .done { display: flex; align-items: center; gap: var(--hy-2); margin: 0; padding: var(--hy-3); border-radius: var(--hy-r);
      background: var(--hy-ok-soft); color: var(--hy-ok); font-weight: 600; }
    a { display: flex; align-items: center; justify-content: center; min-height: var(--hy-touch); color: var(--hy-brand); font-weight: 600; }
    @media (max-width: 860px) {
      :host { grid-template-columns: minmax(0, 1fr); grid-template-rows: 26vh 1fr; }
      main { align-content: start; padding: var(--hy-5) var(--hy-4); }
      form { margin: 0 auto; }
    }
  `,
})
export class LoginComponent {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected readonly email = signal('');
  protected readonly password = signal('');
  protected readonly error = signal('');
  protected readonly loading = signal(false);
  /** U3: ?reset=ok → « Mot de passe modifié. Connectez-vous. » */
  protected readonly resetOk = new URLSearchParams(window.location.search).get('reset') === 'ok';

  submit(): void {
    if (this.loading()) return;
    if (!this.email().trim() || !this.password()) {
      this.error.set('Écrivez votre adresse e-mail et votre mot de passe.');
      return;
    }
    this.loading.set(true);
    this.error.set('');
    this.auth.login(this.email().trim(), this.password()).subscribe({
      next: () => this.router.navigate(['/']),
      error: err => {
        this.error.set(loginError(err));
        this.loading.set(false);
      },
    });
  }
}
