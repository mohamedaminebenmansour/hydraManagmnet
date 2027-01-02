import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

interface Row { key: string; word: string; label: string; on: boolean }
interface Setting { columns: { key: string; label: string | null }[]; offered: { key: string; label: string }[]; own: boolean }

/** T377 (docs/modules/field/rapport-du-mois.md RM16): « Colonnes » of the reports: which ones, in which order, with which words. For the whole company. */
@Component({
  selector: 'app-report-columns',
  imports: [ButtonComponent, ErrorComponent, LoadingComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Colonnes des rapports" [(open)]="open">
      <p>Mettez-les dans l'ordre de votre fichier, avec vos mots. La page, le PDF et l'Excel suivent, pour toute l'entreprise.</p>
      @if (failed()) { <hydra-error text="Impossible de lire les colonnes." (retry)="show()" /> }
      @else if (rows().length) {
        <ol>@for (r of rows(); track r.key; let i = $index, first = $first, last = $last) {
          <li [class.off]="!r.on">
            <input type="checkbox" [id]="'rc-' + r.key" [checked]="r.on" [disabled]="must(r)" (change)="edit(i, { on: !r.on })" />
            <label [for]="'rc-' + r.key">{{ r.word }}</label>
            <input class="hy-input" type="text" maxlength="30" [attr.aria-label]="'Votre mot pour ' + r.word" [placeholder]="r.word" [value]="r.label" [disabled]="!r.on" (input)="edit(i, { label: $any($event.target).value })" />
            <button type="button" [attr.aria-label]="'Monter ' + r.word" [disabled]="first" (click)="move(i, -1)">↑</button>
            <button type="button" [attr.aria-label]="'Descendre ' + r.word" [disabled]="last" (click)="move(i, 1)">↓</button>
          </li> }
        </ol>
      } @else { <hydra-loading shape="small" /> }
      <div foot><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!ready()" why="Les colonnes arrivent." (press)="save()" /></div>
    </hydra-panel>
  `,
  styles: `
    p { margin: 0 0 var(--hy-3); color: var(--hy-ink-2); }
    ol { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: auto minmax(90px, 1fr) minmax(0, 1.4fr) auto auto; align-items: center; gap: var(--hy-2); }
    label { font-weight: 600; }
    .off label { color: var(--hy-ink-2); font-weight: 400; }
    input[type=checkbox] { width: 20px; height: 20px; accent-color: var(--hy-brand); }
    button { min-width: var(--hy-touch); min-height: var(--hy-touch); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font-size: var(--hy-text-l); cursor: pointer; }
    button:disabled { background: var(--hy-ground); color: var(--hy-ink-2); cursor: default; }
  `,
})
export class ReportColumnsComponent {
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly rows = signal<Row[]>([]);
  protected readonly ready = computed(() => this.rows().length > 0);

  show(): void {
    this.open.set(true);
    this.failed.set(false);
    this.rows.set([]);
    this.http.get<Setting>('/api/site-days/report/columns').subscribe({ next: s => this.fill(s), error: () => this.failed.set(true) });
  }

  /** The chosen ones in their order, then the others. */
  private fill(s: Setting): void {
    const word = (key: string) => s.offered.find(o => o.key === key)?.label ?? key;
    this.rows.set([...s.columns.map(c => ({ key: c.key, word: word(c.key), label: c.label ?? '', on: true })), ...s.offered.filter(o => !s.columns.some(c => c.key === o.key)).map(o => ({ key: o.key, word: o.label, label: '', on: false }))]);
  }

  protected must(r: Row): boolean { return r.key === 'ARTICLE' || r.key === 'DONE'; }
  protected edit(i: number, change: Partial<Row>): void { this.rows.update(all => all.map((r, n) => n === i ? { ...r, ...change } : r)); }
  protected move(i: number, by: number): void {
    this.rows.update(all => { const next = [...all]; [next[i], next[i + by]] = [next[i + by], next[i]]; return next; });
  }

  protected save(): void {
    this.busy.set(true);
    this.http.put<Setting>('/api/site-days/report/columns', this.rows().filter(r => r.on).map(r => ({ key: r.key, label: r.label.trim() || null }))).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Colonnes des rapports enregistrées' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Colonnes non enregistrées', detail: e?.error?.message ?? 'Réessayez.' }); },
    });
  }
}
