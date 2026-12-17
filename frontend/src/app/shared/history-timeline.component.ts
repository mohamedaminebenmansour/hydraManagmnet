import { Component, EventEmitter, Input, Output } from '@angular/core';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { HistoryEntry } from '@app/core/models/history.model';

/**
 * F3 (TRA-05): the « Historique » of a record — who, when, from where, what (before → after), why.
 * Everything arrives ready to display from the backend; this component only lays it out.
 * <app-history-timeline [entries]="h()" [loading]="l()" [error]="e()" (retry)="load()" />
 */
@Component({
  selector: 'app-history-timeline',
  standalone: true,
  imports: [EmptyStateComponent, LoadErrorComponent],
  template: `
    @if (loading) {
      <div class="state"><i class="pi pi-spin pi-spinner"></i> Chargement de l'historique…</div>
    } @else if (error) {
      <app-load-error message="Impossible de charger l'historique." (retry)="retry.emit()" />
    } @else if (!entries.length) {
      <app-empty-state icon="pi-history" message="Aucune modification enregistrée." />
    } @else {
      <ol class="timeline">
        @for (e of entries; track $index) {
          <li>
            <div class="meta">
              <strong>{{ e.userName }}</strong>
              <span>· {{ e.at }}</span>
              <span class="origin" [class.warn]="e.origin === 'SQL direct'">{{ e.origin }}</span>
            </div>
            <div class="what"><span class="action">{{ e.action }}</span> — {{ e.target }}</div>
            @if (e.changes.length) {
              <ul class="changes">
                @for (c of e.changes; track c.field) {
                  <li>
                    <span class="field">{{ c.field }} :</span>
                    @if (e.action === 'Modification') {
                      <span class="before">{{ c.before ?? '—' }}</span>
                      <i class="pi pi-arrow-right" aria-hidden="true"></i>
                      <span class="after">{{ c.after ?? '—' }}</span>
                    } @else {
                      <span>{{ c.after ?? c.before ?? '—' }}</span>
                    }
                  </li>
                }
              </ul>
            }
            @if (e.reason) { <div class="reason"><i class="pi pi-comment" aria-hidden="true"></i> Motif : {{ e.reason }}</div> }
          </li>
        }
      </ol>
    }
  `,
  styles: [`
    .state { text-align: center; padding: 32px; color: #64748b; }
    .timeline { list-style: none; margin: 0; padding: 0; }
    .timeline > li { border-left: 2px solid #e2e8f0; padding: 0 0 18px 16px; position: relative; }
    .timeline > li::before { content: ''; position: absolute; left: -6px; top: 4px; width: 10px; height: 10px;
      border-radius: 50%; background: #2563eb; }
    .meta { font-size: 13px; color: #475569; display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
    .origin { font-size: 11px; font-weight: 700; padding: 2px 8px; border-radius: 999px; background: #eff6ff; color: #1d4ed8; }
    .origin.warn { background: #fff7ed; color: #c2410c; }
    .what { margin-top: 4px; font-size: 14px; }
    .action { font-weight: 700; }
    .changes { margin: 6px 0 0; padding-left: 18px; font-size: 13px; color: #334155; }
    .changes li { margin: 2px 0; }
    .field { color: #64748b; margin-right: 4px; }
    .before { text-decoration: line-through; color: #94a3b8; }
    .changes i { font-size: 10px; margin: 0 6px; color: #94a3b8; }
    .after { font-weight: 600; }
    .reason { margin-top: 6px; font-size: 13px; color: #475569; font-style: italic; }
  `]
})
export class HistoryTimelineComponent {
  @Input() entries: HistoryEntry[] = [];
  @Input() loading = false;
  @Input() error = false;
  @Output() retry = new EventEmitter<void>();
}
