import { sharedWaiting } from '@app/core/shared-files';
import { ChangeDetectionStrategy, Component, inject, input, linkedSignal, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService, codeNeeded } from '../../core/auth.service';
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
  host: { '[class.over]': '!!again()' },
  template: `
    @if (!again()) { <div class="picture" aria-hidden="true"></div> }
    <main>
      @if (step() === 'code') {
      <form (ngSubmit)="submitCode()" novalidate>
        @if (!again()) { <div class="logo"><img src="/img/hydra.svg" alt="" width="30" height="30" />HYDRA</div> }
        <h1>Votre code</h1>
        <p class="help">Ouvrez l'application de codes sur votre téléphone et tapez les 6 chiffres affichés pour HYDRA. Téléphone perdu ? Tapez un code de secours.</p>
        @if (error()) { <hydra-error [text]="error()" [canRetry]="false" /> }
        <label for="code">Code à 6 chiffres, ou code de secours
          <input id="code" name="code" class="code" type="text" autocomplete="one-time-code" inputmode="text" autocapitalize="characters" spellcheck="false"
                 [ngModel]="code()" (ngModelChange)="code.set($event)" autofocus /></label>
        @if (deviceDays()) {
          <label class="known"><input type="checkbox" name="remember" [ngModel]="remember()" (ngModelChange)="remember.set($event)" />
            Ne plus demander sur cet appareil pendant {{ deviceDays() }} jours</label>
        }
        <hydra-button label="Entrer" icon="signIn" kind="main" type="submit" [busy]="loading()" />
        <hydra-button label="Revenir au mot de passe" kind="quiet" (press)="back()" />
      </form>
      } @else {
      <form (ngSubmit)="submit()" novalidate>
        @if (again()) { <p class="help">Rien n'est perdu : écrivez votre mot de passe, et votre travail continue ici.</p> }
        @else { <div class="logo"><img src="/img/hydra.svg" alt="" width="30" height="30" />HYDRA</div>
        <h1>Bonjour</h1> }
        @if (resetOk) { <p class="done" role="status"><hydra-icon name="ok" />Mot de passe modifié. Connectez-vous.</p> }
        @if (error()) { <hydra-error [text]="error()" [canRetry]="false" /> }
        <label for="email">Adresse e-mail
          <input id="email" name="email" type="email" autocomplete="username" inputmode="email" autocapitalize="none" spellcheck="false" [readonly]="!!again()"
                 [ngModel]="email()" (ngModelChange)="email.set($event)" autofocus /></label>
        <label for="password">Mot de passe
          <input id="password" name="password" type="password" autocomplete="current-password"
                 [ngModel]="password()" (ngModelChange)="password.set($event)" /></label>
        <hydra-button label="Se connecter" icon="signIn" kind="main" type="submit" [busy]="loading()" />
        @if (!again()) { <a routerLink="/mot-de-passe-oublie">Mot de passe oublié ?</a> }
        @else { <hydra-button label="Ce n'est pas moi" kind="quiet" (press)="other.emit()" /> }
      </form>
      }
    </main>
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1.25fr) minmax(0, 1fr); min-height: 100vh; background: var(--hy-surface); }
    :host(.over) { display: block; min-height: 0; } :host(.over) main { padding: 0; }
    .picture { background: var(--hy-brand-soft) url('/img/connexion.svg') center bottom / cover no-repeat; }
    main { display: grid; align-content: center; padding: var(--hy-6) clamp(20px, 6vw, 88px); }
    form { display: grid; gap: var(--hy-4); width: 100%; max-width: 440px; }
    .logo { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-l); font-weight: 700; }
    h1 { margin: 0; font-size: var(--hy-title-l); line-height: 1.15; }
    label { display: grid; gap: 6px; font-weight: 600; }
    input { width: 100%; min-height: 48px; padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r);
      background: var(--hy-surface); color: var(--hy-ink); font-size: var(--hy-text); }
    input:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .help { margin: 0; color: var(--hy-ink-2); }
    .code { font-size: var(--hy-text-l); letter-spacing: .12em; }
    .known { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); cursor: pointer; }
    .known input { flex: none; width: 20px; min-height: 20px; accent-color: var(--hy-brand); }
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
  /** T182: over a page, for this person only. Empty: the page « Se connecter ». */
  readonly again = input('');
  readonly entered = output<void>();
  /** « Ce n'est pas moi »: another person on this computer. */
  readonly other = output<void>();

  protected readonly email = linkedSignal(() => this.again());
  protected readonly password = signal('');
  protected readonly error = signal('');
  protected readonly loading = signal(false);
  /** T121: « code » once the password is good and this person has the sign-in in two steps. */
  protected readonly step = signal<'password' | 'code'>('password');
  protected readonly code = signal('');
  protected readonly remember = signal(false);
  protected readonly deviceDays = signal(0);
  /** U3: ?reset=ok → « Mot de passe modifié. Connectez-vous. » */
  protected readonly resetOk = new URLSearchParams(window.location.search).get('reset') === 'ok';

  /** T176: a voice shared from WhatsApp before the sign-in is not lost: its page opens first. */
  private enter(): void { if (this.again()) { this.loading.set(false); this.entered.emit(); return; } void sharedWaiting().catch(() => false).then(waits => this.router.navigate([waits ? '/a-ecouter' : '/'])); }

  submit(): void {
    if (this.loading()) return;
    if (!this.email().trim() || !this.password()) {
      this.error.set('Écrivez votre adresse e-mail et votre mot de passe.');
      return;
    }
    this.loading.set(true);
    this.error.set('');
    this.auth.login(this.email().trim(), this.password()).subscribe({
      next: r => {
        if (!codeNeeded(r)) { this.enter(); return; }
        this.deviceDays.set(r.deviceDays);
        this.code.set('');
        this.loading.set(false);
        this.step.set('code');
      },
      error: err => {
        this.error.set(loginError(err));
        this.loading.set(false);
      },
    });
  }

  submitCode(): void {
    if (this.loading()) return;
    if (!this.code().trim()) {
      this.error.set('Tapez le code affiché sur votre téléphone.');
      return;
    }
    this.loading.set(true);
    this.error.set('');
    this.auth.sendCode(this.code().trim(), this.remember()).subscribe({
      next: () => this.enter(),
      error: err => {
        this.loading.set(false);
        this.code.set('');
        if (err?.error?.code === 'SIGN_IN_AGAIN') this.back();
        this.error.set(err?.error?.message ?? loginError(null));
      },
    });
  }

  protected back(): void {
    this.step.set('password');
    this.password.set('');
    this.error.set('');
  }
}
