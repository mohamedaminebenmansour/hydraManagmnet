import { Component, EventEmitter, Input, Output, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { KeyValuePipe } from '@angular/common';
import { DialogModule } from 'primeng/dialog';
import { InputTextModule } from 'primeng/inputtext';
import { MessageService } from 'primeng/api';
import { PartyService } from '@app/core/services/party.service';
import { PartyDuplicateGroup } from '@app/core/models/cash.model';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * F4 (CEN-01) — « Doublons probables » (owner only). Each group: choose the record to keep, give a reason,
 * « Fusionner ». The server moves every reference (BC, BL, factures, caisse, signalements) to the kept record
 * and keeps the others as inactive aliases; nothing is deleted, the reason goes into the history.
 */
@Component({
    selector: 'app-party-merge-dialog',
    imports: [LoadingComponent, ButtonComponent, FormsModule, KeyValuePipe, DialogModule, InputTextModule, EmptyStateComponent, LoadErrorComponent],
    template: `
    <p-dialog header="Doublons probables" [visible]="visible" (visibleChange)="visibleChange.emit($event)"
              [modal]="true" [style]="{ width: '640px' }" (onShow)="load()">
      @if (loading()) {
        <hydra-loading shape="small" text="Recherche des doublons…" />
      } @else if (error()) {
        <app-load-error message="Impossible de chercher les doublons." (retry)="load()" />
      } @else if (!groups().length) {
        <app-empty-state icon="pi-check-circle" message="Aucun doublon probable : chaque tiers n'existe qu'une fois." />
      } @else {
        <p class="hint">
          <i class="pi pi-info-circle" aria-hidden="true"></i>
          Choisissez la fiche à garder. Les autres fiches du groupe y sont fusionnées : leurs bons de commande,
          livraisons, factures, paiements et signalements passent sur la fiche gardée. Rien n'est supprimé.
        </p>
        @for (g of groups(); track $index; let gi = $index) {
          <div class="group">
            <div class="group-head">{{ g.reason }} — {{ g.members.length }} fiches</div>
            @for (m of g.members; track m.id) {
              <label class="member" [class.keep]="keep()[gi] === m.id">
                <input type="radio" [name]="'keep-' + gi" [checked]="keep()[gi] === m.id" (change)="setKeep(gi, m.id)" />
                <span class="m-body">
                  <strong>{{ m.name }}</strong>
                  <small>{{ m.taxId || 'Sans matricule' }}{{ m.phone ? ' · ' + m.phone : '' }}</small>
                  <small class="usage">
                    @for (u of m.usage | keyvalue; track u.key) { <span>{{ u.key }} : {{ u.value }}</span> }
                    @empty { <span>Jamais utilisé</span> }
                  </small>
                </span>
                @if (keep()[gi] === m.id) { <span class="keep-chip"><i class="pi pi-star" aria-hidden="true"></i> Gardée</span> }
              </label>
            }
            <div class="merge-row">
              <input pInputText [(ngModel)]="reasons[gi]" placeholder="Motif (obligatoire), ex. : même société saisie deux fois"
                     aria-label="Motif de la fusion" />
              <hydra-button label="Fusionner" icon="link" kind="main" [busy]="merging() === gi" [disabled]="!reasons[gi]?.trim()" why="Écrivez le motif." (press)="merge(gi)" />
            </div>
          </div>
        }
      }
    </p-dialog>
  `,
    styles: [`
    .state { text-align: center; padding: 32px; color: var(--hy-ink-2); }
    .hint { font-size: var(--hy-text-s); color: var(--hy-ink-2); background: var(--hy-ground); border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); padding: 10px var(--hy-3); }
    .hint i { color: var(--hy-brand); margin-inline-end: 6px; }
    .group { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: var(--hy-3); margin-block-start: 12px; }
    .group-head { font-weight: 700; font-size: var(--hy-text-s); color: var(--hy-wait); margin-block-end: 8px; }
    .member { display: flex; gap: 10px; align-items: flex-start; padding: var(--hy-2); border-radius: var(--hy-r-s); cursor: pointer; }
    .member.keep { background: var(--hy-ok-soft); }
    .m-body { display: flex; flex-direction: column; gap: 2px; flex: 1; }
    .m-body small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .usage { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .keep-chip { font-size: var(--hy-text-s); font-weight: 700; color: var(--hy-ok); white-space: nowrap; }
    .merge-row { display: flex; gap: var(--hy-2); margin-block-start: 8px; }
    .merge-row input { flex: 1; }
  `]
})
export class PartyMergeDialogComponent {
  private partyService = inject(PartyService);
  private msgs = inject(MessageService);

  @Input() visible = false;
  @Output() visibleChange = new EventEmitter<boolean>();
  /** Emitted after a merge, so the list reloads. */
  @Output() merged = new EventEmitter<void>();

  groups = signal<PartyDuplicateGroup[]>([]);
  keep = signal<string[]>([]);
  loading = signal(false);
  error = signal(false);
  merging = signal<number | null>(null);
  reasons: string[] = [];

  load(): void {
    this.loading.set(true);
    this.error.set(false);
    this.partyService.duplicateReport().subscribe({
      next: groups => {
        this.groups.set(groups);
        // Default: keep the most used record of each group.
        this.keep.set(groups.map(g => [...g.members].sort((a, b) => used(b.usage) - used(a.usage))[0].id));
        this.reasons = groups.map(() => '');
        this.loading.set(false);
      },
      error: () => { this.loading.set(false); this.error.set(true); }
    });
  }

  setKeep(group: number, id: string): void {
    const k = [...this.keep()];
    k[group] = id;
    this.keep.set(k);
  }

  merge(group: number): void {
    const g = this.groups()[group];
    const keepId = this.keep()[group];
    const reason = this.reasons[group]?.trim();
    if (!g || !keepId || !reason) return;
    this.merging.set(group);
    this.partyService.mergeParties(keepId, g.members.map(m => m.id).filter(id => id !== keepId), reason)
      .subscribe(p => {
        this.merging.set(null);
        if (p) {
          this.msgs.add({ severity: 'success', summary: 'Tiers fusionnés', detail: p.name });
          this.merged.emit();
          this.load();
        }
      });
  }
}

function used(usage: Record<string, number>): number {
  return Object.values(usage ?? {}).reduce((s, n) => s + n, 0);
}
