import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { AskService } from '@app/shared/ui/ask.service';
import { ControleService, ImportResult, CtlImport } from '@app/core/services/controle.service';
import { ControleStore } from './controle.store';

/**
 * ControleImportComponent — CTL_IMPORT only (route guard handles permission).
 *
 * Explanation, plain native file input (accept .xlsx and .json), « Importer » button with
 * a question first, result display, errors, last 10 imports, store.reload() after success.
 */
@Component({
    selector: 'app-controle-import',
    imports: [FormsModule],
    template: `
    <div>
      <h1>Importer le fichier de caisse</h1>
      <p class="lead">L'archive du fichier Excel de caisse. Les justificatifs et validations déjà saisis sont gardés.</p>
    </div>

    <div class="card">
      <h2>Étapes</h2>
      <ol class="steps">
        <li>Choisissez le fichier Excel Caisse des projets (.xlsx).</li>
        <li>Cliquez « Importer ».</li>
      </ol>
      <p class="muted">Un export JSON de <code>convert.py</code> est aussi accepté. Les justificatifs et validations déjà saisis sont gardés.</p>

      <div class="upload">
        <label for="ctl-file" (click)="onLabelClick()">Fichier à importer (.json ou .xlsx)</label>
        <input id="ctl-file" type="file" accept=".json,.xlsx" (change)="onFilePick($event)" />
        @if (selectedFile()) {
          <span class="filename">{{ selectedFile()!.name }} ({{ (selectedFile()!.size / 1024).toFixed(0) }} Ko)</span>
        }
      </div>

      @if (selectedFile()) {
        <div>
          <button type="button" class="ctl-btn primary" [disabled]="importing()" (click)="confirmImport()">
            {{ importing() ? 'Import en cours…' : 'Importer' }}
          </button>
        </div>
      }
    </div>

    <!-- Result -->
    @if (result()) {
      <div class="card result">
        <h2>Import réussi</h2>
        <div class="result-grid">
          <div><span>Lignes de caisse</span><b>{{ result()!.lines }}</b></div>
          <div><span>Lignes sous-traitants</span><b>{{ result()!.stLines }}</b></div>
          <div><span>Comptes</span><b>{{ result()!.accounts }}</b></div>
        </div>
        @if (result()!.orphanJustifications > 0) {
          <div class="banner warn">
            {{ result()!.orphanJustifications }} justificatif(s) ne correspondent plus à aucune ligne (ligne modifiée dans l'Excel).
          </div>
        }
      </div>
    }

    <!-- Error -->
    @if (error()) {
      <div class="card error">
        <h2>Échec de l'import</h2>
        <p class="err-msg">{{ errorMsg() }}</p>
        @if (errorProblems().length > 0) {
          <ul class="problems">
            @for (p of errorProblems(); track p) { <li>{{ p }}</li> }
          </ul>
        }
      </div>
    }

    <!-- Import history -->
    <div class="card">
      <h2>Historique des imports</h2>
      @if (history().length === 0) {
        <p class="muted">Aucun import pour le moment.</p>
      } @else {
        <div class="ctl-tw">
          <table>
            <thead>
              <tr>
                <th>Date</th>
                <th>Fichier</th>
                <th>Par</th>
                <th class="num">Lignes</th>
                <th class="num">ST</th>
              </tr>
            </thead>
            <tbody>
              @for (imp of history(); track imp.id) {
                <tr>
                  <td>{{ formatDate(imp.importedAt) }}</td>
                  <td>{{ imp.sourceName }}</td>
                  <td>{{ imp.importerName ?? '—' }}</td>
                  <td class="num">{{ imp.lineCount }}</td>
                  <td class="num">{{ imp.stLineCount }}</td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }
    </div>
  `,
    styles: [`
    .upload label { font-size: var(--hy-text); font-weight: 600; }
    .ctl-btn { font: inherit; font-size: var(--hy-text-s); font-weight: 600; border-radius: var(--hy-r-s);
      padding: 7px 14px; border: 1px solid var(--ctl-line);
      background: var(--ctl-panel); color: var(--ctl-ink); cursor: pointer; }
    .ctl-btn.primary { background: var(--ctl-accent); color: var(--hy-on-brand); border-color: var(--ctl-accent); }
    .ctl-btn:disabled { background: var(--hy-ground); border-color: var(--hy-line); color: var(--hy-ink-2); cursor: default; }
    h1 { font-size: var(--hy-title); margin: 0 0 var(--hy-1); color: var(--ctl-ink); letter-spacing: -.015em; }
    .lead { color: var(--ctl-muted); max-width: 80ch; font-size: var(--hy-text); margin: 0; }
    .muted { color: var(--ctl-muted); }
    .num { font-family: var(--ctl-font-num); font-variant-numeric: tabular-nums; }
    .card { background: var(--ctl-panel); border: 1px solid var(--ctl-line);
      border-radius: var(--ctl-radius, 10px); padding: var(--hy-4); display: flex; flex-direction: column;
      gap: var(--hy-3); min-width: 0; }
    h2 { font-size: var(--hy-text); margin: 0; }
    .steps { margin: 0; padding-left: 20px; font-size: var(--hy-text); line-height: 1.8; }
    .steps code { background: var(--ctl-panel-2); padding: 1px 6px; border-radius: 4px;
      font-family: var(--ctl-font-num); font-size: var(--hy-text-s); }
    .upload { display: flex; gap: var(--hy-3); align-items: center; flex-wrap: wrap; }
    .filename { font-size: var(--hy-text-s); color: var(--ctl-muted); }
    .result-grid { display: grid; gap: var(--hy-3); grid-template-columns: repeat(auto-fit, minmax(min(100%, 160px), 1fr)); }
    .result-grid div { background: var(--ctl-panel-2); border-radius: var(--hy-r-s); padding: 10px 14px; }
    .result-grid span { display: block; font-size: var(--hy-text-s); color: var(--ctl-muted); }
    .result-grid b { display: block; font-family: var(--ctl-font-num); font-weight: 500; font-size: var(--hy-title);
      font-variant-numeric: tabular-nums; }
    .banner { border-radius: var(--hy-r-s); padding: 10px 14px; font-size: var(--hy-text-s); }
    .banner.warn { background: var(--ctl-warn-soft); color: var(--ctl-warn); }
    .error { border-color: var(--ctl-bad); }
    .err-msg { color: var(--ctl-bad); font-weight: 600; margin: 0; }
    .problems { margin: var(--hy-2) 0 0; padding-left: 20px; font-size: var(--hy-text-s); color: var(--ctl-ink); }
    .problems li { margin-bottom: var(--hy-1); }
    .ctl-tw { overflow-x: auto; border: 1px solid var(--ctl-line);
      border-radius: var(--ctl-radius, 10px); background: var(--ctl-panel); }
    table { border-collapse: collapse; width: 100%; font-size: var(--hy-text-s); }
    th { text-align: left; font-weight: 600; color: var(--ctl-muted); font-size: var(--hy-text-s);
      padding: var(--hy-2) 10px; border-bottom: 1px solid var(--ctl-line);
      background: var(--ctl-panel-2); white-space: nowrap; }
    th.num, td.num { font-family: var(--ctl-font-num); font-variant-numeric: tabular-nums;
      text-align: right; white-space: nowrap; }
    td { padding: var(--hy-2) 10px; border-bottom: 1px solid var(--ctl-line); }
    tr:last-child td { border-bottom: 0; }
    @media (max-width: 400px) { .result-grid { grid-template-columns: 1fr; } }
  `]
})
export class ControleImportComponent implements OnInit, OnDestroy {
  private api = inject(ControleService);
  private store = inject(ControleStore);
  private msgs = inject(MessageService);
  private asker = inject(AskService);

  protected selectedFile = signal<File | null>(null);
  protected importing = signal(false);
  protected result = signal<ImportResult | null>(null);
  protected error = signal(false);
  protected errorMsg = signal('');
  protected errorProblems = signal<string[]>([]);
  protected history = signal<CtlImport[]>([]);

  // DEBUG [CTL-IMPORT]: logs what is really under the mouse, to find an element covering the picker
  private readonly debugClick = (e: MouseEvent): void => {
    const under = document.elementFromPoint(e.clientX, e.clientY) as HTMLElement | null;
    const t = e.target as HTMLElement | null;
    console.log('[CTL-IMPORT] click', {
      under: under ? { tag: under.tagName, id: under.id, cls: String(under.className) } : null,
      target: t ? { tag: t.tagName, cls: String(t.className) } : null,
    });
  };

  ngOnInit(): void {
    console.log('[CTL-IMPORT] page ready');
    document.addEventListener('click', this.debugClick, true);
    this.loadHistory();
  }

  ngOnDestroy(): void {
    document.removeEventListener('click', this.debugClick, true);
  }

  onLabelClick(): void {
    console.log('[CTL-IMPORT] label clicked');
  }

  loadHistory(): void {
    this.api.imports().subscribe({
      next: (rows) => this.history.set(rows ?? []),
      error: () => this.history.set([]),
    });
  }

  onFilePick(event: Event): void {
    const input = event.target as HTMLInputElement;
    if (!input.files || input.files.length === 0) {
      console.log('[CTL-IMPORT] no file');
      return;
    }
    const f = input.files[0];
    console.log('[CTL-IMPORT] file picked', { name: f.name, size: f.size, type: f.type });
    this.selectedFile.set(f);
    // Reset so choosing the same file again fires (change)
    input.value = '';
    // Clear previous result/error
    this.result.set(null);
    this.error.set(false);
    this.errorProblems.set([]);
  }

  async confirmImport(): Promise<void> {
    const file = this.selectedFile();
    if (!file) return;
    console.log('[CTL-IMPORT] confirm shown');
    const ok = await this.asker.ask({ title: 'Remplacer les lignes ?', text: 'Les lignes actuelles sont remplacées par ce fichier. Les justificatifs sont gardés.', yes: 'Remplacer' });
    console.log('[CTL-IMPORT] confirm result', ok);
    if (ok) {
      console.log('[CTL-IMPORT] confirm accepted');
      this.doImport(file);
    }
  }

  private doImport(file: File): void {
    console.log('[CTL-IMPORT] import start', file.name);
    this.importing.set(true);
    this.error.set(false);
    this.result.set(null);
    this.api.importFile(file).subscribe({
      next: (r) => {
        // importFile() returns the body only; a success means HTTP 2xx
        console.log('[CTL-IMPORT] import ok (2xx)', r);
        this.importing.set(false);
        this.result.set(r);
        this.error.set(false);
        this.msgs.add({ severity: 'success', summary: 'Import réussi',
          detail: `${r.lines} lignes, ${r.stLines} lignes sous-traitants.` });
        // Reload the store so every page sees the new data
        this.store.reload();
        this.loadHistory();
      },
      error: (err) => {
        console.log('[CTL-IMPORT] import error', err?.status, err?.error);
        this.importing.set(false);
        this.error.set(true);
        const code = err?.error?.code;
        if (code === 'IMPORT_INVALID') {
          this.errorMsg.set(err?.error?.message ?? 'Le fichier contient des erreurs.');
          this.errorProblems.set(err?.error?.problems ?? []);
        } else if (code === 'IMPORT_FORMAT' || code === 'IMPORT_NAMES') {
          // for an .xlsx, the server names the missing sheet or the missing names file
          this.errorMsg.set(err?.error?.message ?? "Le fichier n'est pas un export valide de convert.py.");
          this.errorProblems.set([]);
        } else if (code === 'IMPORT_TOO_LARGE') {
          this.errorMsg.set('Le fichier dépasse 20 Mo.');
          this.errorProblems.set([]);
        } else {
          this.errorMsg.set(err?.error?.message ?? 'Import impossible.');
          this.errorProblems.set([]);
        }
      },
    });
  }

  formatDate(iso: string): string {
    if (!iso) return '—';
    const d = new Date(iso);
    return d.toLocaleString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
  }
}
