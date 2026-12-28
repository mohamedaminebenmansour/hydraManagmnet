import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PushDevice, PushState } from '@app/core/push-device';
import { serverMessage } from '@app/core/services/bank.service';
import { MyPush, NoticeService, hour } from '@app/core/services/notice.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent } from '@app/shared/ui/status.component';

/** T184, PT1: « Prévenu tout de suite » of « Mon compte ». One press, on this device only. Hidden when it cannot be read: the page stays usable. */
@Component({
  selector: 'app-push-choice',
  imports: [ButtonComponent, DatePipe, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (mine(); as m) {
      <div class="title"><h2>Prévenu tout de suite</h2>@if (on()) { <hydra-status [tone]="mine()?.companyOn ? 'ok' : 'wait'" [label]="mine()?.companyOn ? 'Activé ici' : 'En pause'" /> }</div>
      <p>Une notification sur cet appareil quand il y a :</p>
      <ul><li>un message urgent à écouter</li><li>une question pour vous</li><li>une réponse à votre message</li><li>un paiement à décider</li><li>une demande, une commande ou un signalement qui arrive chez vous</li><li>la réponse à ce que vous avez demandé</li></ul>
      <p>Jamais de nom, de montant ni de chantier. {{ hours(m) }}</p>
      @if (!m.ready) { <p class="warn">Pas encore réglé sur ce serveur. Demandez à la personne qui installe HYDRA.</p> }
      @else if (!m.companyOn) { <p class="warn">Votre société a arrêté les notifications.</p> }
      @else {
        @switch (state()) {
          @case ('ask') { <hydra-button kind="main" icon="ok" label="Oui, me prévenir ici" [busy]="busy()" (press)="yes(m)" /> }
          @case ('refused') { <p class="warn">Le navigateur bloque les notifications de HYDRA. Touchez l'icône à gauche de l'adresse, autorisez les notifications, puis rechargez la page.</p> }
          @case ('iphone') { <p class="warn">Sur iPhone, il faut d'abord installer HYDRA : touchez « Partager », puis « Sur l'écran d'accueil ». Ouvrez HYDRA depuis cette icône et revenez ici.</p> }
          @case ('cannot') { <p class="warn">Ce navigateur ne sait pas montrer de notification. Essayez avec Chrome, Edge ou Firefox.</p> }
        }
      }
      @if (m.devices.length) {
        <h3>Mes appareils prévenus</h3>
        <ul class="devices">
          @for (d of m.devices; track d.id) {
            <li><span><strong>{{ d.name }}</strong>@if (d.id === here()) { (celui-ci)}<small>depuis le {{ d.since | date: 'dd/MM/yyyy' }}@if (d.toldAt) {, dernière le {{ d.toldAt | date: 'dd/MM à HH:mm' }}}</small></span>
              <hydra-button kind="quiet" [label]="'Retirer'" [disabled]="busy()" (press)="no(d.id)" /></li>
          }
        </ul>
        @if (m.ready) { <hydra-button label="Essayer maintenant" [busy]="busy()" (press)="tryIt()" /> }
      }
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); justify-items: start; }
    :host:empty { display: none; }
    .title { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
    h2, h3 { margin: 0; font-size: var(--hy-text-l); }
    h3 { font-size: var(--hy-text-m); }
    p { margin: 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    ul { margin: 0; padding-inline-start: var(--hy-5); font-size: var(--hy-text-s); }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .devices { width: 100%; padding: 0; list-style: none; }
    .devices li { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-3); border-top: 1px solid var(--hy-line); padding: var(--hy-1) 0; }
    small { display: block; color: var(--hy-ink-2); }
  `,
})
export class PushChoiceComponent {
  private readonly api = inject(NoticeService);
  private readonly device = inject(PushDevice);
  private readonly auth = inject(AuthService);
  private readonly msgs = inject(MessageService);
  protected readonly mine = signal<MyPush | null>(null);
  protected readonly state = signal<PushState>('cannot');
  protected readonly here = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly on = computed(() => !!this.here() && !!this.mine()?.devices.some(d => d.id === this.here()));

  constructor() { this.api.push().subscribe({ next: m => void this.show(m), error: () => this.mine.set(null) }); }

  protected hours(m: MyPush): string {
    return `De ${hour(m.from)} à ${hour(m.to)}${m.sunday ? '' : ', sauf le dimanche'} ; un danger est signalé à toute heure.`;
  }

  protected yes(m: MyPush): Promise<void> {
    return this.run('Notification non activée', async () => {
      const after = await this.device.yes(this.me(), m.key!);
      await this.show(after ?? m);
      if (after) this.msgs.add({ severity: 'success', summary: 'Vous serez prévenu sur cet appareil' });
    });
  }

  protected no(id: string): Promise<void> {
    return this.run('Appareil non retiré', async () => {
      await this.show(await this.device.no(id));
      this.msgs.add({ severity: 'success', summary: 'Cet appareil ne sera plus prévenu' });
    });
  }

  protected tryIt(): Promise<void> {
    return this.run('Essai non parti', () => new Promise((ok, bad) => this.api.pushTry().subscribe({ complete: ok, error: bad })));
  }

  private me(): string { return this.auth.me()?.id ?? ''; }

  private async show(m: MyPush): Promise<void> {
    this.here.set(await this.device.here().catch(() => null));
    const s = this.device.state(this.me());
    this.state.set(s === 'on' && !this.here() ? 'ask' : s);
    this.mine.set(m);
  }

  private async run(failed: string, work: () => Promise<void>): Promise<void> {
    this.busy.set(true);
    try { await work(); } catch (e) {
      this.msgs.add({ severity: 'error', summary: failed, detail: serverMessage(e, 'Le navigateur n\'a pas pu joindre son service de notification. Vérifiez la connexion et réessayez.') });
    } finally { this.busy.set(false); }
  }
}
