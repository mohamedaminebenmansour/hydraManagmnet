import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Channel, LetterApi, PastReminder, RemindKind, RemindLang, RemindPage } from './letter.api';
import { holes, tunisToday } from './letter-words';

/** What a person says about a letter that left, the most usual first. */
const WAYS: { how: Channel; label: string }[] = [
  { how: 'EMAIL', label: 'Par e-mail' }, { how: 'WHATSAPP', label: 'Par WhatsApp' }, { how: 'HAND', label: 'En main propre' }, { how: 'POST', label: 'Par la poste' },
];

/**
 * T191 (docs/modules/letter/relancer.md) « Relancer », on the page of the late thing: since when, the letter ready to read in French or in Arabic,
 * and « envoyée le… par… » said by a person. HYDRA sends nothing. Nothing is shown when nothing is late and nobody ever wrote.
 */
@Component({
  selector: 'app-remind',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page(); as p) {
      @if (p.late || p.past.length) {
        <section aria-label="Relancer">
          <div class="head">
            <p [class.late]="p.late"><hydra-icon [name]="p.late ? 'late' : 'ok'" /> {{ p.late ? p.says : 'Plus rien en retard ici.' }}</p>
            @if (ready()) { <hydra-button icon="send" [label]="sentBefore() ? 'Relancer encore' : 'Relancer'" (press)="start()" /> }
          </div>
          @if (p.next) { <p class="hint">{{ p.next }}</p> }
          @if (p.past.length) {
            <ul>
              @for (x of p.past; track x.id) {
                <li><span><a [href]="api.reminderPdf(x.id)" target="_blank" rel="noopener">{{ x.number }}</a> {{ x.says }}</span>
                  @if (!x.sent && !x.cancelled && p.canWrite) { <hydra-button kind="main" icon="ok" label="Elle est partie" (press)="say(x)" /> }</li>
              }
            </ul>
          }
        </section>
      }
      <hydra-panel [title]="made() ? 'Lettre ' + made()!.number : 'Relancer ' + (p.partyName ?? '')" [(open)]="open" [dirty]="typed()">
        <div class="form">
          @if (made(); as m) {
            <p class="hint">{{ m.says }} HYDRA n'envoie rien : ouvrez le PDF, envoyez-le vous-même, puis dites ici comment.</p>
            <a class="pdf" [href]="api.reminderPdf(m.id)" target="_blank" rel="noopener"><hydra-icon name="pdf" /> Ouvrir le PDF</a>
            @if (cancelling()) {
              <hydra-field label="Pourquoi l'annuler ?" for="rm-why" help="Le numéro reste dans le registre, avec cette raison."><input #w id="rm-why" class="hy-input" maxlength="300" [value]="why()" (input)="why.set(w.value); typed.set(true)" /></hydra-field>
              <div class="acts"><hydra-button kind="danger" icon="remove" label="Annuler la lettre" [disabled]="why().trim().length < 3" why="Écrivez le motif." [busy]="busy()" (press)="cancel(m)" /><hydra-button label="La garder" (press)="cancelling.set(false); typed.set(false)" /></div>
            } @else {
              <h3>Comment est-elle partie ?</h3>
              <hydra-field label="Envoyée le" for="rm-on" help="Aujourd'hui, si vous ne changez rien."><hydra-date-input inputId="rm-on" [value]="on()" (valueChange)="on.set($event)" /></hydra-field>
              <div class="ways">@for (y of ways; track y.how) { <hydra-button icon="ok" [label]="y.label" [disabled]="!on()" why="Choisissez le jour." [busy]="busy()" (press)="sent(m, y.how)" /> }</div>
              <hydra-button kind="quiet" icon="remove" label="Cette lettre est fausse" (press)="cancelling.set(true)" />
            }
          } @else {
            <p class="late"><hydra-icon name="late" /> {{ p.says }}</p>
            @if (p.careful.length) {
              <div class="careful"><strong>Avant d'écrire, vérifiez. Ce n'est pas dans la lettre :</strong><ul>@for (c of p.careful; track $index) { <li>{{ c }}</li> }</ul></div>
            }
            <div class="langs" role="group" aria-label="Langue de la lettre">
              @for (l of langs; track l.key) { <button type="button" [class.on]="lang() === l.key" [attr.aria-pressed]="lang() === l.key" (click)="choose(l.key)">{{ l.label }}</button> }
            </div>
            <hydra-field label="Objet" for="rm-subject"><input #s id="rm-subject" class="hy-input" maxlength="300" [attr.dir]="dir()" [attr.lang]="lang().toLowerCase()" [value]="subject()" (input)="subject.set(s.value); typed.set(true)" /></hydra-field>
            <hydra-field label="Est-ce que cette lettre dit vrai ?" for="rm-body" help="Elle vient de vos papiers dans HYDRA. Corrigez ce qui ne va pas."><textarea #b id="rm-body" class="hy-input" rows="14" maxlength="8000" [attr.dir]="dir()" [attr.lang]="lang().toLowerCase()" [value]="body()" (input)="body.set(b.value); typed.set(true)"></textarea></hydra-field>
            @if (empty()) { <p class="late" role="alert"><hydra-icon name="late" /> Il reste {{ empty() === 1 ? 'un vide' : empty() + ' vides' }} entre [ ]. Remplissez-{{ empty() === 1 ? 'le' : 'les' }} d'abord.</p> }
          }
        </div>
        @if (!made()) { <div foot><hydra-button kind="main" icon="document" label="Faire la lettre" [disabled]="!!empty() || !subject().trim() || !body().trim()" [why]="empty() ? 'Remplissez les mots « à compléter ».' : 'Écrivez un objet et un texte.'" [busy]="busy()" (press)="write(p)" /></div> }
      </hydra-panel>
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    p, h3, ul { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .head { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-3); justify-content: space-between; align-items: center; }
    .head p { flex: 1 1 240px; font-weight: 600; }
    .late { color: var(--hy-wait); font-weight: 600; }
    .hint { color: var(--hy-ink-2); }
    ul { display: grid; gap: var(--hy-1); padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-3); justify-content: space-between; align-items: center; }
    a { color: var(--hy-brand); font-weight: 600; }
    .form { display: grid; gap: var(--hy-4); }
    .form > hydra-button { justify-self: start; }
    .careful { display: grid; gap: var(--hy-1); padding: var(--hy-3); border-radius: var(--hy-r); color: var(--hy-wait); background: var(--hy-wait-soft); }
    .langs, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .langs button { min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    .langs .on { border-color: var(--hy-brand); color: var(--hy-brand); font-weight: 600; }
    .ways { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: var(--hy-2); }
    .pdf { display: inline-flex; align-items: center; justify-content: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); color: var(--hy-ink); text-decoration: none; }
  `,
})
export class RemindComponent {
  readonly kind = input.required<RemindKind>();
  readonly id = input.required<string>();
  /** Anything that changes when the page does: read again. */
  readonly version = input<unknown>();
  protected readonly api = inject(LetterApi);
  private readonly msgs = inject(MessageService);

  protected readonly ways = WAYS;
  protected readonly langs: { key: RemindLang; label: string }[] = [{ key: 'FR', label: 'Français' }, { key: 'AR', label: 'العربية' }];
  protected readonly page = signal<RemindPage | null>(null);
  protected readonly ready = computed(() => { const p = this.page(); return !!p?.canWrite && !!p.texts.FR && p.state !== 'WAIT'; });
  protected readonly sentBefore = computed(() => !!this.page()?.past.some(x => x.sent && !x.cancelled));
  protected readonly open = signal(false);
  protected readonly made = signal<PastReminder | null>(null);
  protected readonly lang = signal<RemindLang>('FR');
  protected readonly dir = computed(() => (this.lang() === 'AR' ? 'rtl' : null));
  protected readonly subject = signal('');
  protected readonly body = signal('');
  protected readonly empty = computed(() => holes(this.subject() + '\n' + this.body()));
  protected readonly on = signal('');
  protected readonly why = signal('');
  protected readonly cancelling = signal(false);
  protected readonly typed = signal(false);
  protected readonly busy = signal(false);
  /** The same key for the same letter: a second press makes no second one. */
  private key = '';

  /** Beside the page: whoever may not see it sees nothing here, and the page stays whole. */
  constructor() { effect(() => { this.version(); this.api.reminder(this.kind(), this.id()).subscribe({ next: p => this.page.set(p), error: () => this.page.set(null) }); }); }

  protected start(): void {
    this.key = crypto.randomUUID();
    this.made.set(null);
    this.choose(this.page()!.lang);
    this.open.set(true);
  }

  protected choose(l: RemindLang): void {
    const t = this.page()?.texts[l];
    this.lang.set(l);
    this.subject.set(t?.subject ?? '');
    this.body.set(t?.body ?? '');
    this.typed.set(false);
  }

  protected say(x: PastReminder): void {
    this.made.set(x);
    this.on.set(tunisToday());
    this.why.set('');
    this.cancelling.set(false);
    this.typed.set(false);
    this.open.set(true);
  }

  protected write(p: RemindPage): void {
    this.run(this.api.remind({ id: this.key, kind: this.kind(), aboutId: this.id(), lang: this.lang(), subject: this.subject().trim(), body: this.body().trim(), partyAddress: p.partyAddress }), 'Lettre faite',
      now => { const x = now.past.find(y => y.id === this.key); if (x) this.say(x); });
  }

  protected sent(m: PastReminder, how: Channel): void { this.run(this.api.reminderSent(m.id, this.on(), how, m.version), 'Noté : la lettre est partie', () => this.open.set(false)); }

  protected cancel(m: PastReminder): void { this.run(this.api.cancelReminder(m.id, this.why().trim(), m.version), 'Lettre annulée', () => this.open.set(false)); }

  private run(call: Observable<RemindPage>, done: string, then: (p: RemindPage) => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: p => { this.busy.set(false); this.typed.set(false); this.page.set(p); this.msgs.add({ severity: 'success', summary: done, detail: p.next ?? '' }); then(p); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 9000 }); },
    });
  }
}
