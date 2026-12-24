import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { Router } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { SecondStepComponent } from './second-step.component';

/** T120: after the password, when the company asks for the sign-in in two steps and this person has not set it up. */
@Component({
  selector: 'app-second-step-page',
  imports: [ButtonComponent, SecondStepComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <main>
      <div class="logo"><img src="/img/hydra.svg" alt="" width="30" height="30" />HYDRA</div>
      <p>Votre entreprise demande une protection de plus pour votre compte. Cela prend deux minutes, une seule fois.</p>
      <app-second-step (done)="enter()" />
      <hydra-button label="Se déconnecter" icon="signOut" kind="quiet" (press)="auth.logout()" />
    </main>
  `,
  styles: `
    :host { display: grid; justify-items: center; min-height: 100vh; padding: var(--hy-5) var(--hy-4); background: var(--hy-ground); }
    main { display: grid; align-content: start; gap: var(--hy-4); width: 100%; max-width: 560px; padding: var(--hy-5); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r); background: var(--hy-surface); height: max-content; }
    .logo { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-l); font-weight: 700; }
    p { margin: 0; }
  `,
})
export class SecondStepPageComponent {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected enter(): void { this.auth.check().subscribe(() => this.router.navigate(['/'])); }
}
