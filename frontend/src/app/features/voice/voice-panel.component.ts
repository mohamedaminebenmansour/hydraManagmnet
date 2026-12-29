import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, computed, inject, input, output, signal, viewChild, viewChildren } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, concat, last, tap } from 'rxjs';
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
import { VoiceHeardComponent } from './voice-heard.component';
import { VoicePrivateComponent } from './voice-private.component';
import { VoiceSayComponent } from './voice-say.component';
import { VoiceSoundComponent } from './voice-sound.component';
import { VoiceApi, VoiceDetail, VoiceHelp, VoiceKind, VoiceKnown, VoiceLink, VoicePart, VoiceRow, VoiceSame, VoiceSender, VoiceStart } from './voice.api';
import { nextToHear, toHear, voiceKey } from './voice-queue';
import { VOICE_KINDS, VOICE_SOURCES, VOICE_STATES, dayHour, voiceState } from './voice-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type Doing = '' | 'problem' | 'known' | 'answer' | 'ask' | 'reply' | 'correct' | 'give';
const CHAIN = 'hydra.ecouter.suivant';
const PARTS: Record<VoicePart['way'], string> = { IN: 'Dit', ASK: 'Question', ANSWER: 'Réponse' };

/**
 * T176: one message. The sound stays on top; under it, what this person can make of it, and nothing else. Hearing it takes it in hand,
 * so two persons never make two orders of the same voice. T185: finished, it opens the next one of the list; space plays, 1 to 4 are the four big buttons.
 */
@Component({
  selector: 'app-voice-panel',
  host: { '(document:keydown)': 'key($event)' },
  imports: [LoadingComponent, AlertComponent, ButtonComponent, ErrorComponent, HistoryComponent, IconComponent, NeedAskComponent, PanelComponent, PickComponent, ReasonButtonComponent, StatusComponent, VoiceHeardComponent, VoicePrivateComponent, VoiceSayComponent, VoiceSoundComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="sender()" [(open)]="open" [dirty]="doing() === 'problem' && title().length > 0">
      @if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
      @else if (d(); as d) {
        <div class="all" #all tabindex="-1">
          @if (last()) { <hydra-alert tone="ok" title="Plus rien à écouter." [text]="treated() > 1 ? treated() + ' messages traités.' : ''" /> }
          <p class="where"><hydra-status [tone]="look().tone" [label]="look().label" />@if (d.row.kind === 'DANGER') { <hydra-status tone="bad" label="Danger" /> } @else if (d.row.urgent) { <hydra-status tone="bad" label="Urgent" /> }<strong>{{ d.row.where }}</strong></p>
          <p class="hint">{{ d.row.projectName }} · {{ source() }}, dit le {{ at(d.row.saidAt) }}@if (d.row.saidHow === 'PERSON') { (heure écrite par {{ d.row.addedBy }}) }@else if (d.row.source !== 'SAID' && d.row.saidHow === 'PHONE') { (heure du partage) }@if (d.row.source !== 'SAID') { · ajouté par {{ d.row.addedBy }} le {{ at(d.row.receivedAt) }} }</p>
          @if (d.row.clock) { <p class="hint"><hydra-icon name="waiting" /> Heure du téléphone à vérifier : son horloge n'était pas à l'heure.</p> }
          @if (d.row.coming && d.row.sounds > 0) { <p class="hint"><hydra-icon name="waiting" /> Un autre fichier est encore sur le téléphone de {{ d.row.addedBy }}. Il arrivera seul.</p> }
          @if (d.given; as g) { @if (open_(d)) { <p class="gift"><hydra-icon name="person" /><span><strong>{{ g.mine ? 'Confié à vous' : 'Confié' }} par {{ g.by }}</strong>, {{ at(g.at) }}@if (g.word) {<br />« {{ g.word }} »}</span></p> } }

          <div class="talk">
            @for (p of d.parts; track p.id) {
              <div [class.ours]="p.way !== 'IN'">
                @if (d.parts.length > 1) { <small>{{ ways[p.way] }}{{ p.way === 'IN' ? '' : ' de ' + p.by }}, {{ at(p.at) }}</small> }
                @if (p.words) { <p class="words">{{ p.words }}</p> }
                @else if (p.type === 'photo') { <a [href]="file(p)" target="_blank" rel="noopener"><img [src]="file(p)" alt="Photo du message" loading="lazy" /></a> }
                @else {
                  @if (!p.hidden) { <app-voice-sound #said [message]="d.row.id" [part]="p.id" [auto]="p.id === auto()" (started)="heard()" /> }
                  <app-voice-private [message]="d.row.id" [part]="p" [listens]="d.may.listens" [gerant]="d.may.gerant" (changed)="load()" />
                }
              </div>
            }
          </div>

          @if (d.links.length) {
            <section><h3>Ce que c'est devenu</h3>
              <ul>@for (l of d.links; track l.id) { <li><hydra-icon [name]="l.kind === 'NEED' ? 'todo' : 'problem'" /><span><strong>{{ l.title }}</strong> <small>{{ wordOf(l) }}@if (l.known) { · déjà connu }</small></span>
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
                @if (maybe().length) {
                  <section class="same"><h3>Peut-être déjà demandé</h3>
                    <ul>@for (s of maybe(); track s.id) { <li><hydra-icon name="todo" /><span><strong>{{ s.title }}</strong> <small>{{ needWord(s) }}, demandé le {{ at(s.askedAt) }}</small></span>
                      <hydra-button label="C'est la même" [busy]="busy()" (press)="run('Message relié', api.join(d.row.id, s.id, finish()))" /></li> }</ul></section>
                }
                <section class="todo"><h3>{{ d.links.length ? 'Autre chose dans ce message ?' : 'Que faire de ce message ?' }}</h3>
                  <div class="acts big">
                    @if (d.may.need) { <hydra-button [kind]="calm() || isProblem() ? 'plain' : 'main'" icon="todo" label="Créer une demande" (press)="act(1)" /> }
                    @if (d.may.problem) { <hydra-button [kind]="!calm() && isProblem() ? 'main' : 'plain'" icon="problem" label="Créer un problème" (press)="act(2)" /> }
                    <hydra-button icon="send" label="Répondre" (press)="act(3)" />
                    <hydra-button icon="search" label="Déjà connu" (press)="act(4)" />
                  </div>
                  <p class="hint keys">Au clavier : espace pour écouter, 1 à 4 pour ces boutons.</p>
                  @if (d.links.length) { <div><hydra-button [kind]="asked() ? 'plain' : 'main'" icon="ok" label="C'est tout" [busy]="busy()" (press)="run('Message terminé', api.finish(d.row.id))" /></div> }
                  @else { <label class="box"><input type="checkbox" [checked]="more()" (change)="more.set($any($event.target).checked)" /> Ce message parle de plusieurs choses</label> }
                  <div class="acts">
                    @if (!asked()) { <hydra-button kind="quiet" icon="voice" label="Je n'ai pas compris" (press)="doing.set('ask')" /> }
                    @if (help()?.people?.length) { <hydra-button kind="quiet" icon="person" label="Confier à…" (press)="openGive()" /> }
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
                  <div class="acts"><hydra-button kind="main" icon="ok" label="Créer le problème" [disabled]="!category()" why="Choisissez la sorte de problème." [busy]="busy()" (press)="makeProblem()" /><hydra-button kind="quiet" label="Annuler" (press)="doing.set('')" /></div></section>
              }
              @case ('known') {
                <section class="todo"><h3>Quelle demande, quel problème ?</h3>
                  <hydra-pick inputId="voice-known" [options]="known()" [chosen]="same()?.label ?? ''" placeholder="Chercher sur ce chantier" emptyText="Rien d'ouvert sur ce chantier." (picked)="same.set($event)" />
                  <div class="acts"><hydra-button kind="main" icon="ok" label="C'est celui-ci" [disabled]="!same()" why="Choisissez une ligne." [busy]="busy()" (press)="join()" /><hydra-button kind="quiet" label="Annuler" (press)="doing.set('')" /></div></section>
              }
              @case ('answer') { <app-voice-say ask="Votre réponse" label="Répondre" [whatsapp]="byWhatsApp()" [busy]="busy()" (said)="say('answer', $event)" (left)="doing.set('')" /> }
              @case ('ask') { <app-voice-say ask="Votre question" label="Poser la question" [whatsapp]="byWhatsApp()" [busy]="busy()" (said)="say('ask', $event)" (left)="doing.set('')" /> }
              @case ('give') {
                <section class="todo"><h3>Confier à…</h3>
                  <label for="voice-give">Qui va s'en occuper ?</label>
                  <select id="voice-give" class="hy-input" (change)="toPerson.set($any($event.target).value)"><option value="">Choisir…</option>@for (p of help()?.people ?? []; track p.id) { <option [value]="p.id" [selected]="p.id === toPerson()">{{ p.name }}</option> }</select>
                  <label for="voice-word">Un mot <small>(facultatif, {{ d.row.sender }} peut le lire)</small></label>
                  <input id="voice-word" class="hy-input" maxlength="300" [value]="word()" (input)="word.set($any($event.target).value)" />
                  <div class="acts"><hydra-button kind="main" icon="ok" label="Confier" [disabled]="!toPerson()" why="Choisissez une personne." [busy]="busy()" (press)="run('Message confié', api.give(d.row.id, toPerson(), word().trim()))" /><hydra-button kind="quiet" label="Annuler" (press)="doing.set('')" /></div></section>
              }
              @case ('correct') {
                <section class="todo"><h3>Corriger</h3>
                  @if (!d.links.length) {
                    <label for="voice-to">Chantier</label>
                    <select id="voice-to" class="hy-input" (change)="toSite.set($any($event.target).value)">@for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === toSite()">{{ s.label }}</option> }</select>
                  }
                  @if (d.row.source !== 'SAID' && !d.links.length) {
                    <label for="voice-by">Qui a parlé</label>
                    <hydra-pick inputId="voice-by" [options]="speakers()" [chosen]="toWho()?.label ?? d.row.sender" placeholder="Choisir ou écrire un nom" addWord="Autre personne" (picked)="pickWho($event)" (add)="toWho.set({ kind: 'NAME', id: null, label: $event, projectId: null, projects: [], partyId: null, party: null })" />
                  }
                  <label for="voice-kind">De quoi il s'agit</label>
                  <select id="voice-kind" class="hy-input" (change)="toKind.set($any($event.target).value || null)"><option value="">Pas encore dit</option>@for (k of kinds; track k.value) { <option [value]="k.value" [selected]="k.value === toKind()">{{ k.label }}</option> }</select>
                  <label class="box"><input type="checkbox" [checked]="toUrgent()" (change)="toUrgent.set($any($event.target).checked)" /> Urgent</label>
                  <div class="acts"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="correct()" /><hydra-button kind="quiet" label="Annuler" (press)="doing.set('')" /></div></section>
              }
            }
          }
          @if (d.may.reopen) { <div class="back"><p class="hint">Terminé trop tôt, ou demande retirée ?</p><hydra-button kind="quiet" icon="redo" label="Rouvrir" [busy]="busy()" (press)="run('Message rouvert', api.reopen(d.row.id))" /></div> }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
          @if (left().length) { <label class="box chain"><input type="checkbox" [checked]="chain()" (change)="chained($any($event.target).checked)" /> Ouvrir le message suivant tout seul</label> }
          @if (d.may.gerant && d.row.sounds) { <app-voice-heard [message]="d.row.id" /> }
          <hydra-history kind="SITE_MESSAGE" [id]="d.row.id" [mark]="d" />
        </div>
      } @else { <hydra-loading shape="small" /> }
      @if (d() && (left().length || before().length)) {
        <div foot><div class="foot"><hydra-button icon="back" label="Précédent" [disabled]="!before().length" why="Aucun message avant." (press)="previous()" />
          <hydra-button icon="open" [label]="left().length ? 'Suivant (' + left().length + ')' : 'Suivant'" [disabled]="!left().length" why="Aucun message après." (press)="next()" /></div></div>
      }
    </hydra-panel>
    <app-need-ask [through]="through" (sent)="after()">
      @if (d(); as d) { <div class="again"><b>{{ d.row.sender }}</b>@if (d.row.sound; as s) { <app-voice-sound [message]="d.row.id" [part]="s" /> }@if (d.row.note) { <p class="words">{{ d.row.note }}</p> }</div> }
    </app-need-ask>
  `,
  styles: `
    .all:focus { outline: 0; }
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
    .gift { display: flex; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); overflow-wrap: anywhere; }
    .same { padding: var(--hy-3); border-radius: var(--hy-r-l); background: var(--hy-wait-soft); } .same li { flex-wrap: wrap; } .same li span { flex: 1 1 200px; }
    .foot { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--hy-2); }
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
    @media (hover: none) { .keys { display: none; } }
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
  private readonly injector = inject(Injector);
  private readonly all = viewChild<ElementRef<HTMLElement>>('all');
  private readonly sounds = viewChildren<unknown, VoiceSoundComponent>('said', { read: VoiceSoundComponent });
  /** The page behind, as it is now: the next message comes from it. */
  readonly list = input<VoiceRow[]>([]);
  /** The chantiers and the people who speak: read after the panel is open when it is opened by a link. */
  readonly start = input<VoiceStart | null>(null);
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
  protected readonly sites = computed(() => { const r = this.d()!.row, all = this.start()?.sites ?? []; return all.some(s => s.id === r.projectId) ? all : [{ id: r.projectId, label: r.projectName }, ...all]; });
  protected readonly toSite = signal('');
  protected readonly toKind = signal<VoiceKind | null>(null);
  protected readonly toUrgent = signal(false);
  protected readonly toWho = signal<VoiceSender | null>(null);
  protected readonly speakers = computed<PickOption[]>(() => (this.start()?.senders ?? []).map((s, i) => ({ id: String(i), label: s.label, icon: s.kind === 'PARTY' ? 'team' : 'person', detail: s.party ?? (s.kind === 'PARTY' ? 'Sous-traitant' : undefined) })));
  protected readonly toPerson = signal('');
  protected readonly word = signal('');
  /** What HYDRA knows of who speaks. Nothing is said when it cannot be read: everything can be done without it. */
  protected readonly help = signal<VoiceHelp | null>(null);
  protected readonly maybe = computed(() => { const made = new Set(this.d()?.links.map(l => l.id)); return (this.help()?.maybe ?? []).filter(s => !made.has(s.id)); });
  /** Who has no HYDRA is answered where he spoke. */
  protected readonly byWhatsApp = computed(() => this.d()!.row.source === 'SAID' ? null : { phone: this.help()?.phone ?? null });
  protected readonly before = signal<string[]>([]);
  protected readonly left = computed(() => toHear(this.list(), this.id()));
  protected readonly last = signal(false);
  protected readonly treated = signal(0);
  protected readonly chain = signal(localStorage.getItem(CHAIN) !== 'non');
  /** Of the next problem: a second press is the same problem. */
  private problemId = '';
  protected readonly through = (need: NewNeed): Observable<unknown> => this.api.need(this.id(), need, this.finish());

  /** play: the person pressed the line to hear it. From a link the sound waits for a press. */
  show(id: string, play = false): void {
    this.before.set([]); this.treated.set(0);
    this.turnTo(id, play);
    this.open.set(true);
  }
  /** T185 (EV-2): the next one opens and does not play alone, because playing it is taking it. */
  private turnTo(id: string, play = false): void {
    this.id.set(id);
    this.d.set(null); this.help.set(null); this.auto.set(''); this.more.set(false); this.last.set(false);
    this.load(play);
  }
  protected next(): void { const id = nextToHear(this.list(), this.id()); if (id) { this.before.update(b => [...b, this.id()]); this.turnTo(id); } }
  protected previous(): void { const b = this.before(), id = b.at(-1); if (id) { this.before.set(b.slice(0, -1)); this.turnTo(id); } }
  protected chained(on: boolean): void { this.chain.set(on); localStorage.setItem(CHAIN, on ? 'oui' : 'non'); }

  /** EV-3. Only while this panel is the page in front, and nothing is being written in it. */
  protected key(e: KeyboardEvent): void {
    const k = this.open() && document.querySelectorAll('dialog[open]').length < 2 ? voiceKey(e) : null, d = this.d();
    if (!k || !d) return;
    if (k === 'play') { e.preventDefault(); const all = this.sounds(); (all.find(s => s.playing()) ?? all.find(s => !s.ended()) ?? all[0])?.toggle(); return; }
    if (this.doing() || !d.may.work || d.may.holder || k === 1 && !d.may.need || k === 2 && !d.may.problem) return;
    e.preventDefault();
    this.act(k);
  }
  /** The four big buttons, in their order. */
  protected act(n: 1 | 2 | 3 | 4): void { if (n === 1) this.ask(); else if (n === 2) this.openProblem(); else if (n === 3) this.doing.set('answer'); else this.openKnown(); }

  protected load(play = false): void {
    this.failed.set(''); this.problem.set('');
    const id = this.id();
    this.api.one(this.id()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: d => { if (play && d.row.sound && d.row.state === 'OPEN') this.auto.set(d.row.sound); this.read(d); },
      error: e => this.failed.set(serverMessage(e, 'Impossible de lire ce message.')),
    });
  }

  private read(d: VoiceDetail): void {
    if (d.row.id !== this.id()) return;                       // « Suivant » was pressed while it was being read
    this.d.set(d); this.doing.set(''); this.problemId = crypto.randomUUID();
    // The keyboard is in the message, not on « Fermer »: the space bar must play, never close.
    afterNextRender(() => { if (!document.activeElement?.closest('input, textarea, select')) this.all()?.nativeElement.focus({ preventScroll: true }); }, { injector: this.injector });
    if (d.may.work && !d.may.holder) this.api.help(d.row.id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: h => { if (d.row.id === this.id()) this.help.set(h); }, error: () => {} });
  }

  protected file(p: VoicePart): string { return `/api/voices/${this.id()}/parts/${p.id}`; }
  protected open_(d: VoiceDetail): boolean { return d.row.state === 'OPEN' || d.row.state === 'ASKED'; }
  protected needWord(s: VoiceSame): string { return needLook(s.state).label; }
  protected wordOf(l: VoiceLink): string { return l.kind === 'NEED' ? needLook(l.state).label : l.state; }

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
    this.form().show([{ id: r.projectId, label: r.projectName }], r.projectId, { kind, urgent: r.urgent, partyId: r.partyId, before: this.help()?.asked });
  }
  /** Read again after an act. Nothing left to do in it: the next one opens (EV-1); it was the last: it says so and stays. */
  protected after(): void {
    const id = this.id(), was = this.d()?.may.work && !this.d()?.may.holder;
    this.tell();
    this.api.one(id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: d => {
        const over = !!was && (!d.may.work || !!d.may.holder || d.row.state === 'ASKED');
        if (over) this.treated.update(n => n + 1);
        if (over && this.chain() && this.id() === id && nextToHear(this.list(), id)) { this.next(); return; }
        this.read(d);
        if (over && this.id() === id && !nextToHear(this.list(), id)) this.last.set(true);
      },
      error: () => { if (this.id() === id) this.load(); },
    });
  }

  protected openProblem(): void {
    this.category.set(''); this.title.set(''); this.blocking.set(this.d()!.row.urgent);
    this.doing.set('problem');
    if (!this.categories().length) this.tickets.catalog().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: c => this.categories.set(c.find(t => t.code === 'PROBLEME')?.categories ?? []), error: () => this.problem.set('Les types de problème ne se chargent pas. Réessayez.') });
  }
  protected makeProblem(): void {
    this.run('Problème créé', this.api.problem(this.id(), { id: this.problemId, category: this.category(), title: this.title().trim(), blocking: this.blocking() }, this.finish()));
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
    this.toWho.set(null);
    this.toSite.set(r.projectId); this.toKind.set(r.kind); this.toUrgent.set(r.urgent);
    this.doing.set('correct');
  }
  protected pickWho(o: PickOption | null): void { this.toWho.set(o ? this.start()!.senders[Number(o.id)] : null); }
  protected correct(): void {
    const w = this.toWho();
    this.run('Message corrigé', this.api.correct(this.id(), { projectId: this.toSite(), kind: this.toKind(), urgent: this.toUrgent(),
      who: w && { senderId: w.kind === 'USER' ? w.id : null, partyId: w.kind === 'PARTY' ? w.id : w.partyId, senderName: w.kind === 'NAME' ? w.label : null } }));
  }
  protected openGive(): void { this.toPerson.set(''); this.word.set(''); this.doing.set('give'); }
  protected say(act: 'ask' | 'answer' | 'reply', what: { text: string; files: File[]; phone?: string }): void {
    const said = this.api.say(this.id(), act, what.text, what.files);
    this.run(act === 'ask' ? 'Question posée' : act === 'answer' ? 'Réponse gardée' : 'Réponse ajoutée', what.phone === undefined ? said : concat(this.api.phone(this.id(), what.phone), said).pipe(last()));
  }

  /** One thing and it is done; several, or already one made: « C'est tout » ends it. */
  protected finish(): boolean { return !this.more() && !this.d()?.links.length; }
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
