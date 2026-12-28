import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { Subscription } from 'rxjs';
import { HistoryPage, HistorySave, HistoryService, RecordKind } from '@app/core/services/history.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * T83: who changed this record, when, what it was before. One closed line at the bottom of the page; nothing is read before it is opened.
 * `<hydra-history kind="INVOICE" [id]="fac.id" [mark]="fac" />` — `mark`: anything that changes after a save; an open history is then read again.
 * `open` shows it at once, for a side panel.
 */
@Component({
  selector: 'hydra-history',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, ErrorComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!open()) {
      <button type="button" class="head" [attr.aria-expanded]="shown()" (click)="shown.set(!shown())">
        <hydra-icon name="history" /><span>Historique</span><small>Qui a changé quoi, et quand</small><hydra-icon class="turn" [class.on]="shown()" name="more" />
      </button>
    }
    @if (open() || shown()) {
      <div class="body" [class.bare]="open()">
        @if (saves().length) {
          <ol>
            @for (s of saves(); track $index) {
              <li>
                <p class="who"><strong>{{ s.userName }}</strong> <span>{{ s.at }}</span>@if (s.origin !== 'Écran') { <span class="from" [class.odd]="s.origin === 'SQL direct'">{{ s.origin }}</span> }</p>
                @if (s.reason) { <p class="why">Motif : {{ s.reason }}</p> }
                @for (i of visible(s); track $index) {
                  @if (i.action === 'Modification' || !i.changes.length) {
                    <p class="what">{{ i.action }} · {{ i.target }}</p>
                    @if (i.changes.length) {
                      <ul>
                        @for (c of i.changes; track c.field) {
                          <li><span class="field">{{ c.field }}</span> @if (c.before !== null) { <s>{{ c.before }}</s> <hydra-icon name="open" /> } <b>{{ c.after ?? 'vide' }}</b></li>
                        }
                      </ul>
                    }
                  } @else {
                    <details>
                      <summary class="what">{{ i.action }} · {{ i.target }}</summary>
                      <ul>
                        @for (c of i.changes; track c.field) { <li><span class="field">{{ c.field }}</span> {{ c.after ?? c.before }}</li> }
                      </ul>
                    </details>
                  }
                }
                @if (rest(s); as n) {
                  @if (whole().has(s)) { <p class="what">Et {{ n }} {{ n > 1 ? 'autres lignes' : 'autre ligne' }} dans le même enregistrement.</p> }
                  @else { <hydra-button kind="quiet" [label]="'Voir les ' + n + ' autres lignes'" (press)="unfold(s)" /> }
                }
              </li>
            }
          </ol>
        }
        @if (failed()) { <hydra-error text="Impossible de charger l'historique." (retry)="load()" /> }
        @else if (loading()) { <hydra-loading shape="small" text="Chargement de l'historique…" /> }
        @else if (more()) { <hydra-button label="Voir les changements plus anciens" icon="more" (press)="load()" /> }
        @else if (!saves().length) { <hydra-empty icon="history" text="Aucun changement enregistré pour cette fiche." /> }
      </div>
    }
  `,
  styleUrl: './history.component.scss',
})
export class HistoryComponent {
  /** Lines shown before « Voir les autres lignes ». */
  private static readonly SHORT = 5;

  readonly kind = input.required<RecordKind>();
  readonly id = input<string | null>(null);
  readonly mark = input<unknown>();
  readonly open = input(false);

  protected readonly shown = signal(false);
  protected readonly saves = signal<HistorySave[]>([]);
  protected readonly more = signal(false);
  protected readonly loading = signal(false);
  protected readonly failed = signal(false);
  protected readonly whole = signal<ReadonlySet<HistorySave>>(new Set());
  private readonly service = inject(HistoryService);
  private page = 0;
  private running?: Subscription;

  constructor() {
    effect(onCleanup => {
      const visible = this.open() || this.shown();
      this.kind(); this.id(); this.mark();
      if (visible) untracked(() => this.restart());
      onCleanup(() => this.running?.unsubscribe());
    });
  }

  private restart(): void {
    this.page = 0;
    this.saves.set([]);
    this.load();
  }

  protected load(): void {
    this.loading.set(true);
    this.failed.set(false);
    this.running = this.service.read(this.kind(), this.id(), this.page).subscribe({
      next: p => this.add(p),
      error: () => { this.loading.set(false); this.failed.set(true); },
    });
  }

  private add(p: HistoryPage): void {
    this.saves.update(all => [...all, ...p.saves]);
    this.more.set(p.hasMore);
    this.page++;
    this.loading.set(false);
  }

  protected visible(s: HistorySave) { return this.whole().has(s) ? s.items : s.items.slice(0, HistoryComponent.SHORT); }

  /** Closed: every line not on the screen. Unfolded: only those the server did not send. */
  protected rest(s: HistorySave): number { return s.items.length - this.visible(s).length + s.more; }

  protected unfold(s: HistorySave): void { this.whole.update(w => new Set(w).add(s)); }
}
