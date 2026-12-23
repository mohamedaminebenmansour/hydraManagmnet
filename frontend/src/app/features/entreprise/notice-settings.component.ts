import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { forkJoin } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { HOURS, NoticeExample, NoticeService, NoticeSettings, hour } from '@app/core/services/notice.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';

/** T81: « E-mails » of the page Entreprise. The gérant turns the morning e-mail on, sees what it says, and sends it to himself first. */
@Component({
  selector: 'app-notice-settings',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire le réglage des e-mails." (retry)="load()" /> }
    @else if (saved(); as s) {
      <section>
        <div class="title"><h2>E-mail du matin</h2>
          @if (!s.mailReady) { <hydra-status tone="wait" label="Service d'e-mail non réglé" /> }
          @else if (s.dailyOn) { <hydra-status tone="ok" label="Activé" /> }
          @else { <hydra-status tone="off" label="Désactivé" /> }
        </div>
        <p>Chaque personne reçoit ce qui attend son action, une fois par jour, sauf le dimanche. Rien n'attend : pas d'e-mail. Aucun montant ni aucun nom n'est écrit dedans.</p>
        @if (!s.mailReady) {
          <p class="warn">Aucun e-mail ne peut partir de ce serveur pour l'instant. Vous pouvez déjà choisir l'heure : les envois commenceront quand le service d'e-mail sera réglé.</p>
        }
        <label class="on"><input type="checkbox" [checked]="on()" (change)="on.set(!on())" /><strong>Envoyer l'e-mail du matin</strong></label>
        <hydra-field label="Heure d'envoi" for="nt-hour" help="Heure de Tunis. Une personne absente ne reçoit rien ; chacun peut l'arrêter dans « Mon compte ».">
          <select #h id="nt-hour" class="hy-input" (change)="at.set(h.value)">
            @for (x of hours; track x) { <option [value]="x" [selected]="x === at()">{{ x }}</option> }
          </select>
        </hydra-field>
        <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed()" (press)="save()" /></div>
        @if (lastText(); as t) { <p class="last" [class.warn]="!!s.last?.failed">{{ t }}</p> }
      </section>
      <section>
        <h2>Le vôtre, maintenant</h2>
        @if (example(); as e) {
          @if (e.subject) {
            <div class="letter">
              <p class="subject"><span>Objet</span> {{ e.subject }}</p>
              <ul>@for (l of e.lines; track l.text) {
                <li><span>{{ l.text }} @if (l.late) { <strong class="late">({{ l.late }})</strong> }</span><strong>{{ l.count }}</strong></li>
              }</ul>
            </div>
            <div class="acts"><hydra-button label="M'envoyer cet exemple" [busy]="sending()" [disabled]="!s.mailReady" (press)="send()" /></div>
          } @else { <p>Rien ne vous attend : vous ne recevriez pas d'e-mail.</p> }
        }
      </section>
    } @else { <p role="status">Chargement…</p> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr)); gap: var(--hy-6, 32px); align-items: start; }
    section { display: grid; gap: var(--hy-3); min-width: 0; }
    .title { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-title-s, 18px); }
    p { margin: 0; color: var(--hy-ink-2); }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .on { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); cursor: pointer; }
    .on input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    select { max-width: 160px; }
    .acts { display: flex; }
    .letter { border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); padding: var(--hy-3) var(--hy-4); }
    .subject { padding-bottom: var(--hy-3); border-bottom: 1px solid var(--hy-line); color: var(--hy-ink); font-weight: 600; }
    .subject span { margin-inline-end: var(--hy-2); color: var(--hy-ink-2); font-weight: 400; }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; }
    .late { color: var(--hy-bad); }
  `,
})
export class NoticeSettingsComponent {
  private readonly api = inject(NoticeService);
  private readonly msgs = inject(MessageService);
  protected readonly hours = HOURS;
  protected readonly saved = signal<NoticeSettings | null>(null);
  protected readonly example = signal<NoticeExample | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly sending = signal(false);
  protected readonly on = signal(false);
  protected readonly at = signal('07:00');
  protected readonly changed = computed(() => {
    const s = this.saved();
    return !!s && (s.dailyOn !== this.on() || hour(s.dailyAt) !== this.at());
  });
  protected readonly lastText = computed(() => {
    const l = this.saved()?.last;
    if (!l) return '';
    const day = new Date(l.day + 'T00:00:00').toLocaleDateString('fr-FR');
    const sent = l.sent === 1 ? '1 e-mail parti' : `${l.sent} e-mails partis`;
    return `Dernier envoi, le ${day} : ${sent}${l.failed ? `, ${l.failed} non parti${l.failed > 1 ? 's' : ''} après plusieurs essais. Vérifiez les adresses dans « Utilisateurs ».` : '.'}`;
  });

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    forkJoin([this.api.settings(), this.api.example()]).subscribe({
      next: ([s, e]) => { this.show(s); this.example.set(e); },
      error: () => this.failed.set(true),
    });
  }

  private show(s: NoticeSettings): void {
    this.saved.set(s);
    this.on.set(s.dailyOn);
    this.at.set(hour(s.dailyAt));
  }

  protected save(): void {
    this.busy.set(true);
    this.api.change({ dailyOn: this.on(), dailyAt: this.at() }).subscribe({
      next: s => { this.busy.set(false); this.show(s); this.msgs.add({ severity: 'success', summary: s.dailyOn ? `E-mail du matin activé, à ${hour(s.dailyAt)}` : 'E-mail du matin désactivé' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected send(): void {
    this.sending.set(true);
    this.api.sendExample().subscribe({
      next: () => { this.sending.set(false); this.msgs.add({ severity: 'success', summary: 'Envoyé à votre adresse', detail: 'Regardez aussi dans les courriers indésirables.' }); },
      error: err => { this.sending.set(false); this.msgs.add({ severity: 'error', summary: 'E-mail non parti', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
