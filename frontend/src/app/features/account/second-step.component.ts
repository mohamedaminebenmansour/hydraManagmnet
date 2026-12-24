import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { SecondStepService, SecondStepStart, SecondStepState, squares } from '@app/core/services/second-step.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent } from '@app/shared/ui/status.component';

type Screen = 'state' | 'password' | 'image' | 'paper' | 'renew' | 'stop';

/** T120: my sign-in in two steps, in « Mon compte », and alone on its page when the company asks for it. */
@Component({
  selector: 'app-second-step',
  imports: [ButtonComponent, DatePipe, FormsModule, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (state(); as s) {
      <div class="title"><h2>Connexion en deux étapes</h2><hydra-status [tone]="s.on ? 'ok' : s.required ? 'wait' : 'off'" [label]="s.on ? 'Activée' : s.required ? 'À activer' : 'Désactivée'" /></div>
      @if (error()) { <p class="bad" role="alert">{{ error() }}</p> }
      @switch (screen()) {
        @case ('state') {
          @if (s.on) {
            <p>Activée le {{ s.since | date: 'dd/MM/yyyy' }}. Après le mot de passe, HYDRA demande le code affiché sur votre téléphone{{ s.deviceDays ? ', sauf sur un appareil reconnu' : '' }}.</p>
            <p [class.warn]="s.codesLeft < 3">{{ left() }}</p>
            <div class="acts">
              <hydra-button label="Nouveaux codes de secours" (press)="go('renew')" />
              <hydra-button label="Changer de téléphone ou arrêter" kind="quiet" (press)="go('stop')" />
            </div>
          } @else {
            <p>Si quelqu'un connaît votre mot de passe, il ne peut pas entrer sans votre téléphone. Il faut une application de codes gratuite, par exemple Google Authenticator ou Microsoft Authenticator. Elle marche sans réseau.</p>
            <div class="acts"><hydra-button label="Activer" icon="rights" kind="main" (press)="go('password')" /></div>
          }
        }
        @case ('password') {
          <form (ngSubmit)="start()">
            <label for="ss-pass">Votre mot de passe HYDRA
              <input id="ss-pass" name="password" type="password" autocomplete="current-password" class="hy-input" [ngModel]="typed()" (ngModelChange)="typed.set($event)" /></label>
            <div class="acts"><hydra-button label="Continuer" kind="main" type="submit" [busy]="busy()" [disabled]="!typed()" /><hydra-button label="Annuler" kind="quiet" (press)="go('state')" /></div>
          </form>
        }
        @case ('image') {
          @if (phone(); as p) {
            <ol>
              <li>Installez une application de codes sur votre téléphone.
                <span class="help">Google Authenticator, Microsoft Authenticator, ou celle que vous avez déjà.</span></li>
              <li>Dans cette application, ajoutez un compte et visez cette image.
                <svg class="qr" [attr.viewBox]="'0 0 ' + p.rows.length + ' ' + p.rows.length" role="img" aria-label="Image à lire avec l'application de codes" shape-rendering="crispEdges">
                  <rect width="100%" height="100%" /><path [attr.d]="drawing()" /></svg>
                <span class="help">Vous êtes sur le téléphone ? <a [href]="p.address">Ouvrir l'application</a>, ou tapez cette clé : <code>{{ key() }}</code></span></li>
              <li>
                <form (ngSubmit)="confirm()">
                  <label for="ss-code">Tapez le code de 6 chiffres affiché
                    <input id="ss-code" name="code" class="hy-input code" autocomplete="one-time-code" inputmode="numeric" maxlength="7" [ngModel]="typed()" (ngModelChange)="typed.set($event)" /></label>
                  <div class="acts"><hydra-button label="Vérifier et activer" kind="main" type="submit" [busy]="busy()" [disabled]="!typed()" /><hydra-button label="Annuler" kind="quiet" (press)="go('state')" /></div>
                </form></li>
            </ol>
          }
        }
        @case ('paper') {
          <p><strong>Notez ces 8 codes de secours maintenant.</strong> Chacun ouvre HYDRA une seule fois, si vous perdez le téléphone. Gardez-les sur papier, pas dans le téléphone. Ils ne seront plus affichés.</p>
          <ul class="codes">@for (c of paper(); track c) { <li><code>{{ c }}</code></li> }</ul>
          <div class="acts"><hydra-button label="Télécharger pour imprimer" icon="document" (press)="download()" /></div>
          <label class="noted"><input type="checkbox" [checked]="noted()" (change)="noted.set(!noted())" /> J'ai noté mes codes</label>
          <div class="acts"><hydra-button label="Terminer" kind="main" [disabled]="!noted()" (press)="finish()" /></div>
        }
        @default {
          <form (ngSubmit)="screen() === 'stop' ? stop() : renew()">
            <p>{{ screen() === 'stop' ? (s.required ? 'Votre entreprise demande la connexion en deux étapes : après l\'arrêt, vous l\'activerez tout de suite sur le nouveau téléphone.' : 'Après l\'arrêt, seul le mot de passe sera demandé. Pour un nouveau téléphone, arrêtez puis activez à nouveau.')
              : 'Les anciens codes de secours ne marcheront plus.' }}</p>
            <label for="ss-again">Code de votre téléphone, ou un code de secours
              <input id="ss-again" name="code" class="hy-input code" autocomplete="one-time-code" [ngModel]="typed()" (ngModelChange)="typed.set($event)" /></label>
            <div class="acts"><hydra-button [label]="screen() === 'stop' ? 'Arrêter' : 'Donner de nouveaux codes'" [kind]="screen() === 'stop' ? 'danger' : 'main'" type="submit" [busy]="busy()" [disabled]="!typed()" />
              <hydra-button label="Annuler" kind="quiet" (press)="go('state')" /></div>
          </form>
        }
      }
    }
  `,
  styles: `
    :host, form { display: grid; gap: var(--hy-3); }
    .title, .acts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    p strong { color: var(--hy-ink); }
    .warn { color: var(--hy-wait); font-weight: 600; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    label { display: grid; gap: var(--hy-2); max-width: 360px; font-weight: 600; }
    .code { letter-spacing: .12em; }
    ol { display: grid; gap: var(--hy-4); margin: 0; padding-inline-start: var(--hy-5); }
    li::marker { font-weight: 700; }
    .help { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    a { color: var(--hy-brand); font-weight: 600; }
    code { overflow-wrap: anywhere; font-weight: 700; color: var(--hy-ink); }
    .qr { display: block; width: min(220px, 70vw); margin: var(--hy-2) 0; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .qr rect { fill: white; }
    .qr path { fill: black; }
    .codes { display: grid; grid-template-columns: repeat(auto-fill, minmax(130px, 1fr)); gap: var(--hy-2); margin: 0; padding: var(--hy-3); list-style: none;
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .codes code { font-size: var(--hy-text-l); }
    .noted { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); cursor: pointer; }
    .noted input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
  `,
})
export class SecondStepComponent {
  private readonly api = inject(SecondStepService);
  private readonly msgs = inject(MessageService);
  /** It is on and the paper is noted: the page of the forced start goes to HYDRA. */
  readonly done = output<void>();
  protected readonly state = signal<SecondStepState | null>(null);
  protected readonly screen = signal<Screen>('state');
  protected readonly typed = signal('');
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly phone = signal<SecondStepStart | null>(null);
  protected readonly paper = signal<string[]>([]);
  protected readonly noted = signal(false);
  protected readonly drawing = computed(() => squares(this.phone()?.rows ?? []));
  protected readonly key = computed(() => (this.phone()?.secret.match(/.{1,4}/g) ?? []).join(' '));
  protected readonly left = computed(() => {
    const n = this.state()?.codesLeft ?? 0;
    if (!n) return 'Il ne vous reste aucun code de secours : demandez-en de nouveaux.';
    return n === 1 ? 'Il vous reste 1 code de secours.' : `Il vous reste ${n} codes de secours.`;
  });

  constructor() { this.load(); }

  protected go(screen: Screen): void {
    this.screen.set(screen);
    this.typed.set('');
    this.error.set('');
  }

  protected start(): void { this.send(this.api.start(this.typed()), p => { this.phone.set(p); this.go('image'); }); }
  protected confirm(): void { this.send(this.api.confirm(this.typed()), r => this.showPaper(r.codes)); }
  protected renew(): void { this.send(this.api.newCodes(this.typed()), r => this.showPaper(r.codes)); }

  protected stop(): void {
    this.send(this.api.stop(this.typed()), () => {
      this.msgs.add({ severity: 'success', summary: 'Connexion en deux étapes arrêtée' });
      this.go('state');
      this.load();
    });
  }

  protected finish(): void {
    this.paper.set([]);
    this.go('state');
    this.load();
    this.done.emit();
  }

  protected download(): void {
    const text = 'HYDRA, codes de secours\r\nChaque code marche une seule fois. À garder sur papier, loin du téléphone.\r\n\r\n' + this.paper().join('\r\n') + '\r\n';
    const url = URL.createObjectURL(new Blob([text], { type: 'text/plain;charset=utf-8' }));
    Object.assign(document.createElement('a'), { href: url, download: 'hydra-codes-de-secours.txt' }).click();
    setTimeout(() => URL.revokeObjectURL(url));
  }

  private showPaper(codes: string[]): void {
    this.paper.set(codes);
    this.phone.set(null);
    this.noted.set(false);
    this.go('paper');
  }

  private send<T>(call: Observable<T>, next: (r: T) => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    call.subscribe({
      next: r => { this.busy.set(false); next(r); },
      error: err => { this.busy.set(false); this.typed.set(''); this.error.set(serverMessage(err, 'Impossible pour le moment. Réessayez.')); },
    });
  }

  private load(): void { this.api.state().subscribe({ next: s => this.state.set(s), error: () => this.state.set(null) }); }
}
