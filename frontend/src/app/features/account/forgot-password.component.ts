import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { InputTextModule } from 'primeng/inputtext';
import { AccountService } from '@app/core/services/account.service';
import { ButtonComponent } from '@app/shared/ui/button.component';

@Component({
    selector: 'app-forgot-password',
    imports: [ButtonComponent, FormsModule, InputTextModule, RouterLink],
    template: `
    <div class="auth-page">
      <div class="auth-card">
        <div class="logo"><i class="pi pi-shield"></i></div>
        <h2>HYDRA</h2>
        <p class="title">Mot de passe oublié</p>

        @if (mailEnabled()) {
          <div class="field">
            <label>Email</label>
            <input pInputText type="email" autocomplete="email"
                   [(ngModel)]="email" placeholder="Votre adresse email" />
          </div>
          <hydra-button label="Envoyer le lien" icon="send" kind="main" [busy]="sending()" (press)="send()" />
          @if (message()) {
            <div class="info-msg">
              <i class="pi pi-info-circle"></i>
              <span>{{ message() }}</span>
            </div>
          }
          <p class="note">Pensez à vérifier vos courriers indésirables.</p>
        } @else {
          <p class="disabled-msg">
            Demandez à votre administrateur de réinitialiser votre mot de passe.
            Il vous donnera un mot de passe temporaire.
          </p>
        }

        <a class="back-link" routerLink="/login">← Retour à la connexion</a>
      </div>
    </div>
  `,
    styles: [`
    .auth-page { min-height: 100vh; display: flex; align-items: center; justify-content: center;
      background: var(--hy-ink); padding: 20px; }
    .auth-card { background: var(--hy-surface); border-radius: var(--hy-r-l); padding: 36px; width: 420px; max-width: 100%;
      display: flex; flex-direction: column; gap: var(--hy-4); }
    .logo { width: 56px; height: 56px; margin: 0 auto; border-radius: var(--hy-r-l); background: var(--hy-brand);
      color: var(--hy-on-brand); display: flex; align-items: center; justify-content: center; }
    .logo i { font-size: var(--hy-title); }
    h2 { margin: var(--hy-1) 0 0; text-align: center; letter-spacing: 3px; color: var(--hy-ink); }
    .title { text-align: center; color: var(--hy-ink-2); font-size: var(--hy-text); font-weight: 600; margin: 0 0 var(--hy-2); }
    .field { display: flex; flex-direction: column; gap: 6px; }
    .field label { font-size: var(--hy-text-s); font-weight: 700; color: var(--hy-ink-2); }
    :host ::ng-deep .full-btn { width: 100%; }
    .info-msg { padding: 10px 14px; border-radius: var(--hy-r-s); background: var(--hy-brand-soft); color: var(--hy-brand-strong);
      font-size: var(--hy-text); display: flex; gap: var(--hy-2); align-items: flex-start; }
    .note { font-size: var(--hy-text-s); color: var(--hy-ink-2); margin: 0; }
    .disabled-msg { color: var(--hy-ink-2); font-size: var(--hy-text); line-height: 1.5; margin: 0; }
    .back-link { color: var(--hy-brand); font-size: var(--hy-text); text-decoration: none; text-align: center; }
    .back-link:hover { text-decoration: underline; }
  `]
})
export class ForgotPasswordComponent implements OnInit {
  private account = inject(AccountService);
  private router = inject(Router);

  email = '';
  sending = signal(false);
  mailEnabled = signal(false);
  message = signal<string | null>(null);

  ngOnInit(): void {
    this.account.mailStatus().subscribe({
      next: s => this.mailEnabled.set(s.enabled),
      error: () => this.mailEnabled.set(false)
    });
  }

  send(): void {
    if (this.sending()) return;
    this.sending.set(true);
    this.message.set(null);
    this.account.forgotPassword(this.email).subscribe({
      next: (r) => {
        this.sending.set(false);
        this.message.set(r.message);
      },
      error: () => {
        this.sending.set(false);
        // Always show the neutral message, even on error
        this.message.set("Si un compte existe pour cette adresse, un lien vient d'y être envoyé.");
      }
    });
  }
}
