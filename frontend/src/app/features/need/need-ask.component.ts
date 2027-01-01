import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, Subject, Subscription, catchError, debounceTime, of, switchMap } from 'rxjs';
import { Choice } from '@app/core/models/site-entry.model';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PictureComponent } from '@app/shared/ui/picture.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';
import { NeedAnswer, NeedApi, NeedBefore, NeedChoice, NeedKind, NeedStart, NewNeed } from './need.api';
import { NEED_KINDS } from './need-words';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

const NOTHING: NeedStart = { items: [], machines: [], trades: [], articles: [], teams: [], boxes: [] };

/**
 * T164 (DM2) « J'ai besoin de… »: five drawings, then what and how much, or a photo or the voice for who does not write. The rest is folded. What HYDRA already
 * knows is said while the form is open. Who decides is found by the server: the form never asks « à qui ? ».
 */
@Component({
  selector: 'app-need-ask',
  imports: [ArabicComponent, ButtonComponent, DateInputComponent, FieldComponent, IconComponent, MoneyInputComponent, PanelComponent, PhotosComponent, PickComponent, PictureComponent, VoiceRecorderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="through() ? 'Créer la demande' : 'J\\'ai besoin de…'" [(open)]="open" [dirty]="dirty() || recording()">
      <div class="form" (input)="dirty.set(true)">
        <ng-content />
        <div class="kinds" role="radiogroup" aria-label="De quoi avez-vous besoin ?">
          @for (k of kinds(); track k.value) {
            <button type="button" role="radio" [attr.aria-checked]="kind() === k.value" (click)="choose(k.value)"><hydra-picture [name]="k.picture" /><span>{{ k.label }}<hydra-ar [of]="k.label" /></span></button>
          }
        </div>
        @if (sites().length !== 1) {
          <hydra-field label="Chantier" for="need-site">
            <select id="need-site" class="hy-input" (change)="toSite($any($event.target).value)">
              @if (!site()) { <option value="">Choisir…</option> }
              @for (p of sites(); track p.id) { <option [value]="p.id" [selected]="p.id === site()">{{ p.label }}</option> }
            </select>
          </hydra-field>
        }
        @if (noSite()) { <p class="hint"><hydra-icon name="info" /> Vous n'êtes sur aucun chantier où vous pouvez écrire. Demandez au bureau de vous ajouter.</p> }
        @if (before().length && read()) {
          <div class="before" role="group" aria-label="Déjà demandé par cette personne"><small>Déjà demandé par cette personne</small>
            @for (b of before(); track b.what) { <button type="button" (click)="same(b)">{{ b.what }}@if (b.quantity) { <small>la dernière fois {{ count(b.quantity) }} {{ b.unit }}</small> }</button> }</div>
        }
        @if (kind() && site()) {
          @if (kind() === 'MONEY') {
            @if (start().boxes.length) {
              @if (start().boxes.length > 1) {
                <hydra-field label="Pour quelle caisse ?" for="need-box">
                  <select id="need-box" class="hy-input" (change)="box.set($any($event.target).value)">@for (b of start().boxes; track b.id) { <option [value]="b.id" [selected]="b.id === box()">{{ b.label }}</option> }</select>
                </hydra-field>
              }
              <hydra-field label="Combien ?" for="need-amount"><hydra-money-input inputId="need-amount" [big]="true" [(value)]="amount" /></hydra-field>
              <hydra-field label="Pour quoi ?" for="need-why"><input id="need-why" class="hy-input" maxlength="300" autocomplete="off" placeholder="Gasoil, transport…" [value]="what()" (input)="what.set($any($event.target).value)" /></hydra-field>
            } @else if (read()) { <p class="hint"><hydra-icon name="info" /> Vous ne tenez pas de caisse. L'argent se demande par la personne qui tient la caisse du chantier.</p> }
          } @else {
            <hydra-field [label]="asks()" for="need-what">
              @if (list().length) {
                <hydra-pick inputId="need-what" [options]="options()" [chosen]="what()" placeholder="Choisir ou écrire" addWord="Écrire" (picked)="pick($event)" (add)="write($event)" />
              } @else { <input id="need-what" class="hy-input" maxlength="200" autocomplete="off" [value]="what()" (input)="write($any($event.target).value)" /> }
            </hydra-field>
            @if (kind() !== 'OTHER') {
              <hydra-field [label]="kind() === 'MATERIAL' ? 'Combien ?' : 'Combien ? (1 si rien n\\'est écrit)'" for="need-count">
                <span class="count"><input id="need-count" class="hy-input" inputmode="decimal" autocomplete="off" placeholder="0" [value]="quantity()" (input)="many($any($event.target).value)" />
                  @if (kind() === 'MATERIAL') { @if (chosen()) { <b>{{ unit() }}</b> } @else { <input class="hy-input" aria-label="Unité" maxlength="20" placeholder="u, ml, m3…" [value]="unit()" (input)="unit.set($any($event.target).value)" /> } }</span>
              </hydra-field>
            }
            @if (answers().length) {
              <ul class="said" aria-label="Ce que HYDRA sait déjà" aria-live="polite">
                @for (a of answers(); track a.text) { <li [class.look]="a.tone === 'look'"><hydra-icon [name]="a.tone === 'look' ? 'late' : 'info'" /> {{ a.text }}</li> }
              </ul>
            }
            @if (open() && !through()) {
              <hydra-photos label="Photo" hint="si c'est plus simple" [(files)]="files" />
              <app-voice-recorder (recorded)="voice.set($event); dirty.set(true)" (recording)="recording.set($event)" />
            }
            <label class="urgent"><input type="checkbox" [checked]="urgent()" (change)="urgent.set($any($event.target).checked); dirty.set(true)" /> <strong>Urgent</strong> <span>le chantier est arrêté ou va s'arrêter</span></label>
            <details>
              <summary>Dire plus <small>(jour, travail, sous-traitant)</small></summary>
              <div class="form">
                <hydra-field label="Pour quel jour ?" for="need-day" [optional]="true"><hydra-date-input inputId="need-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
                @if (start().articles.length) {
                  <hydra-field label="Pour quel travail ?" for="need-article" [optional]="true">
                    <hydra-pick inputId="need-article" [options]="start().articles" [chosen]="article()?.label ?? ''" placeholder="Article du bordereau" (picked)="article.set($event)" /></hydra-field>
                }
                @if (start().teams.length) {
                  <hydra-field label="C'est pour un sous-traitant ?" for="need-team" [optional]="true">
                    <select id="need-team" class="hy-input" (change)="forTeam($any($event.target).value)"><option value="">Non, pour nous</option>
                      @for (t of start().teams; track t.id) { <option [value]="t.id" [selected]="t.id === team()">{{ t.label }}</option> }</select></hydra-field>
                }
                <hydra-field label="Note" for="need-note" [optional]="true"><textarea id="need-note" class="hy-input" rows="2" maxlength="500" [value]="note()" (input)="note.set($any($event.target).value)"></textarea></hydra-field>
              </div>
            </details>
          }
        }
        @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
      </div>
      <hydra-button foot kind="main" [icon]="through() ? 'ok' : 'send'" [label]="through() ? 'Créer la demande' : 'Envoyer la demande'" [busy]="busy()" [disabled]="!kind() || recording()" [why]="recording() ? 'Arrêtez d\\'abord l\\'enregistrement.' : 'Choisissez ce qu\\'il vous faut.'" (press)="send()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .kinds { display: grid; grid-template-columns: repeat(auto-fit, minmax(92px, 1fr)); gap: var(--hy-2); }
    .kinds button { display: grid; justify-items: center; gap: var(--hy-1); padding: var(--hy-3) var(--hy-1); border: 2px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface);
      color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    .kinds button[aria-checked=true] { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    .kinds button:focus-visible, .before button:focus-visible, summary:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .before { display: flex; flex-wrap: wrap; gap: var(--hy-2); } .before > small { flex: 1 1 100%; }
    .before button { display: grid; align-content: center; min-height: var(--hy-touch); padding: var(--hy-1) var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink);
      font: 600 var(--hy-text)/1.3 var(--hy-font); text-align: left; cursor: pointer; }
    .count { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr); align-items: center; gap: var(--hy-2); }
    .said { display: grid; gap: var(--hy-2); margin: 0; padding: var(--hy-3); list-style: none; border-radius: var(--hy-r); background: var(--hy-info-soft); color: var(--hy-info); font-weight: 600; }
    .said .look { color: var(--hy-wait); }
    .urgent { display: flex; flex-wrap: wrap; align-items: center; gap: 0 var(--hy-2); min-height: var(--hy-touch); cursor: pointer; }
    .urgent input { width: 22px; height: 22px; }
    .urgent span, .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    summary { min-height: var(--hy-touch); align-content: center; color: var(--hy-brand); font-weight: 600; cursor: pointer; }
    p { margin: 0; }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class NeedAskComponent {
  private readonly api = inject(NeedApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly sent = output<void>();
  /** T176: another page sends it, with the message it was heard in (shown above the form). No photo, no voice and no money then. */
  readonly through = input<((need: NewNeed) => Observable<unknown>) | null>(null);

  protected readonly kinds = computed(() => this.through() ? NEED_KINDS.filter(k => k.value !== 'MONEY') : NEED_KINDS);
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly recording = signal(false);
  protected readonly problem = signal('');
  protected readonly sites = signal<Choice[]>([]);
  protected readonly noSite = signal(false);
  protected readonly start = signal<NeedStart>(NOTHING);
  protected readonly read = signal(false);
  protected readonly answers = signal<NeedAnswer[]>([]);

  protected readonly kind = signal<NeedKind | null>(null);
  protected readonly site = signal('');
  protected readonly what = signal('');
  /** The line of the list, when the word comes from it. */
  protected readonly chosen = signal<NeedChoice | null>(null);
  protected readonly quantity = signal('');
  protected readonly unit = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly voice = signal<string | null>(null);
  protected readonly urgent = signal(false);
  protected readonly day = signal('');
  protected readonly article = signal<PickOption | null>(null);
  protected readonly team = signal('');
  protected readonly note = signal('');
  protected readonly box = signal('');
  protected readonly amount = signal<number | null>(null);
  /** T185: what this person asked before. A press writes the thing, never the quantity. */
  protected readonly before = signal<NeedBefore[]>([]);

  protected readonly asks = computed(() => NEED_KINDS.find(k => k.value === this.kind())?.ask ?? '');
  protected readonly list = computed(() => { const s = this.start(); return this.kind() === 'MATERIAL' ? s.items : this.kind() === 'MACHINE' ? s.machines : this.kind() === 'PEOPLE' ? s.trades : []; });
  protected readonly options = computed<PickOption[]>(() => this.list().map(c => ({ id: c.id, label: c.label, detail: c.unit ?? undefined })));
  /** Same id until the server answers: a double press or a retry after a cut never makes two requests. */
  private id = '';
  private reading: Subscription | null = null;
  private wanted = '';
  private wantedItem: string | null = null;
  private readonly look = new Subject<void>();

  constructor() {
    this.look.pipe(debounceTime(300), switchMap(() => {
      const itemId = this.kind() === 'MATERIAL' ? this.chosen()?.id ?? null : null, partyId = this.team() || null;
      return !this.site() || (!itemId && !partyId) ? of([]) : this.api.answers({ projectId: this.site(), itemId, quantity: amountOf(this.quantity()) || null, partyId, ...(this.kind() === 'MACHINE' ? { kind: 'MACHINE' as const } : {}) }).pipe(catchError(() => of([])));
    }), takeUntilDestroyed()).subscribe(a => this.answers.set(a));
    effect(() => { if (this.files().length) untracked(() => this.dirty.set(true)); });
  }

  show(sites: Choice[], site = '', known: { kind?: NeedKind | null; urgent?: boolean; partyId?: string | null; itemId?: string | null; before?: NeedBefore[] } = {}): void {
    this.before.set(known.before ?? []);
    this.id = crypto.randomUUID();
    this.kind.set(known.kind ?? null);
    this.wanted = known.partyId ?? '';
    this.wantedItem = known.itemId ?? null;
    this.sites.set(sites);
    this.noSite.set(!sites.length);
    this.clear();
    this.files.set([]); this.voice.set(null); this.urgent.set(!!known.urgent); this.day.set(''); this.article.set(null); this.team.set(''); this.note.set('');
    this.problem.set('');
    this.dirty.set(false); this.recording.set(false);
    this.site.set('');
    this.toSite(sites.some(s => s.id === site) ? site : sites.length === 1 ? sites[0].id : '');
    this.open.set(true);
  }

  protected toSite(id: string): void {
    this.site.set(id);
    this.article.set(null); this.team.set('');
    this.start.set(NOTHING); this.read.set(false);
    this.reading?.unsubscribe();
    if (!id) return;
    this.reading = this.api.start(id).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => { this.start.set(s); this.box.set(s.boxes[0]?.id ?? ''); this.read.set(true); if (s.teams.some(t => t.id === this.wanted)) this.team.set(this.wanted); this.pickWanted(); this.look.next(); },
      error: e => this.problem.set(serverMessage(e, 'Les listes ne se chargent pas. Vous pouvez écrire ce qu\'il vous faut.')),
    });
  }

  /** T385: the article of a warning, chosen once; nothing is written yet. */
  private pickWanted(): void {
    const item = this.start().items.find(i => i.id === this.wantedItem);
    this.wantedItem = null;
    if (item) { this.pick({ id: item.id, label: item.label }); this.dirty.set(false); }
  }

  protected choose(kind: NeedKind): void {
    if (this.kind() !== kind) this.clear();
    this.kind.set(kind);
    this.problem.set('');
  }

  protected same(b: NeedBefore): void {
    this.clear();
    this.kind.set(b.kind);
    const line = this.list().find(c => c.id === (b.itemId ?? b.resourceId));
    if (line) this.pick({ id: line.id, label: line.label }); else { this.write(b.what); this.unit.set(b.kind === 'MATERIAL' ? b.unit ?? '' : ''); }
    setTimeout(() => document.getElementById('need-count')?.focus());
  }
  protected count(q: number): string { return String(q).replace('.', ','); }

  protected pick(o: PickOption | null): void {
    const c = this.list().find(x => x.id === o?.id) ?? null;
    this.chosen.set(c); this.what.set(c?.label ?? ''); this.unit.set(c?.unit ?? '');
    this.dirty.set(true);
    this.look.next();
  }
  protected write(text: string): void { if (this.chosen()) this.unit.set(''); this.chosen.set(null); this.what.set(text); this.dirty.set(true); this.look.next(); }
  protected many(text: string): void { this.quantity.set(text); this.look.next(); }
  protected forTeam(id: string): void { this.team.set(id); this.dirty.set(true); this.look.next(); }

  protected send(): void {
    if (this.busy()) return;
    this.problem.set(this.wrong());
    const kind = this.kind();
    if (this.problem() || !kind) return;
    const base = { id: this.id, projectId: this.site(), kind, capturedAt: new Date().toISOString() }, c = this.chosen(), material = kind === 'MATERIAL';
    const body = kind === 'MONEY' ? { ...base, what: this.what().trim(), boxId: this.box(), amount: this.amount() }
      : { ...base, what: c ? null : this.what().trim() || null, itemId: material ? c?.id ?? null : null, resourceId: material ? null : c?.id ?? null, quantity: kind === 'OTHER' ? null : amountOf(this.quantity()) || (material ? null : 1),
        unit: material && !c ? this.unit().trim() || null : null, neededOn: this.day() || null, urgent: this.urgent(), articleId: this.article()?.id ?? null, partyId: this.team() || null, note: this.note().trim() || null, voice: this.voice() };
    this.busy.set(true);
    const through = this.through();
    (through ? through(body) : this.api.send(body, kind === 'MONEY' ? [] : this.files())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => {
        this.busy.set(false); this.dirty.set(false); this.open.set(false);
        this.msgs.add({ severity: 'success', summary: through ? 'Demande créée' : 'Demande envoyée', detail: through ? 'Elle suit le même chemin qu\'une demande écrite.' : 'Cette page dit à tout moment chez qui elle est.' });
        this.sent.emit();
      },
      error: e => { this.busy.set(false); this.problem.set('Pas envoyé. ' + serverMessage(e, 'Appuyez de nouveau : ce que vous avez écrit est gardé.')); },
    });
  }

  /** What is missing, in one sentence. A photo or the voice is enough instead of the words. */
  private wrong(): string {
    const q = amountOf(this.quantity());
    if (!this.site()) return 'Choisissez le chantier.';
    if (this.kind() === 'MONEY') return !this.box() ? 'L\'argent se demande pour une caisse que vous tenez.' : !this.amount() ? 'Écrivez combien.' : !this.what().trim() ? 'Dites pour quoi.' : '';
    const shown = this.files().length > 0 || !!this.voice();
    if (!this.what().trim() && !shown) return this.through() ? 'Écrivez ce que la personne demande.' : 'Dites ce qu\'il vous faut, avec un mot, une photo ou la voix.';
    if (Number.isNaN(q)) return 'La quantité n\'est pas un nombre.';
    return this.kind() === 'MATERIAL' && !q && (!!this.chosen() || !shown) ? 'Écrivez combien il en faut.' : '';
  }

  private clear(): void { this.what.set(''); this.chosen.set(null); this.quantity.set(''); this.unit.set(''); this.answers.set([]); this.amount.set(null); }
}

/** « 7,5 » → 7.5; empty → null; not a number → NaN. */
export function amountOf(text: string): number | null {
  const t = text.trim().replace(/\s/g, '').replace(',', '.');
  return !t ? null : /^\d+(\.\d{1,3})?$/.test(t) ? Number(t) : NaN;
}
