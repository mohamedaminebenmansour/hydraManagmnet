import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { forkJoin } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { HOURS, LastSending, NoticeExample, NoticeService, NoticeSettings, hour } from '@app/core/services/notice.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T81: « E-mails » of the page Entreprise. The gérant turns the morning e-mail and the Monday report (T61) on, sees what they say, and tries them alone first. */
@Component({
  selector: 'app-notice-settings',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire le réglage des e-mails." (retry)="load()" /> }
    @else if (saved(); as s) {
      <section>
        @if (!s.mailReady) {
          <p class="warn">Aucun e-mail ne peut partir de ce serveur pour l'instant. Vous pouvez déjà choisir : les envois commenceront quand le service d'e-mail sera réglé.</p>
        }
        <div class="title"><h2>E-mail du matin</h2><hydra-status [tone]="state(s.dailyOn)[0]" [label]="state(s.dailyOn)[1]" /></div>
        <p>Chaque personne reçoit ce qui attend son action, une fois par jour, sauf le dimanche. Rien n'attend : pas d'e-mail. Aucun montant ni aucun nom n'est écrit dedans.</p>
        <label class="on"><input type="checkbox" [checked]="on()" (change)="on.set(!on())" /><strong>Envoyer l'e-mail du matin</strong></label>
        @if (lastText(s.last); as t) { <p [class.warn]="!!s.last?.failed">{{ t }}</p> }

        <div class="title next"><h2>Récap du lundi</h2><hydra-status [tone]="state(s.mondayOn)[0]" [label]="state(s.mondayOn)[1]" /></div>
        <p>Le PDF du tableau de bord, chaque lundi, aux personnes que vous choisissez. Il contient des montants.</p>
        <label class="on"><input type="checkbox" [checked]="monday()" (change)="turnMonday()" /><strong>Envoyer le récap du lundi</strong></label>
        @if (monday()) {
          <fieldset>
            <legend>Qui le reçoit</legend>
            @for (r of s.readers; track r.id) {
              <label class="on"><input type="checkbox" [checked]="chosen().has(r.id)" (change)="choose(r.id)" />{{ r.name }}</label>
            }
            @if (!chosen().size) { <p class="bad" role="alert">Choisissez au moins une personne.</p> }
            @else { <p>Seules les personnes qui peuvent voir l'argent de la société sont proposées.</p> }
          </fieldset>
        }
        @if (lastText(s.lastMonday); as t) { <p [class.warn]="!!s.lastMonday?.failed">{{ t }}</p> }

        <hydra-field class="next" label="Heure d'envoi" for="nt-hour" help="Heure de Tunis, pour les deux. Une personne absente ne reçoit rien ; chacun peut arrêter son e-mail du matin dans « Mon compte ».">
          <select #h id="nt-hour" class="hy-input" (change)="at.set(h.value)">
            @for (x of hours; track x) { <option [value]="x" [selected]="x === at()">{{ x }}</option> }
          </select>
        </hydra-field>
        <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed() || (monday() && !chosen().size)" [why]="changed() ? 'Choisissez au moins une personne pour le lundi.' : 'Changez un réglage pour enregistrer.'" (press)="save()" /></div>
      </section>
      <section>
        <h2>Votre e-mail du matin, maintenant</h2>
        @if (example(); as e) {
          @if (e.subject) {
            <div class="letter">
              <p class="subject"><span>Objet</span> {{ e.subject }}</p>
              <ul>@for (l of e.lines; track l.text) {
                <li><span>{{ l.text }} @if (l.late) { <strong class="late">({{ l.late }})</strong> }</span><strong>{{ l.count }}</strong></li>
              }</ul>
            </div>
            <div class="acts"><hydra-button label="M'envoyer cet exemple" [busy]="sending()" [disabled]="!s.mailReady" why="Les e-mails ne sont pas encore réglés sur le serveur." (press)="send(false)" /></div>
          } @else { <p>Rien ne vous attend : vous ne recevriez pas d'e-mail.</p> }
        }
        <div class="acts"><hydra-button label="M'envoyer le récap du lundi" [busy]="sending()" [disabled]="!s.mailReady" why="Les e-mails ne sont pas encore réglés sur le serveur." (press)="send(true)" /></div>
      </section>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr)); gap: var(--hy-5); align-items: start; }
    section { display: grid; gap: var(--hy-3); min-width: 0; }
    .title { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    .warn { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .on { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); cursor: pointer; }
    .on input { flex: none; width: 20px; height: 20px; margin: 0; accent-color: var(--hy-brand); }
    select { max-width: 160px; }
    .next { margin-top: var(--hy-3); padding-top: var(--hy-4); border-top: 1px solid var(--hy-line); }
    fieldset { margin: 0; padding: 0; border: 0; }
    legend { padding: 0; font-weight: 600; }
    .bad { color: var(--hy-bad); font-weight: 600; }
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
  private readonly auth = inject(AuthService);
  private readonly msgs = inject(MessageService);
  protected readonly hours = HOURS;
  protected readonly saved = signal<NoticeSettings | null>(null);
  protected readonly example = signal<NoticeExample | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly sending = signal(false);
  protected readonly on = signal(false);
  protected readonly at = signal('07:00');
  protected readonly monday = signal(false);
  protected readonly chosen = signal<ReadonlySet<string>>(new Set());
  protected readonly changed = computed(() => {
    const s = this.saved();
    return !!s && (s.dailyOn !== this.on() || hour(s.dailyAt) !== this.at() || s.mondayOn !== this.monday()
      || s.readers.some(r => r.chosen !== this.chosen().has(r.id)));
  });

  constructor() { this.load(); }

  protected state(on: boolean): [Tone, string] {
    return on ? ['ok', 'Activé'] : ['off', 'Désactivé'];
  }

  protected lastText(l: LastSending | null): string {
    if (!l) return '';
    const day = new Date(l.day + 'T00:00:00').toLocaleDateString('fr-FR');
    const sent = l.sent === 1 ? '1 e-mail parti' : `${l.sent} e-mails partis`;
    return `Dernier envoi, le ${day} : ${sent}${l.failed ? `, ${l.failed} non parti${l.failed > 1 ? 's' : ''} après plusieurs essais. Vérifiez les adresses dans « Personnes ».` : '.'}`;
  }

  /** Turned on for the first time: the person who does it is proposed, when allowed. */
  protected turnMonday(): void {
    this.monday.set(!this.monday());
    const me = this.auth.me()?.id;
    if (this.monday() && !this.chosen().size && me && this.saved()?.readers.some(r => r.id === me)) this.chosen.set(new Set([me]));
  }

  protected choose(id: string): void {
    this.chosen.update(all => { const next = new Set(all); if (!next.delete(id)) next.add(id); return next; });
  }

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
    this.monday.set(s.mondayOn);
    this.chosen.set(new Set(s.readers.filter(x => x.chosen).map(x => x.id)));
  }

  protected save(): void {
    this.busy.set(true);
    this.api.change({ dailyOn: this.on(), dailyAt: this.at(), mondayOn: this.monday(), readers: [...this.chosen()] }).subscribe({
      next: s => { this.busy.set(false); this.show(s); this.msgs.add({ severity: 'success', summary: 'Réglage des e-mails enregistré' }); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected send(monday: boolean): void {
    this.sending.set(true);
    this.api.sendExample(monday).subscribe({
      next: () => { this.sending.set(false); this.msgs.add({ severity: 'success', summary: 'Envoyé à votre adresse', detail: 'Regardez aussi dans les courriers indésirables.' }); },
      error: err => { this.sending.set(false); this.msgs.add({ severity: 'error', summary: 'E-mail non parti', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
