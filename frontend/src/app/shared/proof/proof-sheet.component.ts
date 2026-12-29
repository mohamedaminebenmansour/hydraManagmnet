import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { dateText } from '@app/shared/forms/date-text';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { ProofApi, ProofLine, ProofPaper, ProofSheet, amountOf } from './proof.api';

const FIRST = 5;

/** « Les preuves du chantier » of one paper (PV6, PV7): each accepted entry with its day, its place, its photos, its problems. It only reads. `<app-proof-sheet kind="ATTACHMENT" [paper]="id" />` */
@Component({
  selector: 'app-proof-sheet',
  imports: [IconComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (sheet(); as s) {
      <section aria-label="Preuves du chantier">
        <h3>Preuves du chantier</h3>
        @if (s.state === 'NOT_YET') { <p class="note"><hydra-icon name="info" /> Brouillon : @if (s.lines.length) { voici ce que ce papier prouverait aujourd'hui. La liste se fixe à la validation. } @else { la liste des preuves se fixe à la validation. }</p> }
        @switch (s.state) {
          @case ('BEFORE') { <p class="note"><hydra-icon name="info" /> Ce papier a été validé avant que HYDRA garde les preuves : il n'a pas de liste.</p> }
          @case ('OPENING') { <p class="note"><hydra-icon name="info" /> Situation de départ : le travail d'avant HYDRA n'a pas de preuve ici.</p> }
          @default {
            @if (s.changed) { <p class="note wait"><hydra-icon name="late" /> {{ s.changed === 1 ? '1 saisie de ce papier a été corrigée depuis.' : s.changed + ' saisies de ce papier ont été corrigées depuis.' }} Le papier ne change pas : l'écart passe dans le suivant.</p> }
            @for (l of s.lines; track $index) {
              <article>
                <div class="head"><h4>{{ l.label }}</h4>
                  <hydra-status [tone]="l.without ? 'wait' : 'ok'" [label]="l.without ? amount(l.without, l.unit) + ' sans preuve au total' : 'Tout est prouvé'" /></div>
                <p class="sum">Ce papier : <strong>{{ amount(l.quantity, l.unit) }}</strong> · le chantier : <strong>{{ amount(l.proved, l.unit) }}</strong></p>
                @if (l.proved > l.quantity) { <p class="sum">Le chantier a accepté plus que ce papier : le reste prouve les papiers d'avant, ou n'est pas encore demandé.</p> }
                <ul>
                  @for (p of shown(l, $index); track p.entryId + p.back) {
                    <li [class.back]="p.back">
                      <span class="photos">
                        @for (x of p.photos; track x) { <a [href]="x" target="_blank" rel="noopener" [attr.aria-label]="'Ouvrir la photo du ' + day(p.day)"><img [src]="x" alt="" loading="lazy" /></a> }
                        @empty { <span class="none"><hydra-icon name="photo" /> Sans photo</span> }
                      </span>
                      <span class="what">
                        <b>{{ amount(p.quantity, l.unit) }}</b> · {{ day(p.day) }}@if (p.place) { <br />{{ p.place }} }
                        <small>{{ p.who }}{{ p.accepted ? ', accepté par ' + p.accepted : '' }}</small>
                        @if (p.back) { <small>Saisie corrigée : sa quantité est retirée ici.</small> }
                        @if (p.changed) { <small class="changed">{{ p.changed }}</small> }
                        @for (t of p.problems; track t.id) { <a class="problem" [routerLink]="['/tickets', t.id]"><hydra-icon name="problem" /> {{ t.text }} ({{ t.open ? 'ouvert' : 'réglé' }})</a> }
                        @if (p.opens) { <a [routerLink]="['/terrain', p.entryId]">Voir la saisie</a> }
                      </span>
                    </li>
                  } @empty { <li class="nothing">Aucune saisie acceptée pour cette ligne.</li> }
                </ul>
                @if (l.proofs.length > first && !wide().has($index)) { <button type="button" (click)="more($index)"><hydra-icon name="more" /> Voir les {{ l.proofs.length - first }} autres saisies</button> }
              </article>
            }
            @if (s.more) { <p class="note"><hydra-icon name="info" /> {{ s.more }} saisies de plus ne sont pas affichées. Les totaux les comptent.</p> }
          }
        }
      </section>
    } @else if (failed()) { <p class="note"><hydra-icon name="late" /> Les preuves n'ont pas pu être lues. Rechargez la page.</p> }
  `,
  styles: `
    section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); padding-top: var(--hy-3); border-top: 1px solid var(--hy-line); }
    h3, h4, p { margin: 0; }
    h3 { font-size: var(--hy-text-m); }
    h4 { font-size: var(--hy-text-m); overflow-wrap: anywhere; }
    article { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-2); }
    .head { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-1) var(--hy-3); }
    .sum { color: var(--hy-ink-2); font-variant-numeric: tabular-nums; }
    ul { display: grid; grid-template-columns: minmax(0, 1fr); margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    li { display: flex; gap: var(--hy-3); padding: var(--hy-2) var(--hy-3); }
    li + li { border-top: 1px solid var(--hy-line); }
    li.back { background: var(--hy-wait-soft); }
    .photos { display: flex; flex-wrap: wrap; gap: var(--hy-1); flex: 0 0 112px; align-content: flex-start; }
    img { display: block; width: 52px; height: 52px; object-fit: cover; border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); }
    .none, .nothing, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .none { display: inline-flex; gap: var(--hy-1); align-items: center; }
    .what { min-width: 0; overflow-wrap: anywhere; font-variant-numeric: tabular-nums; }
    small { display: block; }
    small.changed { color: var(--hy-wait); font-weight: 600; }
    a { color: var(--hy-brand-strong); }
    .problem { display: flex; gap: var(--hy-1); align-items: center; color: var(--hy-wait); }
    .note { display: flex; gap: var(--hy-2); color: var(--hy-ink-2); }
    .note.wait { color: var(--hy-wait); font-weight: 600; }
    button { justify-self: start; min-height: var(--hy-touch); padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: 600 var(--hy-text-s)/1.3 var(--hy-font); cursor: pointer; }
    @media (max-width: 600px) { .photos { flex-basis: 60px; } }
  `,
})
export class ProofSheetComponent {
  readonly kind = input.required<ProofPaper>();
  readonly paper = input.required<string>();
  /** Anything that changes when the paper was read again. */
  readonly mark = input<unknown>();
  private readonly api = inject(ProofApi);
  private readonly gone = inject(DestroyRef);
  protected readonly sheet = signal<ProofSheet | null>(null);
  protected readonly failed = signal(false);
  protected readonly wide = signal<ReadonlySet<number>>(new Set());
  protected readonly first = FIRST;
  protected readonly amount = amountOf;
  protected readonly day = dateText;

  constructor() {
    effect(() => {
      const kind = this.kind(), id = this.paper();
      this.mark();
      untracked(() => {
        this.sheet.set(null);
        this.failed.set(false);
        this.wide.set(new Set());
        this.api.sheet(kind, id).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: s => { if (this.paper() === id) this.sheet.set(s); }, error: () => this.failed.set(true) });
      });
    });
  }

  protected shown(l: ProofLine, i: number) { return this.wide().has(i) ? l.proofs : l.proofs.slice(0, FIRST); }
  protected more(i: number): void { this.wide.update(w => new Set([...w, i])); }
}
