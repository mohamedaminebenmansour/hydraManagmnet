import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputNumberModule } from 'primeng/inputnumber';
import { SelectModule } from 'primeng/select';
import { serverMessage } from '@app/core/services/bank.service';
import { CostService } from '@app/core/services/cost.service';
import { ProjectService } from '@app/core/services/project.service';
import { formatAmount } from '@app/core/models/cash.model';
import {
  COST_NATURES, CostKeyState, CostOptions, CostShare, DraftShare, keyProblem, natureLabel, placeLabel, splitEqually, toDraft, toRequest,
} from '@app/core/models/cost.model';

const NO_LOT = [
  { value: 'SITE', label: 'Frais de chantier (installation, gardiennage…)' },
  { value: 'OUT', label: 'Hors bordereau' },
];

/**
 * V1.7 (D147) — « Imputer »: where an expense belongs and what it is. One line is the usual case; « Partager » cuts it
 * between lots or chantiers. The last key of the same supplier is proposed, one click to take it.
 */
@Component({
    selector: 'app-cost-key-dialog',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [FormsModule, ButtonModule, DialogModule, InputNumberModule, SelectModule],
    template: `
    <p-dialog header="Imputer la dépense" [(visible)]="visible" [modal]="true" [style]="{ width: 'min(680px, 96vw)' }">
      @if (state(); as s) {
        <p class="who">
          <strong>{{ s.projectName }}</strong>@if (s.amount != null) { — {{ fmt(s.amount) }} }
        </p>
        @if (s.suggestion.length) {
          <div class="hint">
            <span><i class="pi pi-lightbulb" aria-hidden="true"></i> Dernière fois avec ce fournisseur : {{ words(s.suggestion) }}</span>
            <button pButton type="button" label="Reprendre" icon="pi pi-check" size="small" [outlined]="true" (click)="take(s.suggestion)"></button>
          </div>
        }
        @for (l of lines(); track $index; let i = $index) {
          <fieldset class="line">
            <legend>{{ lines().length > 1 ? 'Part ' + (i + 1) : 'Imputation' }}</legend>
            <div class="grid">
              @if (lines().length > 1) {
                <div class="field">
                  <label [for]="'ck-p' + i">Chantier</label>
                  <p-select [inputId]="'ck-p' + i" [options]="carriers()" optionLabel="name" optionValue="id" [ngModel]="l.projectId"
                            (ngModelChange)="setProject(i, $event)" [filter]="true" appendTo="body" styleClass="w-100" />
                </div>
              }
              @if (!isSiege(l.projectId)) {
                <div class="field">
                  <label [for]="'ck-w' + i">Lot <span class="req">*</span></label>
                  <p-select [inputId]="'ck-w' + i" [options]="places(l.projectId)" optionLabel="label" optionValue="value" [ngModel]="l.where"
                            (ngModelChange)="patch(i, { where: $event, articleKey: null })" placeholder="Choisir un lot"
                            [filter]="true" appendTo="body" styleClass="w-100" />
                </div>
                @if (articles(l); as arts) {
                  @if (arts.length) {
                    <div class="field wide">
                      <label [for]="'ck-a' + i">Article <small>(facultatif)</small></label>
                      <p-select [inputId]="'ck-a' + i" [options]="arts" optionLabel="label" optionValue="key" [ngModel]="l.articleKey"
                                (ngModelChange)="patch(i, { articleKey: $event })" placeholder="Tout le lot" [showClear]="true"
                                [filter]="true" appendTo="body" styleClass="w-100" />
                    </div>
                  }
                }
              }
              <div class="field">
                <label [for]="'ck-n' + i">Nature <span class="req">*</span></label>
                <p-select [inputId]="'ck-n' + i" [options]="natures" optionLabel="label" optionValue="value" [ngModel]="l.nature"
                          (ngModelChange)="patch(i, { nature: $event })" placeholder="Choisir une nature" appendTo="body" styleClass="w-100" />
              </div>
              @if (lines().length > 1) {
                <div class="field">
                  <label [for]="'ck-%' + i">Part (%)</label>
                  <p-inputnumber locale="fr-FR" [inputId]="'ck-%' + i" [ngModel]="l.percent" (ngModelChange)="patch(i, { percent: $event })" mode="decimal"
                                 [maxFractionDigits]="6" [min]="0" [max]="100" styleClass="w-100" />
                  @if (s.amount != null && l.percent) { <small>soit {{ fmt(s.amount * l.percent / 100) }}</small> }
                </div>
                <button pButton type="button" label="Retirer" icon="pi pi-trash" size="small" severity="danger" [text]="true"
                        (click)="remove(i)"></button>
              }
            </div>
          </fieldset>
        }
        <button pButton type="button" label="Partager entre plusieurs lots ou chantiers" icon="pi pi-plus" size="small" [text]="true"
                (click)="add()"></button>
        @if (problem(); as p) { <p class="warn"><i class="pi pi-info-circle" aria-hidden="true"></i> {{ p }}</p> }
        <div class="actions">
          <p-button label="Fermer" severity="secondary" [text]="true" (onClick)="visible.set(false)" />
          <p-button label="Enregistrer" icon="pi pi-check" [loading]="busy()" [disabled]="!!problem()" (onClick)="save(s)" />
        </div>
      }
    </p-dialog>
  `,
    styles: [`
    .who { margin: 0 0 12px; }
    .hint { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; margin-bottom: 12px;
            padding: 10px 12px; background: #f0fdfa; border: 1px solid #99f6e4; border-radius: 8px; color: #115e59; }
    .line { border: 1px solid #e2e8f0; border-radius: 10px; padding: 8px 12px 4px; margin: 0 0 10px; min-width: 0; }
    .line legend { font-size: 13px; font-weight: 700; color: #475569; padding: 0 6px; }
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; align-items: end; }
    .wide { grid-column: 1 / -1; }
    .field { display: flex; flex-direction: column; gap: 4px; margin-bottom: 10px; min-width: 0; }
    .field label { font-size: 13px; font-weight: 600; color: #475569; }
    .field small { color: #64748b; }
    .req { color: #dc2626; }
    .warn { color: #b45309; margin: 8px 0; }
    .actions { display: flex; justify-content: flex-end; gap: 8px; margin-top: 8px; }
    :host ::ng-deep .w-100 { width: 100%; }
    @media (max-width: 560px) { .grid { grid-template-columns: 1fr; } }
  `]
})
export class CostKeyDialogComponent {
  private costs = inject(CostService);
  private projects = inject(ProjectService);
  private msgs = inject(MessageService);

  state = input<CostKeyState | null>(null);
  visible = model(false);
  saved = output<CostKeyState>();

  readonly natures = COST_NATURES;
  readonly fmt = (a: number) => formatAmount(a);
  carriers = signal<{ id: string; name: string; kind?: string }[]>([]);
  lines = signal<DraftShare[]>([]);
  busy = signal(false);
  private options = signal<Record<string, CostOptions>>({});
  private placesOf = computed(() => Object.fromEntries(Object.values(this.options()).map(o =>
    [o.projectId, [...o.lots.map(l => ({ value: `LOT:${l.name}`, label: l.name })), ...NO_LOT]])));

  readonly isSiege = (projectId: string): boolean => projectId === this.state()?.projectId
    ? this.state()?.projectKind === 'SIEGE'
    : this.carriers().find(c => c.id === projectId)?.kind === 'SIEGE';
  problem = computed(() => keyProblem(this.lines(), this.isSiege));

  constructor() {
    effect(() => {
      const s = this.state();
      if (!this.visible() || !s) return;
      untracked(() => {
        this.lines.set(s.shares.length ? s.shares.map(toDraft)
          : [{ projectId: s.projectId, where: null, articleKey: null, nature: s.nature, percent: 100 }]);
        for (const id of new Set([s.projectId, ...s.shares.map(x => x.projectId)])) this.loadOptions(id, true);
        if (!this.carriers().length) {
          this.projects.carriers().subscribe({ next: c => this.carriers.set(c), error: () => this.carriers.set([]) });
        }
      });
    }, { allowSignalWrites: true });
  }

  words(shares: CostShare[]): string {
    return shares.map(x => `${placeLabel(x.place, x.lot)}${x.article ? ' · ' + x.article : ''} (${natureLabel(x.nature)})`
      + (shares.length > 1 ? ` ${x.percent.toLocaleString('fr-FR')} %` : '')).join(', ');
  }

  take(shares: CostShare[]): void {
    this.lines.set(shares.map(toDraft));
  }

  places(projectId: string): { value: string; label: string }[] {
    return this.placesOf()[projectId] ?? NO_LOT;
  }

  articles(l: DraftShare): { key: string; label: string }[] {
    if (!l.where?.startsWith('LOT:')) return [];
    return this.options()[l.projectId]?.lots.find(x => x.name === l.where!.slice(4))?.articles ?? [];
  }

  patch(i: number, change: Partial<DraftShare>): void {
    this.lines.update(all => all.map((l, n) => (n === i ? { ...l, ...change } : l)));
  }

  setProject(i: number, projectId: string): void {
    if (projectId === this.lines()[i]?.projectId) return;      // the picker also emits when it appears: keep the lot
    this.patch(i, { projectId, where: null, articleKey: null });
    this.loadOptions(projectId);
  }

  add(): void {
    const s = this.state();
    if (!s) return;
    this.equal([...this.lines(), { projectId: s.projectId, where: null, articleKey: null, nature: this.lines()[0]?.nature ?? null, percent: 0 }]);
  }

  remove(i: number): void {
    this.equal(this.lines().filter((_, n) => n !== i));
  }

  save(s: CostKeyState): void {
    if (this.problem()) return;
    this.busy.set(true);
    this.costs.saveKey(s.kind, s.id, toRequest(this.lines(), this.isSiege)).subscribe({
      next: r => {
        this.busy.set(false);
        this.visible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Dépense imputée', detail: 'Les coûts par lot sont à jour.' });
        this.saved.emit(r);
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Imputation impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }

  private equal(lines: DraftShare[]): void {
    const parts = splitEqually(lines.length);
    this.lines.set(lines.map((l, i) => ({ ...l, percent: parts[i] })));
  }

  private loadOptions(projectId: string, again = false): void {
    if (this.options()[projectId] && !again) return;
    this.costs.options(projectId).subscribe({
      next: o => {
        // T91: a stopped article is only shown when this document already names it.
        const mine = new Set(this.state()?.shares.map(x => x.articleKey));
        const lots = o.lots.map(l => ({ ...l, articles: l.articles.filter(a => !a.stopped || mine.has(a.key)) }));
        this.options.update(all => ({ ...all, [projectId]: { ...o, lots } }));
      },
      error: err => this.msgs.add({ severity: 'error', summary: 'Lots non chargés', detail: serverMessage(err, 'Réessayez.') }),
    });
  }
}
