import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { PieceFormComponent } from './piece-form.component';
import { ProblemFormComponent } from './problem-form.component';
import { SpecialFormComponent } from './special-form.component';
import { SpecialsComponent } from './specials.component';
import { StoryComponent } from './story.component';
import { Piece, PieceStep, PlaceApi, PlacePage, Special, StepDone, Structure } from './place.api';
import { STEPS, doneStep, nextStep, reached, ring, sizeSay, structureSay } from './place-words';

/** T255, T256 (docs/modules/place/pieces.md): a structure as its pieces. One touch on a piece opens its next step; the photo of the steel is asked before the concrete hides it. */
@Component({
  selector: 'app-pieces',
  imports: [ArabicComponent, ButtonComponent, EmptyComponent, FieldComponent, IconComponent, PanelComponent, PhotosComponent, PieceFormComponent, ProblemFormComponent, SpecialFormComponent, SpecialsComponent, StatusComponent, StoryComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page().structures.length) { <p class="key"><span><i class="none"></i> pas commencé</span>@for (s of steps; track s.code) { <span><i [class]="css(s.code)"></i> {{ s.act.toLowerCase() }}</span> }</p> }
    @for (s of page().structures; track s.id) {
      <section class="card" [attr.aria-label]="s.name">
        <header><h2><bdi>{{ s.name }}</bdi><small>{{ say(s) }}</small></h2>@if (page().mayPlan) { <hydra-button kind="quiet" icon="sign" label="Modifier" (press)="form().show(s)" /> }</header>
        <div class="both">
          @if (s.shape === 'ROUND') {
            <svg viewBox="0 0 200 200" aria-hidden="true">@for (r of rings(s); track r.piece.id) { <path [attr.d]="r.path" [attr.class]="look(r.piece)" (click)="show(s, r.piece)" /><text [attr.x]="r.x" [attr.y]="r.y" [attr.class]="look(r.piece)">{{ short(r.piece.label) }}</text>@if (stuck(r.piece)) { <circle [attr.cx]="r.x" [attr.cy]="r.y" r="13" class="stuck" /> } }</svg>
          }
          <ul>@for (p of s.pieces; track p.id) {
            <li><button type="button" [class]="look(p)" (click)="show(s, p)"><b><bdi>{{ p.label }}</bdi></b><span>{{ state(p) }}</span>@if (stuck(p); as n) { <hydra-status tone="bad" [label]="n > 1 ? n + ' problèmes' : '1 problème'" /> }@if (unready(p)) { <hydra-status tone="wait" label="À préparer" /> }</button></li>
          }</ul>
        </div>
      </section>
    } @empty { <hydra-empty icon="pieces" [text]="page().mayPlan ? 'Pas encore d\\'ouvrage découpé. Un réservoir devient un radier et des voiles : le chantier dit chaque soir ce qui est ferraillé, coffré, coulé.' : 'Pas encore d\\'ouvrage découpé. Le bureau le prépare avec le plan.'" /> }
    @if (page().mayPlan) {
      @if (page().free.length) { <hydra-button icon="add" label="Découper un ouvrage" (press)="form().show(null)" /> }
      @else if (!page().structures.length) { <p class="muted">Ajoutez d'abord l'ouvrage (réservoir, chambre, station) dans la page du chantier.</p> }
    }
    <app-piece-form [free]="page().free" (saved)="changed.emit()" />
    <app-problem-form [page]="page()" (saved)="changed.emit()" /><app-special-form [page]="page()" (saved)="changed.emit()" /><app-place-story />

    <hydra-panel [title]="piece()?.label ?? ''" [(open)]="open" [dirty]="files().length > 0 || !!why()">
      @if (piece(); as p) {
        <div class="form">
          @if (size(p)) { <p class="muted">{{ size(p) }}, d'après le plan.</p> }
          @if (p.below.length && !done(p, 'POUR')) { <p class="wait"><hydra-icon name="waiting" /> Pas encore coulé dessous : {{ p.below.join(', ') }}</p> }
          <ol>@for (s of steps; track s.code) {
            <li [class.ok]="done(p, s.code)">
              @if (done(p, s.code); as d) {
                <span><b><hydra-icon name="ok" /> {{ s.act }}</b><small>{{ day(d.day) }}, {{ d.who }}{{ d.why ? ' · ' + d.why : '' }}</small></span>
                @if (d.photo) { <hydra-button icon="photo" label="Photo" (press)="see(d.photo)" /> } @else if (s.code === 'STEEL') { <small class="miss">sans photo</small> }
                @if (d.mine || page().mayPlan) { <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="undo(d)" /> }
              } @else { <span><b>{{ s.act }}<hydra-ar [of]="s.act" /></b></span>@if (page().maySay && step() !== s.code) { <hydra-button label="Dire" [icon]="'sign'" (press)="step.set(s.code)" /> } }
            </li> }</ol>
          @if (page().maySay && step(); as s) {
            <h3>{{ act(s) }}</h3>
            <hydra-photos label="Photo" [hint]="s === 'STEEL' ? 'Avant le béton : après, personne ne pourra plus voir l\\'acier.' : ''" [max]="1" [(files)]="files" />
            @if (asks()) { <hydra-field label="Pourquoi ?" for="pc-why" [help]="asks()"><input #w id="pc-why" class="hy-input" maxlength="200" [value]="why()" (input)="why.set(w.value)" /></hydra-field> }
          }
          @if (stuck(p); as n) { <p class="wait"><hydra-icon name="problem" /> {{ n > 1 ? n + ' problèmes ouverts' : 'Un problème ouvert' }} sur ce morceau</p> }
          <app-specials [specials]="difficult(p)" [mayPlan]="page().mayPlan" [maySay]="page().maySay || page().mayPlan" (edit)="go(p, 'special', $event)" (changed)="changed.emit()" />
          <div class="acts">
            @if (page().mayMessage) { <hydra-button icon="problem" label="Signaler un problème" (press)="go(p, 'problem')" /> }
            @if (page().mayPlan) { <hydra-button icon="start" label="Endroit difficile" (press)="go(p, 'special')" /> }
            <hydra-button kind="quiet" icon="history" label="Son histoire" (press)="go(p, 'story')" />
          </div>
        </div>
      }
      @if (page().maySay && step(); as s) { <hydra-button foot kind="main" icon="ok" [label]="act(s)" [busy]="busy()" (press)="finish()" /> }
    </hydra-panel>
  `,
  styleUrl: './pieces.component.scss',
})
export class PiecesComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly changed = output<void>();
  protected readonly form = viewChild.required(PieceFormComponent);
  private readonly problem = viewChild.required(ProblemFormComponent);
  private readonly plan = viewChild.required(SpecialFormComponent);
  private readonly story = viewChild.required(StoryComponent);
  protected readonly steps = STEPS;
  protected readonly open = signal(false);
  private readonly shown = signal('');
  protected readonly piece = computed(() => this.page().structures.flatMap(s => s.pieces).find(p => p.id === this.shown()) ?? null);
  /** T277: open problems, and what is difficult here. */
  protected readonly stuck = (p: Piece) => this.page().stuck?.[p.id] ?? 0;
  protected readonly difficult = (p: Piece): Special[] => this.page().specials.filter(s => s.pieceId === p.id);
  protected readonly unready = (p: Piece) => this.difficult(p).some(s => s.ready < s.needs.length);
  protected readonly step = signal<PieceStep | null>(null);
  protected readonly files = signal<File[]>([]);
  protected readonly why = signal('');
  /** The sentence of the server that asks a reason. */
  protected readonly asks = signal('');
  protected readonly busy = signal(false);
  protected readonly done = doneStep;
  protected readonly say = structureSay;
  protected readonly size = sizeSay;
  protected readonly rings = ring;
  protected readonly day = dateText;
  protected readonly css = (s: PieceStep | null) => s === 'FORM' ? 'formed' : (s ?? 'none').toLowerCase();
  protected readonly look = (p: Piece) => this.css(reached(p));
  protected readonly state = (p: Piece) => { const r = reached(p); return r ? STEPS.find(s => s.code === r)!.act : 'Pas commencé'; };
  protected readonly act = (s: PieceStep) => STEPS.find(x => x.code === s)!.act;
  /** « Voile 3, levée 2 » is « 3 » on the drawing. */
  protected readonly short = (label: string) => /(\d+)/.exec(label)?.[1] ?? label.slice(0, 8);
  private id = '';

  protected show(s: Structure, p: Piece): void { this.shown.set(p.id); this.start(nextStep(p)); this.open.set(true); }
  private start(step: PieceStep | null): void { this.id = crypto.randomUUID(); this.step.set(step); this.files.set([]); this.why.set(''); this.asks.set(''); }
  protected go(p: Piece, what: 'problem' | 'special' | 'story', s: Special | null = null): void {
    const of = this.page().structures.find(x => x.pieces.some(y => y.id === p.id)), at = { id: p.id, name: `${of?.name ?? ''} — ${p.label}` };
    this.open.set(false);
    if (what === 'problem') this.problem().show(null, null, at); else if (what === 'special') this.plan().show(null, s, at); else this.story().showPiece(at);
  }
  protected see(url: string): void { window.open(url, '_blank', 'noopener'); }

  protected finish(): void {
    const p = this.piece(), step = this.step();
    if (this.busy() || !p || !step) return;
    this.busy.set(true);
    this.api.finish(p.id, { id: this.id, step, why: this.why().trim() || null }, this.files()[0] ?? null).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: `${p.label} : ${this.act(step).toLowerCase()}` }); this.changed.emit(); },
      error: err => {
        this.busy.set(false);
        const say = serverMessage(err, 'Rien n\'est enregistré. Réessayez.');
        if (['PIECE_BELOW', 'PIECE_NO_STEEL_PHOTO'].includes(err?.error?.code)) this.asks.set(say);
        else this.msgs.add({ severity: 'error', summary: say });
      },
    });
  }
  protected async undo(d: StepDone): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer cette étape ?', text: 'Le morceau revient en arrière. L\'étape reste dans l\'historique.', yes: 'Oui, retirer', danger: true })) return;
    this.api.undo(d.id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => { this.open.set(false); this.changed.emit(); }, error: err => this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est retiré. Réessayez.') }) });
  }
}
