import { ChangeDetectionStrategy, Component, computed, inject, input, model, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { DialogModule } from 'primeng/dialog';
import { SelectModule } from 'primeng/select';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { AuthService } from '@app/core/auth.service';
import { BankService, serverCode, serverMessage } from '@app/core/services/bank.service';
import {
  BANK_FIELDS, BankImportResult, BankPreview, BankProfile, profileUsable,
} from '@app/core/models/bank.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type Step = 'file' | 'columns' | 'done';

/**
 * V1.2 (D140) — « Importer un relevé ». Choose the file; the first time for this bank account (or when the saved
 * columns do not fit) pick the columns above the first rows; HYDRA keeps them, so the next import is 1 click.
 * A statement that does not start where the previous one ended is refused; the gérant may import it anyway with
 * a reason (logged).
 */
@Component({
    selector: 'app-bank-import-dialog',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [LoadingComponent, ButtonComponent, FormsModule, DialogModule, SelectModule, InputNumberModule, InputTextModule],
    template: `
    <p-dialog header="Importer un relevé bancaire" [(visible)]="visible" [modal]="true"
              [style]="{ width: 'min(960px, 96vw)' }" (onHide)="reset()">
      @switch (step()) {
        @case ('file') {
          <p>Fichier exporté depuis la banque : Excel (.xlsx) ou CSV. Le fichier n'est pas conservé, seules les lignes.</p>
          <label class="bi-file">
            <i class="pi pi-upload" aria-hidden="true"></i>
            <span>{{ file()?.name || 'Choisir le fichier' }}</span>
            <input type="file" accept=".xlsx,.xls,.csv,.txt" (change)="pick($event)" />
          </label>
          @if (busy()) { <hydra-loading shape="small" text="Lecture…" /> }
          @if (error()) { <p class="bi-err" role="alert"><i class="pi pi-times-circle" aria-hidden="true"></i> {{ error() }}</p> }
        }
        @case ('columns') {
          @if (preview(); as pv) {
            <p>Indiquez les colonnes ({{ pv.rowCount }} lignes lues). HYDRA les gardera pour ce compte.</p>
            <div class="bi-pickers">
              <div class="bi-field">
                <label for="bi-header">Ligne des titres</label>
                <p-select inputId="bi-header" [options]="rowOptions()" optionLabel="label" optionValue="value"
                          [ngModel]="profile().headerRow" (ngModelChange)="set('headerRow', $event)" />
              </div>
              @for (f of fields; track f.key) {
                <div class="bi-field">
                  <label [for]="'bi-' + f.key">{{ f.label }} @if (f.required) { <span aria-hidden="true">*</span> }</label>
                  <p-select [inputId]="'bi-' + f.key" [options]="colOptions()" optionLabel="label" optionValue="value"
                            [ngModel]="profile()[f.key]" (ngModelChange)="set(f.key, $event)" [showClear]="true"
                            placeholder="—" />
                </div>
              }
            </div>
            @if (!usable()) {
              <p class="bi-warn"><i class="pi pi-info-circle" aria-hidden="true"></i>
                Il faut Date, Libellé et soit Montant, soit Débit et Crédit.</p>
            }
            @if (profile().balance == null) {
              <div class="bi-field">
                <label for="bi-opening">Solde de départ du relevé (sans colonne Solde)</label>
                <p-inputNumber locale="fr-FR" inputId="bi-opening" [(ngModel)]="openingBalance" mode="decimal"
                               [minFractionDigits]="0" [maxFractionDigits]="3" />
              </div>
            }
            <div class="bi-table" role="region" aria-label="Premières lignes du fichier" tabindex="0">
              <table>
                <thead><tr><th>#</th>@for (c of colIndexes(); track c) { <th>{{ colName(c) }}</th> }</tr></thead>
                <tbody>
                  @for (r of pv.rows; track $index) {
                    <tr [class.bi-head]="$index === profile().headerRow">
                      <td>{{ $index + 1 }}</td>
                      @for (c of colIndexes(); track c) { <td>{{ r[c] ?? '' }}</td> }
                    </tr>
                  }
                </tbody>
              </table>
            </div>
            @if (error()) {
              <p class="bi-err" role="alert"><i class="pi pi-times-circle" aria-hidden="true"></i> {{ error() }}</p>
              @if (gap() && isOwner()) {
                <div class="bi-field">
                  <label for="bi-reason">Importer quand même — motif (gérant, journalisé)</label>
                  <input id="bi-reason" pInputText [(ngModel)]="forceReason" maxlength="300" />
                </div>
              }
            }
          }
        }
        @case ('done') {
          @if (result(); as r) {
            <div class="bi-done">
              <p><i class="pi pi-check-circle" aria-hidden="true"></i>
                <strong>{{ r.linesRead }} lignes lues</strong> : {{ r.linesNew }} nouvelles, {{ r.linesSkipped }} déjà importées.</p>
              <p>{{ r.matched }} rapprochées automatiquement. <strong>{{ r.unexplained }} à expliquer</strong> sur ce compte.</p>
              @if (r.forced) { <p class="bi-warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Importé malgré l'écart de solde (journalisé).</p> }
            </div>
          }
        }
      }
      <ng-template pTemplate="footer">
        <hydra-button label="Fermer" kind="quiet" (press)="visible.set(false)" />
        @if (step() === 'columns') {
          @if (gap() && isOwner()) {
            <hydra-button label="Importer quand même" icon="late" kind="main" [busy]="busy()" [disabled]="!forceReason.trim()" why="Écrivez pourquoi vous importez malgré l'écart." (press)="run(true)" />
          }
          <hydra-button label="Importer" icon="upload" kind="main" [busy]="busy()" [disabled]="!usable()" why="Il manque une colonne." (press)="run(false)" />
        }
      </ng-template>
    </p-dialog>
  `,
    styles: [`
    .bi-file { display: inline-flex; gap: var(--hy-2); align-items: center; padding: 10px 14px; border: 1px dashed var(--hy-ink-2);
               border-radius: var(--hy-r-s); cursor: pointer; }
    .bi-file input { position: absolute; opacity: 0; width: 1px; height: 1px; }
    .bi-pickers { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: var(--hy-2); margin-bottom: 10px; }
    .bi-field { display: flex; flex-direction: column; gap: var(--hy-1); margin-bottom: var(--hy-2); }
    .bi-table { max-height: 300px; overflow: auto; border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); }
    .bi-table table { border-collapse: collapse; font-size: var(--hy-text-s); width: 100%; }
    .bi-table th, .bi-table td { border-bottom: 1px solid var(--hy-line); padding: var(--hy-1) 6px; text-align: start; white-space: nowrap; }
    .bi-table th { position: sticky; top: 0; background: var(--hy-ground); }
    .bi-head td { font-weight: 700; background: var(--hy-brand-soft); }
    .bi-err { color: var(--hy-bad); }
    .bi-warn { color: var(--hy-wait); }
    .bi-done i { color: var(--hy-ok); }
  `]
})
export class BankImportDialogComponent {
  potId = input.required<string>();
  visible = model(false);
  imported = output<BankImportResult>();

  private bank = inject(BankService);
  private auth = inject(AuthService);

  readonly fields = BANK_FIELDS;
  isOwner = computed(() => !!this.auth.me()?.isOwner);
  step = signal<Step>('file');
  file = signal<File | null>(null);
  preview = signal<BankPreview | null>(null);
  profile = signal<BankProfile>({ headerRow: 0, date: null, valueDate: null, label: null, debit: null, credit: null, amount: null, balance: null });
  result = signal<BankImportResult | null>(null);
  busy = signal(false);
  error = signal<string | null>(null);
  gap = signal(false);
  openingBalance: number | null = null;
  forceReason = '';

  usable = computed(() => profileUsable(this.profile()));
  colIndexes = computed(() => {
    const rows = this.preview()?.rows ?? [];
    const n = rows.reduce((m, r) => Math.max(m, r.length), 0);
    return Array.from({ length: n }, (_, i) => i);
  });
  colOptions = computed(() => this.colIndexes().map(c => ({ value: c, label: this.colName(c) })));
  rowOptions = computed(() => (this.preview()?.rows ?? []).map((_, i) => ({ value: i, label: 'Ligne ' + (i + 1) })));

  colName(c: number): string {
    const head = this.preview()?.rows[this.profile().headerRow]?.[c];
    return 'Col. ' + (c + 1) + (head ? ' · ' + head : '');
  }

  set(key: keyof BankProfile, value: number | null): void {
    this.profile.update(p => ({ ...p, [key]: value ?? (key === 'headerRow' ? 0 : null) }));
  }

  pick(ev: Event): void {
    const f = (ev.target as HTMLInputElement).files?.[0] ?? null;
    if (!f) return;
    this.file.set(f);
    this.busy.set(true);
    this.error.set(null);
    this.bank.preview(this.potId(), f).subscribe({
      next: pv => {
        this.busy.set(false);
        this.preview.set(pv);
        const p = pv.saved ?? pv.guessed;
        if (p) this.profile.set(p);
        // Saved columns that still fit: import at once (1 click after the first time).
        if (pv.saved && profileUsable(pv.saved)) this.run(false);
        else this.step.set('columns');
      },
      error: err => {
        this.busy.set(false);
        this.error.set(serverMessage(err, 'Fichier illisible.'));
      },
    });
  }

  run(force: boolean): void {
    const f = this.file();
    if (!f) return;
    this.busy.set(true);
    this.error.set(null);
    this.bank.importFile(this.potId(), f, this.profile(), this.openingBalance, force ? this.forceReason.trim() : null)
      .subscribe({
        next: r => {
          this.busy.set(false);
          this.result.set(r);
          this.step.set('done');
          this.imported.emit(r);
        },
        error: err => {
          this.busy.set(false);
          this.gap.set(serverCode(err) === 'BANK_OPENING_GAP');
          this.error.set(serverMessage(err, 'Import impossible.'));
          this.step.set('columns');
        },
      });
  }

  reset(): void {
    this.step.set('file');
    this.file.set(null);
    this.preview.set(null);
    this.result.set(null);
    this.error.set(null);
    this.gap.set(false);
    this.openingBalance = null;
    this.forceReason = '';
  }
}
