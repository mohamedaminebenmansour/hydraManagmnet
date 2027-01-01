import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { RouterLink } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription } from 'rxjs';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { PlaceApi, PlacePage, PlaceStory } from './place.api';
import { EVENTS } from './problem-words';
import { Stretch } from './where.component';

/** T273 (docs/modules/place/carte.md CA5): a place touched, on the line or on the map: all that happened there, the last first. */
@Component({
  selector: 'app-place-story',
  imports: [ArabicComponent, ButtonComponent, DatePipe, ErrorComponent, IconComponent, LoadingComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="piece()?.name ?? at()?.line?.name ?? 'Cet endroit'" [(open)]="open">
      @if (failed()) { <hydra-error text="Impossible de lire l'histoire de cet endroit." (retry)="load()" /> }
      @else if (story(); as s) {
        <p class="where"><strong>{{ s.where }}</strong></p>
        <ol>@for (e of s.events; track $index) {
          <li><hydra-icon [name]="look(e.kind).icon" /><div><b>{{ look(e.kind).say }}<hydra-ar [of]="look(e.kind).say" /> : {{ e.title }}</b>@if (e.detail) { <span>{{ e.detail }}</span> }
            <small>{{ e.at | date: (e.dayOnly ? 'dd/MM/yyyy' : 'dd/MM/yyyy, HH:mm') }}{{ e.who ? ', ' + e.who : '' }} · {{ e.where }}{{ e.accuracy ? ' · position à ' + near(e.accuracy) + ' m près' : '' }}</small>@if (e.proof) { <small>{{ e.proof }}</small> }
            @if (e.link) { <a [routerLink]="e.link">Ouvrir</a> }</div>
            @if (e.photo) { <a class="photo" [href]="e.photo" target="_blank" rel="noopener"><img [src]="e.photo" [alt]="'Photo : ' + e.title" loading="lazy" /></a> }</li>
        } @empty { <li><span>Rien n'est encore noté ici.</span></li> }</ol>
        @if (s.left) { <p class="where"><small>Les 100 derniers sont montrés, {{ s.left }} plus anciens ne le sont pas. Touchez un morceau plus court.</small></p> }
      } @else { <hydra-loading /> }
      @if (!piece()) { <div foot class="acts">
        @if (page()?.mayMessage) { <hydra-button icon="problem" label="Signaler un problème" (press)="go('problem')" /> }
        @if (page()?.mayPlan) { <hydra-button icon="start" label="Endroit difficile" (press)="go('special')" /> }
      </div> }
    </hydra-panel>
  `,
  styles: `
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .where { margin: 0 0 var(--hy-3); }
    ol { margin: 0; padding: 0; list-style: none; }
    li { display: flex; align-items: start; gap: var(--hy-3); padding: var(--hy-3) 0; border-top: 1px solid var(--hy-line); }
    li > div { flex: 1; min-width: 0; display: grid; gap: 2px; overflow-wrap: anywhere; }
    li > hydra-icon { margin-top: 2px; color: var(--hy-brand-strong); }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    a { color: var(--hy-brand-strong); } a:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    img { display: block; width: 72px; height: 72px; border-radius: var(--hy-r-s); object-fit: cover; }
  `,
})
export class StoryComponent {
  private readonly api = inject(PlaceApi);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  readonly problem = output<Stretch>();
  readonly special = output<Stretch>();
  protected readonly open = signal(false);
  protected readonly page = signal<PlacePage | null>(null);
  protected readonly at = signal<Stretch | null>(null);
  /** T277: a piece of a structure. Its actions are on its own panel. */
  protected readonly piece = signal<{ id: string; name: string } | null>(null);
  protected readonly story = signal<PlaceStory | null>(null);
  protected readonly failed = signal(false);
  protected readonly look = (k: keyof typeof EVENTS) => EVENTS[k];
  protected readonly near = Math.round;

  show(page: PlacePage, at: Stretch): void { this.page.set(page); this.piece.set(null); this.at.set(at); this.open.set(true); this.load(); }
  showPiece(piece: { id: string; name: string }): void { this.at.set(null); this.piece.set(piece); this.open.set(true); this.load(); }
  protected load(): void {
    const at = this.at(), piece = this.piece();
    this.failed.set(false); this.story.set(null);
    this.request?.unsubscribe();
    this.request = (piece ? this.api.pieceStory(piece.id) : this.api.story(at!.line.id, at!.from, at!.to)).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: s => this.story.set(s), error: () => this.failed.set(true) });
  }
  protected go(what: 'problem' | 'special'): void { this.open.set(false); this[what].emit(this.at()!); }
}
