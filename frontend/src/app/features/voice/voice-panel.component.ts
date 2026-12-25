import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, tap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { TicketService } from '@app/core/services/ticket.service';
import { NeedAskComponent } from '@app/features/need/need-ask.component';
import { NewNeed } from '@app/features/need/need.api';
import { needLook } from '@app/features/need/need-words';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { AlertComponent } from '@app/shared/ui/alert.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { VoiceSayComponent } from './voice-say.component';
import { VoiceSoundComponent } from './voice-sound.component';
import { VoiceApi, VoiceChoice, VoiceDetail, VoiceKind, VoiceKnown, VoiceLink, VoicePart } from './voice.api';
import { VOICE_KINDS, VOICE_SOURCES, VOICE_STATES, dayHour, voiceState } from './voice-words';

type Doing = '' | 'problem' | 'known' | 'answer' | 'ask' | 'reply' | 'correct';
const PARTS: Record<VoicePart['way'], string> = { IN: 'Dit', ASK: 'Question', ANSWER: 'Réponse' };

/**
 * T176: one message. The sound stays on top; under it, what this person can make of it, and nothing else. Hearing it takes it in hand,
 * so two persons never make two orders of the same voice.
 */
@Component({
  selector: 'app-voice-panel',
  imports: [AlertComponent, ButtonComponent, ErrorComponent, HistoryComponent, IconComponent, NeedAskComponent, PanelComponent, PickComponent, ReasonButtonComponent, StatusComponent, VoiceSayComponent, VoiceSoundComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="sender()" [(open)]="open" [dirty]="doing() === 'problem' && title().length > 0">
      @if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
      @else if (d(); as d) {
        <div class="all">
          <p class="where"><hydra-status [tone]="look().tone" [label]="look().label" />@if (d.row.kind === 'DANGER') { <hydra-status tone="bad" label="Danger" /> } @else if (d.row.urgent) { <hydra-status tone="bad" label="Urgent" /> }<strong>{{ d.row.where }}</strong></p>
          <p class="hint">{{ d.row.projectName }} · {{ source() }}, dit le {{ at(d.row.saidAt) }}@if (d.row.saidHow === 'PERSON') { (heure écrite par {{ d.row.addedBy }}) }@if (d.row.source !== 'SAID') { · ajouté par {{ d.row.addedBy }} le {{ at(d.row.receivedAt) }} }</p>

          <div class="talk">
            @for (p of d.parts; track p.id) {
              <div [class.ours]="p.way !== 'IN'">
                @if (d.parts.length > 1) { <small>{{ ways[p.way] }}{{ p.way === 'IN' ? '' : ' de ' + p.by }}, {{ at(p.at) }}</small> }
                @if (p.words) { <p class="words">{{ p.words }}</p> }
                @else if (p.type === 'photo') { <a [href]="file(p)" target="_blank" rel="noopener"><img [src]="file(p)" alt="Photo du message" loading="lazy" /></a> }
                @else { <app-voice-sound [message]="d.row.id" [part]="p.id" [auto]="p.id === auto()" (started)="heard()" /> }
              </div>
            }
          </div>

          @if (d.links.length) {
            <section><h3>Ce que c'est devenu</h3>
              <ul>@for (l of d.links; track l.id) { <li><hydra-icon [name]="l.kind === 'NEED' ? 'todo' : 'problem'" /><span><strong>{{ l.title }}</strong> <small>{{ word(l) }}@if (l.known) { · déjà connu }</small></span>
                @if (l.opens) { <hydra-button kind="quiet" icon="open" label="Ouvrir" [link]="l.kind === 'NEED' ? '/besoins' : '/tickets/' + l.id" [params]="l.kind === 'NEED' ? { demande: l.id } : {}" /> }</li> }</ul></section>
          }

          @if (d.may.reply && doing() !== 'reply') {
            <section class="todo"><h3>{{ own() ? 'On vous demande une précision' : 'La question attend une réponse' }}</h3>
              @if (!d.senderId) { <p class="hint">{{ d.row.sender }} n'a pas de compte : posez la question par WhatsApp ou au téléphone, puis ajoutez ici ce qui est répondu.</p> }
              <div><hydra-button kind="main" icon="voice" [label]="own() ? 'Répondre' : 'Ajouter la réponse reçue'" (press)="doing.set('reply')" /></div></section>
          }
          @if (doing() === 'reply') { <app-voice-say ask="La réponse" label="Envoyer la réponse" [files]="!own()" [busy]="busy()" (said)="say('reply', $event)" (left)="doing.set('')" /> }
          @if (d.may.work && d.may.holder; as h) {
            <hydra-alert tone="wait" [title]="h + ' s\\'occupe déjà de ce message.'"><hydra-button label="Le prendre à sa place" [busy]="busy()" (press)="run('Message pris', api.take(d.row.id, true))" /></hydra-alert>
          } @else if (d.may.work) {
            @switch (doing()) {
              @case ('') {
                <section class="todo"><h3>{{ d.links.length ? 'Autre chose dans ce message ?' : 'Que faire de ce message ?' }}</h3>
                  <div class="acts big">
                    @if (d.may.need) { <hydra-button [kind]="calm() || isProblem() ? 'plain' : 'main'" icon="todo" label="Créer une demande" (press)="ask()" /> }
                    @if (d.may.problem) { <hydra-button [kind]="!calm() && isProblem() ? 'main' : 'plain'" icon="problem" label="Créer un problème" (press)="openProblem()" /> }
                    <hydra-button icon="send" label="Répondre" (press)="doing.set('answer')" />
                    <hydra-button icon="search" label="Déjà connu" (press)="openKnown()" />
                  </div>
                  @if (d.links.length) { <div><hydra-button [kind]="asked() ? 'plain' : 'main'" icon="ok" label="C'est tout" [busy]="busy()" (press)="run('Message terminé', api.finish(d.row.id))" /></div> }
                  @else { <label class="box"><input type="checkbox" [checked]="more()" (change)="more.set($any($event.target).checked)" /> Ce message parle de plusieurs choses</label> }
                  <div class="acts">
                    @if (!asked()) { <hydra-button kind="quiet" icon="voice" label="Je n'ai pas compris" (press)="doing.set('ask')" /> }
                    <hydra-button kind="quiet" icon="sort" label="Corriger" (press)="openCorrect()" />
                    @if (!d.links.length) { <hydra-reason-button inputId="voice-close" icon="close" label="Fermer sans suite" [ask]="'Pourquoi ? ' + d.row.sender + ' lira cette raison.'" [busy]="busy()" (confirmed)="run('Message fermé', api.close(d.row.id, $event))" /> }
                  </div></section>
              }
              @case ('problem') {
                <section class="todo"><h3>Quel problème ?</h3>
                  <div class="chips" role="radiogroup" aria-label="Quel problème ?">@for (c of categories(); track c.code) { <button type="button" role="radio" [attr.aria-checked]="category() === c.code" (click)="category.set(c.code)">{{ c.label }}</button> }</div>
                  <label for="voice-problem">En quelques mots <small>(facultatif)</small></label>
                  <input id="voice-problem" class="hy-input" maxlength="200" [value]="title()" (input)="title.set($any($event.target).value)" />
                  <label class="box"><input type="checkbox" [checked]="blocking()" (change)="blocking.set($any($event.target).checked)" /> Le chantier est arrêté</label>
                  <div class="acts"><hydra-button kind="main" icon="ok" label="Créer le problème" [disabled]="!category()" [busy]="busy()" (press)="makeProblem()" /><hydra-button kind="quiet" label="Annuler" (press)="doing.set('')" /></div></section>
              }
              @case ('known') {
                <section class="todo"><h3>Quelle demande, quel problème ?</h3>
                  <hydra-pick inputId="voice-known" [options]="known()" [chosen]="same()?.label ?? ''" placeholder="Chercher sur ce chantier" emptyText="Rien d'ouvert sur ce chantier." (picked)="same.set($event)" />
                  <div class="acts"><hydra-button kind="main" icon="ok" label="C'est celui-ci" [disabled]="!same()" [busy]="busy()" (press)="join()" /><hydra-button kind="quiet" label="Annuler" (press)="doing.set('')" /></div></section>
              }
              @case ('answer') { <app-voice-say ask="Votre réponse" label="Répondre" [busy]="busy()" (said)="say('answer', $event)" (left)="doing.set('')" /> }
              @case ('ask') { <app-voice-say ask="Votre question" label="Poser la question" [busy]="busy()" (said)="say('ask', $event)" (left)="doing.set('')" /> }
              @case ('correct') {
                <section class="todo"><h3>Corriger</h3>
                  @if (!d.links.length) {
                    <label for="voice-to">Chantier</label>
                    <select id="voice-to" class="hy-input" (change)="toSite.set($any($event.target).value)">@for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === toSite()">{{ s.label }}</option> }</select>
                  }
                  <label for="voice-kind">De quoi il s'agit</label>
                  <select id="voice-kind" class="hy-input" (change)="toKind.set($any($event.target).value || null)"><option value="">Pas encore dit</option>@for (k of kinds; track k.value) { <option [value]="k.value" [selected]="k.value === toKind()">{{ k.label }}</option> }</select>
                  <label class="box"><input type="checkbox" [checked]="toUrgent()" (change)="toUrgent.set($any($event.target).checked)" /> Urgent</label>
                  <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="run('Message corrigé', api.correct(d.row.id, { projectId: toSite(), kind: toKind(), urgent: toUrgent() }))" /><hydra-button kind="quiet" label="Annuler" (press)="doing.set('')" /></div></section>
              }
            }
          }
          @if (d.may.reopen) { <div class="back"><p class="hint">Terminé trop tôt, ou demande retirée ?</p><hydra-button kind="quiet" icon="redo" label="Rouvrir" [busy]="busy()" (press)="run('Message rouvert', api.reopen(d.row.id))" /></div> }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
          <hydra-history kind="SITE_MESSAGE" [id]="d.row.id" [mark]="d" />
        </div>
      } @else { <p role="status">Chargement…</p> }
    </hydra-panel>
    <app-need-ask [through]="through" (sent)="after()">
      @if (d(); as d) { <div class="again"><b>{{ d.row.sender }}</b>@if (d.row.sound; as s) { <app-voice-sound [message]="d.row.id" [part]="s" /> }@if (d.row.note) { <p class="words">{{ d.row.note }}</p> }</div> }
    </app-need-ask>
  `,
  styles: `
    .all, section, .talk, .talk > div { display: grid; gap: var(--hy-3); }
    .talk > div { gap: var(--hy-1); }
    h3, p { margin: 0; } h3 { font-size: var(--hy-text); }
    .where { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .talk { position: sticky; top: calc(-1 * var(--hy-4)); z-index: 2; max-height: 50dvh; overflow: auto; padding: var(--hy-3) 0; background: var(--hy-surface); }
    .ours { padding-left: var(--hy-5); }
    .words { padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ground); white-space: pre-line; overflow-wrap: anywhere; }
    .ours .words { background: var(--hy-info-soft); }
    img { display: block; max-width: 100%; max-height: 220px; border-radius: var(--hy-r); }
    ul { display: grid; gap: var(--hy-1); margin: 0; padding: 0; list-style: none; }
    li { display: flex; align-items: center; gap: var(--hy-2); } li span { flex: 1; min-width: 0; overflow-wrap: anywhere; } li small { display: block; }
    .todo { padding: var(--hy-3); border: 2px solid var(--hy-brand); border-radius: var(--hy-r-l); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .big { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); }
    .box { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); cursor: pointer; } .box input { width: 22px; height: 22px; }
    .chips { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .chips button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    .chips button[aria-checked=true] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .chips button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .again { display: grid; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-ground); } .again .words { padding: 0; }
    .back { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 480px) { .big { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class VoicePanelComponent {
  protected readonly api = inject(VoiceApi);
  private readonly tickets = inject(TicketService);
  private readonly msgs = inject(MessageService);
  private readonly actions = inject(MyActionsService);
  private readonly gone = inject(DestroyRef);
  private readonly form = viewChild.required(NeedAskComponent);
  readonly changed = output<void>();

  protected readonly ways = PARTS;
  protected readonly kinds = VOICE_KINDS;
  protected readonly at = dayHour;
  protected readonly open = signal(false);
  private readonly id = signal('');
  protected readonly d = signal<VoiceDetail | null>(null);
  protected readonly failed = signal('');
  protected readonly problem = signal('');
  protected readonly busy = signal(false);
  protected readonly doing = signal<Doing>('');
  /** « Ce message parle de plusieurs choses »: the first record does not end it. */
  protected readonly more = signal(false);
  /** The sound that starts alone, once, after the press on the line. */
  protected readonly auto = signal('');

  protected readonly sender = computed(() => this.d()?.row.sender ?? 'Message');
  protected readonly look = computed(() => VOICE_STATES[voiceState(this.d()!.row)]);
  protected readonly source = computed(() => VOICE_SOURCES[this.d()!.row.source]);
  /** I said it: the question is for me. */
  protected readonly own = computed(() => { const r = this.d()!.row; return r.source === 'SAID' && r.mine; });
  protected readonly asked = computed(() => this.d()?.row.state === 'ASKED');
  /** One blue button at a time: the answer that is waited for, or « C'est tout ». */
  protected readonly calm = computed(() => this.asked() || !!this.d()?.links.length);
  protected readonly isProblem = computed(() => ['PROBLEM', 'DANGER'].includes(this.d()?.row.kind ?? ''));

  protected readonly categories = signal<{ code: string; label: string }[]>([]);
  protected readonly category = signal('');
  protected readonly title = signal('');
  protected readonly blocking = signal(false);
  protected readonly known = signal<PickOption[]>([]);
  protected readonly same = signal<PickOption | null>(null);
  private readonly allSites = signal<VoiceChoice[]>([]);
  protected readonly sites = computed(() => { const r = this.d()!.row, all = this.allSites(); return all.some(s => s.id === r.projectId) ? all : [{ id: r.projectId, label: r.projectName }, ...all]; });
  protected readonly toSite = signal('');
  protected readonly toKind = signal<VoiceKind | null>(null);
  protected readonly toUrgent = signal(false);
  /** Of the next problem: a second press is the same problem. */
  private key = '';
  protected readonly through = (need: NewNeed): Observable<unknown> => this.api.need(this.id(), need, this.finish());

  /** play: the person pressed the line to hear it. From a link the sound waits for a press. */
  show(id: string, sites: VoiceChoice[] = [], play = false): void {
    this.id.set(id);
    this.allSites.set(sites);
    this.d.set(null); this.auto.set(''); this.more.set(false);
    this.open.set(true);
    this.load(play);
  }

  protected load(play = false): void {
    this.failed.set(''); this.problem.set('');
    this.api.one(this.id()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: d => { if (play && d.row.sound && d.row.state === 'OPEN') this.auto.set(d.row.sound); this.d.set(d); this.doing.set(''); this.key = crypto.randomUUID(); },
      error: e => this.failed.set(serverMessage(e, 'Impossible de lire ce message.')),
    });
  }

  protected file(p: VoicePart): string { return `/api/voices/${this.id()}/parts/${p.id}`; }
  protected word(l: VoiceLink): string { return l.kind === 'NEED' ? needLook(l.state).label : l.state; }

  /** Hearing it is taking it. Nothing is said when somebody else has it: the page says who. */
  protected heard(): void {
    const d = this.d();
    if (!d?.may.work || d.may.holder || d.heardAt || d.row.state !== 'OPEN') return;
    this.api.take(d.row.id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => this.quiet(), error: () => this.quiet() });
  }
  /** Reads it again without closing what is being written. */
  private quiet(): void {
    this.api.one(this.id()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: d => { if (d.row.id === this.id()) this.d.set(d); this.tell(); }, error: () => {} });
  }

  protected ask(): void {
    const r = this.d()!.row, kind = r.kind === 'MATERIAL' || r.kind === 'MACHINE' || r.kind === 'PEOPLE' ? r.kind : null;
    this.form().show([{ id: r.projectId, label: r.projectName }], r.projectId, { kind, urgent: r.urgent, partyId: r.partyId });
  }
  protected after(): void { this.load(); this.tell(); }

  protected openProblem(): void {
    this.category.set(''); this.title.set(''); this.blocking.set(this.d()!.row.urgent);
    this.doing.set('problem');
    if (!this.categories().length) this.tickets.catalog().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: c => this.categories.set(c.find(t => t.code === 'PROBLEME')?.categories ?? []), error: () => this.problem.set('Les types de problème ne se chargent pas. Réessayez.') });
  }
  protected makeProblem(): void {
    this.run('Problème créé', this.api.problem(this.id(), { id: this.key, category: this.category(), title: this.title().trim(), blocking: this.blocking() }, this.finish()));
  }

  protected openKnown(): void {
    this.same.set(null); this.known.set([]);
    this.doing.set('known');
    this.api.known(this.id()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: l => this.known.set(l.map((k: VoiceKnown) => ({ id: k.id, label: k.title, detail: k.kind === 'NEED' ? 'Demande' : 'Problème', icon: k.kind === 'NEED' ? 'todo' : 'problem' }))),
      error: e => this.problem.set(serverMessage(e, 'La liste ne se charge pas. Réessayez.')),
    });
  }
  protected join(): void { const s = this.same(); if (s) this.run('Message relié', this.api.join(this.id(), s.id, this.finish())); }

  protected openCorrect(): void {
    const r = this.d()!.row;
    this.toSite.set(r.projectId); this.toKind.set(r.kind); this.toUrgent.set(r.urgent);
    this.doing.set('correct');
  }
  protected say(act: 'ask' | 'answer' | 'reply', what: { text: string; files: File[] }): void {
    this.run(act === 'ask' ? 'Question posée' : act === 'answer' ? 'Réponse envoyée' : 'Réponse ajoutée', this.api.say(this.id(), act, what.text, what.files));
  }

  /** One thing and it is done; several, or already one made: « C'est tout » ends it. */
  private finish(): boolean { return !this.more() && !this.d()?.links.length; }
  private tell(): void { this.actions.changed.update(n => n + 1); this.changed.emit(); }

  protected run(said: string, call: Observable<unknown>): void {
    if (this.busy()) return;
    this.busy.set(true); this.problem.set('');
    call.pipe(tap(() => this.msgs.add({ severity: 'success', summary: said })), takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.after(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'a changé. Réessayez.')); },
    });
  }
}
