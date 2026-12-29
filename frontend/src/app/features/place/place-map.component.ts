import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, linkedSignal, output, signal, viewChild } from '@angular/core';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { TicketVoiceComponent } from '@app/shared/ticket-voice.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';
import { LAYERS, Layer, counts, firstLayers, furthest, keepLayers, markersOf, rockTracks, tracksOf } from './map-layers';
import { Place, alongLine } from './mercator';
import { SiteMapComponent } from './site-map.component';
import { PlaceApi, PlacePage, RockPiece, Special, Spot } from './place.api';
import { count, readSpot, ticketTone } from './place-words';
import { heardSay } from './problem-words';
import { ProblemFormComponent } from './problem-form.component';
import { ROCK, rockStory, rockTotals } from './rock-words';
import { SpecialFormComponent } from './special-form.component';
import { StoryComponent } from './story.component';

/** T250, T251 (docs/modules/place/README.md): what was seen, where, and a message left on the place it is about. */
@Component({
  selector: 'app-place-map',
  imports: [ButtonComponent, DatePipe, EmptyComponent, FieldComponent, PanelComponent, ProblemFormComponent, SiteMapComponent, SpecialFormComponent, StatusComponent, StoryComponent, TicketVoiceComponent, VoiceRecorderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (start() || page().photos.length || page().spots?.length || drawn()) {
      <div class="layers" role="group" aria-label="Montrer sur la carte">
        @for (l of layers(); track l.key) { <button type="button" [attr.aria-pressed]="open().includes(l.key)" [class.on]="open().includes(l.key)" (click)="flip(l.key)">{{ l.label }} <b>{{ l.n }}</b></button> }
        @if (open().includes('work') && steps().length) { <label>Étape <select #e class="hy-input" (change)="step.set(e.value)"><option value="">La plus avancée</option>@for (s of steps(); track s) { <option [value]="s" [selected]="s === step()">{{ s }}</option> }</select></label> }
        <label>Depuis <select #d class="hy-input" (change)="days.set(+d.value)">@for (x of ages; track x.n) { <option [value]="x.n" [selected]="x.n === days()">{{ x.say }}</option> }</select></label>
      </div>
      @if (page().mayMessage) {
        <div class="bar">@if (aiming()) { <strong role="status">Touchez l'endroit sur la carte.</strong><hydra-button kind="quiet" icon="close" label="Annuler" (press)="aiming.set(false)" /> }
          @else { <hydra-button kind="main" icon="problem" label="Laisser un message ici" (press)="aiming.set(true)" /> }</div>
      }
      <app-site-map [markers]="markers()" [tracks]="tracks()" [start]="start()" [background]="page().setting.background" [chosen]="chosen()" [aiming]="aiming()" [aimed]="spot()" (pick)="pick($event)" (touched)="aim($event)" (several)="together.set($event)" (ground)="touch($event)" />
      @if (list().length) { <section class="card" aria-label="Au même endroit"><h2>Au même endroit</h2><ul>@for (m of list(); track m.id) { <li><button type="button" (click)="together.set([]); pick(m.id)">{{ m.say }}</button></li> }</ul></section> }
      <p class="key"><span><i class="new"></i> photo récente (2 jours)</span><span><i class="week"></i> de la semaine</span><span><i class="old"></i> plus ancienne</span><span><i class="bad"></i> problème</span><span><i class="info"></i> message</span><span><i class="wait"></i> à préparer</span>@if (drawn()) { <span><i class="hole"></i> trou laissé</span><span>Touchez la ligne : son histoire s'ouvre.</span> }
        @if (open().includes('rock')) { @for (t of rockKey(); track t.state) { <span><i [class]="t.look"></i> rocher {{ t.label.toLowerCase() }} {{ t.metres }} m</span> } }</p>
      @if (photo(); as p) { <section class="card shown" aria-label="Photo choisie"><a [href]="p.url" target="_blank" rel="noopener"><img [src]="p.url" [alt]="p.title || 'Photo du chantier'" /></a>
        <div><b>{{ p.title || 'Photo du chantier' }}</b><small>{{ p.who }}</small><small>{{ p.proof }}</small><hydra-button icon="document" label="Ouvrir la saisie" [link]="'/terrain/' + p.entryId" /></div></section> }
      @if (message(); as m) { <section class="card shown" aria-label="Message choisi">@if (m.photo; as url) { <a [href]="url" target="_blank" rel="noopener"><img [src]="url" [alt]="'Photo : ' + m.title" /></a> }<div class="said"><b><bdi>{{ m.title }}</bdi></b><small>{{ m.at | date: 'dd/MM/yyyy, HH:mm' }}{{ m.forWhom ? ', pour ' + m.forWhom : '' }}</small>
        @if (m.voice; as v) { <app-ticket-voice [ticketId]="m.ticketId" [erased]="v.erased" /><small>{{ heardBy(v) }}</small> }
        <hydra-button icon="open" label="Ouvrir" [link]="'/tickets/' + m.ticketId" /></div></section> }
      @if (rock(); as r) { <section class="card shown" aria-label="Rocher choisi">@if (r.photos[0]; as x) { <a [href]="x.url" target="_blank" rel="noopener"><img [src]="x.url" alt="Photo du rocher" /></a> }<div><b>Rocher, {{ r.metres }} m</b><hydra-status [tone]="state(r).tone" [label]="state(r).label" /><small><bdi>{{ r.line }}</bdi>, {{ r.where }}</small>@for (s of rockTold(r); track s) { <small>{{ s }}</small> }
        <hydra-button icon="open" label="Tout le rocher" link="/avancement" [params]="{ chantier: page().projectId!, vue: 'rocher' }" /></div></section> }
      @if (special(); as s) { <section class="card shown" aria-label="Endroit choisi"><div><b>{{ s.kind }}</b><small>{{ s.where }} · {{ s.ready }} sur {{ s.needs.length }} prêt</small><hydra-button icon="history" label="Son histoire" (press)="history(s)" /></div></section> }
    } @else { <hydra-empty icon="map" [text]="page().mayPlan ? 'Dites où est le chantier : la carte s\\'ouvre au bon endroit.' : 'Pas encore de position. Les photos prises avec l\\'application du téléphone apparaissent ici.'" /> }
    @if (!page().position && page().proposed && page().mayPlan) { <p class="tip">La carte s'ouvre sur la dernière photo. <hydra-button icon="ok" label="C'est bien le chantier" [busy]="busy()" (press)="place(page().proposed!)" /></p> }
    @if (page().unplaced) { <p class="muted">{{ hidden() }} : le téléphone n'a pas donné de position. Elles restent dans les saisies.</p> }
    @if (spots().length) {
      <section class="card" aria-label="Ouverts sur la carte"><h2>Problèmes et messages ouverts</h2><ul>@for (m of spots(); track m.ticketId) {
        <li><button type="button" (click)="chosen.set(m.ticketId)"><b><bdi>{{ m.title }}</bdi></b><small>{{ m.at | date: 'dd/MM' }}{{ m.forWhom ? ', pour ' + m.forWhom : ', pour personne encore' }}{{ m.voice ? (m.voice.heard.length ? ' · voix écoutée' : ' · voix pas encore écoutée') : '' }}</small></button>
          <hydra-status [tone]="tone(m)" [label]="m.open ? 'Ouvert' : 'Réglé'" /><hydra-button label="Ouvrir" icon="open" [link]="'/tickets/' + m.ticketId" /></li> }</ul></section>
    }
    <div class="bar">
      @if (page().mayPlan) { <hydra-button icon="here" [label]="page().position ? 'Changer la position du chantier' : 'Dire où est le chantier'" (press)="typing.set(true)" /> }
      @if (page().setting.canSwitch) { <hydra-button kind="quiet" icon="map" [label]="page().setting.background ? 'Enlever les rues' : 'Montrer les rues'" (press)="streets()" /> }
    </div>

    <app-problem-form [page]="page()" (saved)="changed.emit()" /><app-special-form [page]="page()" (saved)="changed.emit()" /><app-place-story (problem)="form().show($event)" (special)="plan().show($event)" />
    <hydra-panel title="Où est le chantier ?" [(open)]="typing" kind="window">
      <hydra-field label="Latitude et longitude" for="pm-spot" help="Sur la carte de votre téléphone, appuyez longtemps sur l'endroit puis copiez les deux nombres." [error]="wrong()"><input #i id="pm-spot" class="hy-input" autocomplete="off" placeholder="36.8065, 10.1815" (keydown.enter)="type(i.value)" /></hydra-field>
      <hydra-button foot label="Annuler" (press)="typing.set(false)" /><hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="type(i.value)" />
    </hydra-panel>
    <hydra-panel title="Message sur la carte" [(open)]="writing" [dirty]="!!words() || !!voice()">
      <div class="form">
        <div role="radiogroup" aria-label="Quoi" class="two"><button type="button" role="radio" [attr.aria-checked]="problem()" [class.on]="problem()" (click)="problem.set(true)">Un problème</button><button type="button" role="radio" [attr.aria-checked]="!problem()" [class.on]="!problem()" (click)="problem.set(false)">À faire ou à répondre</button></div>
        @if (writing()) { <app-voice-recorder (recorded)="voice.set($event)" (recording)="speaking.set($event)" /> }
        <hydra-field [label]="voice() ? 'Quelques mots avec la voix' : 'Ou écrivez le message'" for="pm-text" [optional]="!!voice()"><textarea #t id="pm-text" class="hy-input" rows="4" maxlength="1000" placeholder="Ex. : reprendre la clôture ici avant demain" [value]="words()" (input)="words.set(t.value)"></textarea></hydra-field>
        <hydra-field label="Pour qui" for="pm-who" help="Seulement les personnes qui voient ce chantier."><select #w id="pm-who" class="hy-input" (change)="who.set(w.value)"><option value="">Le bureau choisira</option>@for (r of page().readers ?? []; track r.id) { <option [value]="r.id" [selected]="r.id === who()">{{ r.name }}</option> }</select></hydra-field>
        <label class="check"><input #u type="checkbox" [checked]="urgent()" (change)="urgent.set(u.checked)" /> C'est urgent</label>
      </div>
      <hydra-button foot kind="main" icon="send" label="Envoyer" [busy]="busy()" [disabled]="speaking() || (voice() ? !!words().trim() && words().trim().length < 3 : words().trim().length < 3)" [why]="speaking() ? 'Arrêtez le micro pour envoyer.' : 'Dites ou écrivez votre message.'" (press)="send()" />
    </hydra-panel>
  `,
  styleUrls: ['./rock.scss'],
  styles: `
    :host { display: grid; gap: var(--hy-3); grid-template-columns: minmax(0, 1fr); }
    .bar, .key, .tip { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); }
    p { margin: 0; } .key, .muted, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .key span { display: inline-flex; align-items: center; gap: var(--hy-1); } .key i { width: 14px; height: 14px; border: 2px solid var(--hy-brand); border-radius: 50%; }
    .new { background: var(--hy-brand); } .key .old { border-color: var(--hy-field-line); } .key .bad { border-color: var(--hy-bad); border-radius: 3px; background: var(--hy-bad); } .key .info { border-color: var(--hy-info); border-radius: 3px; background: var(--hy-info); }
    .key .wait { border-color: var(--hy-wait); border-radius: 3px; background: var(--hy-wait); } .key .hole { border: 2px dashed var(--hy-wait); border-radius: 3px; }
    .layers { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .layers button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink-2); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; } .layers .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .layers label { display: flex; align-items: center; gap: var(--hy-2); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .tip { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .shown { display: flex; flex-wrap: wrap; gap: var(--hy-4); padding: var(--hy-3); } .shown img { display: block; max-width: 260px; max-height: 200px; border-radius: var(--hy-r); } .shown div { display: grid; align-content: start; justify-items: start; gap: var(--hy-2); }
    .shown .said { flex: 1 1 260px; justify-items: stretch; } .said hydra-button { justify-self: start; }
    h2 { margin: 0; padding: var(--hy-3) var(--hy-4); font-size: var(--hy-text-l); }
    ul { margin: 0; padding: 0; list-style: none; } li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding: var(--hy-1) var(--hy-4); border-top: 1px solid var(--hy-line); }
    li button { flex: 1 1 200px; min-height: var(--hy-touch); padding: var(--hy-1) 0; border: 0; background: none; color: var(--hy-ink); font: 400 var(--hy-text)/1.3 var(--hy-font); text-align: left; cursor: pointer; } small { display: block; }
    .form { display: grid; gap: var(--hy-4); } .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-2); }
    .two button { min-height: 56px; border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; } .two .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .check { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); font-weight: 600; } .check input { width: 22px; height: 22px; }
  `,
})
export class PlaceMapComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly changed = output<void>();
  protected readonly chosen = linkedSignal({ source: () => this.page().projectId, computation: () => '' });
  protected readonly aiming = signal(false);
  protected readonly spot = signal<Spot | null>(null);
  protected readonly typing = signal(false);
  protected readonly wrong = signal('');
  protected readonly writing = signal(false);
  protected readonly words = signal('');
  protected readonly who = signal('');
  protected readonly problem = signal(true);
  protected readonly urgent = signal(false);
  protected readonly busy = signal(false);
  protected readonly tone = ticketTone;
  protected readonly heardBy = heardSay;
  /** Base64, from the recorder. */
  protected readonly voice = signal<string | null>(null);
  protected readonly speaking = signal(false);
  private id = '';
  protected readonly message = computed(() => (this.page().spots ?? []).find(m => m.ticketId === this.chosen()));
  protected readonly start = computed(() => this.page().position ?? this.page().proposed);
  protected readonly photo = computed(() => this.page().photos.find(p => p.entryId === this.chosen()));
  protected readonly hidden = computed(() => `${count(this.page().unplaced, 'photo n\'est pas', 'photos ne sont pas')} sur la carte`);
  /** CA2: the layers, kept on this device; how old a photo or a solved problem may be. */
  protected readonly open = linkedSignal<string | null, Layer[]>({ source: () => this.page().projectId, computation: (_, had) => had?.value ?? firstLayers(this.page()) });
  protected readonly step = signal('');
  protected readonly days = signal(31);
  protected readonly ages = [{ n: 2, say: '2 jours' }, { n: 7, say: '7 jours' }, { n: 31, say: '31 jours' }];
  protected readonly together = signal<string[]>([]);
  protected readonly form = viewChild.required(ProblemFormComponent);
  protected readonly plan = viewChild.required(SpecialFormComponent);
  protected readonly story = viewChild.required(StoryComponent);
  protected readonly layers = computed(() => { const n = counts(this.page()); return LAYERS.map(l => ({ ...l, n: n[l.key] ?? 0 })).filter(l => l.n); });
  protected readonly steps = computed(() => [...new Set(this.page().lines.flatMap(l => l.steps.map(s => s.label)))]);
  protected readonly drawn = computed(() => this.page().lines.some(l => tracksOf(l, '').length));
  protected readonly rock = computed(() => (this.page().rockPieces ?? []).find(r => r.id === this.chosen()));
  protected readonly rockKey = computed(() => rockTotals(this.page()));
  protected readonly rockTold = rockStory;
  protected readonly state = (r: RockPiece) => ROCK[r.state];
  protected readonly special = computed(() => this.page().specials.find(s => s.id === this.chosen()));
  /** What is solved is in « Problèmes »: under the map, only what still waits. */
  protected readonly spots = computed(() => (this.page().spots ?? []).filter(m => m.open || m.ticketId === this.chosen()));
  protected readonly list = computed(() => this.markers().filter(m => this.together().includes(m.id)));
  /** The line stays drawn under the rock, even when the progress is closed. */
  protected readonly tracks = computed(() => {
    const work = this.open().includes('work'), rock = this.open().includes('rock') ? rockTracks(this.page()) : [];
    return [...(work ? this.page().lines.flatMap(l => tracksOf(l, this.step())) : rock.length ? this.page().lines.flatMap(l => tracksOf(l, '').slice(0, 1)) : []), ...rock];
  });
  protected readonly markers = computed(() => markersOf(this.page(), this.open(), this.days()));

  protected flip(l: Layer): void { this.open.update(o => o.includes(l) ? o.filter(x => x !== l) : [...o, l]); keepLayers(this.open()); }
  protected history(s: Special): void { const line = this.page().lines.find(l => l.id === s.lineId); if (line) this.story().show(this.page(), { line, from: s.from!, to: s.to! }); }
  /** CA5: a touch near a line opens the part, the hole or the metres under the finger. */
  protected touch(e: { at: Place; reach: number }): void {
    if (!this.open().includes('work')) return;
    const best = this.page().lines.map(l => ({ l, hit: alongLine(l.points, e.at) })).filter(x => x.hit && x.hit.away <= e.reach).sort((a, b) => a.hit!.away - b.hit!.away)[0];
    if (!best) return;
    const { l, hit } = best, s = l.steps.find(x => x.label === this.step()) ?? furthest(l), around = Math.max(5, e.reach);
    const on = [...s?.holes ?? [], ...[...s?.parts ?? []].sort((a, b) => a.to - a.from - b.to + b.from)].find(p => hit!.pk >= p.from && hit!.pk <= p.to);
    this.story().show(this.page(), { line: l, from: Math.max(l.from, on?.from ?? hit!.pk - around), to: Math.min(l.to, on?.to ?? hit!.pk + around) });
  }
  protected pick(id: string): void { this.chosen.set(this.chosen() === id ? '' : id); }
  protected aim(p: Spot): void { this.spot.set({ lat: round(p.lat), lng: round(p.lng) }); this.aiming.set(false); this.id = crypto.randomUUID(); this.voice.set(null); this.speaking.set(false); this.words.set(''); this.who.set(''); this.urgent.set(false); this.writing.set(true); }
  protected type(text: string): void { const s = readSpot(text); this.wrong.set(s ? '' : 'Deux nombres : la latitude puis la longitude, comme 36.8065, 10.1815.'); if (s) this.place(s); }
  protected place(s: Spot): void { this.run(this.api.place(this.page().projectId!, { lat: round(s.lat), lng: round(s.lng) }), 'Position enregistrée', () => this.typing.set(false)); }
  protected send(): void {
    this.run(this.api.message({ ...this.spot()!, id: this.id, projectId: this.page().projectId!, text: this.words().trim() || null, voice: this.voice(), assignedToId: this.who() || null, problem: this.problem(), urgent: this.urgent() }), 'Message laissé sur la carte', () => { this.writing.set(false); this.spot.set(null); });
  }
  protected async streets(): Promise<void> {
    const on = !this.page().setting.background;
    if (on && !await this.asker.ask({ title: 'Montrer les rues ?', text: 'Les rues viennent d\'OpenStreetMap, un service gratuit hors de HYDRA. Il verra quelle zone de la carte est regardée, jamais vos photos ni vos noms. Ce choix vaut pour toute l\'entreprise.', yes: 'Oui, montrer les rues' })) return;
    this.run(this.api.settings({ background: on }), on ? 'Les rues sont affichées' : 'Les rues ne sont plus affichées', () => undefined);
  }
  private run(act: import('rxjs').Observable<unknown>, said: string, after: () => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    act.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); after(); this.msgs.add({ severity: 'success', summary: said }); this.changed.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}

const round = (d: number) => Math.round(d * 1e6) / 1e6;
