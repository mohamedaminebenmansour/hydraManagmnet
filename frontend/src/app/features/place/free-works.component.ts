import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { LineSeenComponent } from './line-seen.component';
import { FreeWork, Piece, PieceStep, PlaceApi, PlacePage } from './place.api';
import { STEPS, nextStep } from './place-words';

/** T395 (docs/modules/place/grands-ouvrages.md GO9): what the site said without a plan. The office gives it a line or a piece, or says that it is good like this. */
@Component({
  selector: 'app-free-works',
  imports: [ButtonComponent, DatePipe, FieldComponent, LineSeenComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <section aria-label="Dit sans plan">
      <h2>Dit sans plan ({{ works().length }})</h2>
      <p>Le chantier l'a fait et l'a photographié. Donnez sa place quand vous voulez : rien n'est bloqué.</p>
      <ul>@for (w of works(); track w.entryId) {
        <li>
          @if (w.photo) { <a [href]="w.photo" target="_blank" rel="noopener"><img [src]="w.photo" alt="Photo du travail" loading="lazy" /></a> }
          <span class="what"><b><bdi>{{ w.name }}</bdi> — {{ w.step }}</b><small>{{ w.who }}, {{ w.at | date: 'dd/MM, HH:mm' }}</small>@if (w.note) { <small><bdi>{{ w.note }}</bdi></small> }@if (w.proof) { <small>{{ w.proof }}</small> }</span>
          <span class="acts">
            @if (page().maySay && page().lines.length) { <hydra-button icon="line" label="Sur une ligne" (press)="onLine(w)" /> }
            @if (page().maySay && pieces().length) { <hydra-button icon="pieces" label="Sur un morceau" (press)="onPiece(w)" /> }
            @if (page().mayPlan) { <hydra-button kind="quiet" icon="ok" label="C'est bon ainsi" [busy]="busy()" (press)="keep(w)" /> }
          </span>
        </li>
      }</ul>
    </section>
    <app-line-seen [lines]="page().lines" [jumps]="page().words.jumps" (saved)="changed.emit()" />
    <hydra-panel title="Sur quel morceau ?" [(open)]="open" [dirty]="!!piece()">
      <div class="form">
        <hydra-field label="Morceau" for="fw-piece"><select #p id="fw-piece" class="hy-input" (change)="choose(p.value)"><option value="">Choisir</option>@for (x of pieces(); track x.piece.id) { <option [value]="x.piece.id" [selected]="x.piece.id === piece()?.id">{{ x.name }}</option> }</select></hydra-field>
        @if (piece()) { <hydra-field label="Étape finie" for="fw-step"><select #s id="fw-step" class="hy-input" (change)="step.set($any(s.value))">@for (x of left(); track x.code) { <option [value]="x.code" [selected]="x.code === step()">{{ x.act }}</option> }</select></hydra-field> }
        @if (asks()) { <hydra-field label="Pourquoi ?" for="fw-why" [help]="asks()"><input #y id="fw-why" class="hy-input" maxlength="200" [value]="why()" (input)="why.set(y.value)" /></hydra-field> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!piece() || !step()" why="Choisissez un morceau." (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); margin-top: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    h2, p, ul { margin: 0; } h2 { font-size: var(--hy-text-l); } p, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); } ul { display: grid; gap: var(--hy-3); padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; padding-top: var(--hy-3); border-top: 1px solid var(--hy-line); }
    img { display: block; width: 72px; height: 72px; border-radius: var(--hy-r-s); object-fit: cover; }
    .what { flex: 1 1 220px; min-width: 0; } small { display: block; } .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .form { display: grid; gap: var(--hy-4); }
  `,
})
export class FreeWorksComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly seen = viewChild.required(LineSeenComponent);
  readonly page = input.required<PlacePage>();
  readonly changed = output<void>();
  protected readonly works = computed(() => this.page().waiting ?? []);
  protected readonly pieces = computed(() => this.page().structures.flatMap(s => s.pieces.map(piece => ({ piece, name: `${s.name} — ${piece.label}` }))));
  protected readonly open = signal(false);
  protected readonly piece = signal<Piece | null>(null);
  protected readonly step = signal<PieceStep | null>(null);
  protected readonly left = computed(() => STEPS.filter(s => !this.piece()?.steps.some(d => d.step === s.code)));
  /** The sentence of the server that asks a reason. */
  protected readonly asks = signal('');
  protected readonly why = signal('');
  protected readonly busy = signal(false);
  private work: FreeWork | null = null;
  private id = '';

  protected onLine(w: FreeWork): void { this.seen().show(this.page().lines[0], { entryId: w.entryId, step: w.step, day: w.at.slice(0, 10) }); }
  protected onPiece(w: FreeWork): void { this.work = w; this.id = crypto.randomUUID(); this.piece.set(null); this.step.set(null); this.asks.set(''); this.why.set(''); this.open.set(true); }
  protected choose(id: string): void { const p = this.pieces().find(x => x.piece.id === id)?.piece ?? null; this.piece.set(p); this.step.set(p && nextStep(p)); this.asks.set(''); }

  protected save(): void {
    if (this.busy() || !this.work) return;
    this.busy.set(true);
    this.api.finish(this.piece()!.id, { id: this.id, step: this.step()!, why: this.why().trim() || null, entryId: this.work.entryId, day: this.work.at.slice(0, 10) }, null).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.open.set(false); this.done('Ce travail a sa place'); },
      error: err => { const say = serverMessage(err, 'Rien n\'est enregistré. Réessayez.'); this.busy.set(false); if (['PIECE_BELOW', 'PIECE_NO_STEEL_PHOTO'].includes(err?.error?.code)) this.asks.set(say); else this.fail(say); },
    });
  }

  protected keep(w: FreeWork): void {
    this.busy.set(true);
    this.api.keep(w.entryId, null).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: () => this.done('Gardé sans plan'), error: err => { this.busy.set(false); this.fail(serverMessage(err, 'Rien n\'est changé. Réessayez.')); } });
  }

  private done(summary: string): void { this.busy.set(false); this.msgs.add({ severity: 'success', summary }); this.changed.emit(); }
  private fail(summary: string): void { this.msgs.add({ severity: 'error', summary }); }
}
