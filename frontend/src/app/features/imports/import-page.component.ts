import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { partyTypeVisual } from '@app/core/models/cash.model';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ImportPreview, ImportResult, ImportRow, LISTS, LOOKS, ListKind, count, ignoredText, shownState } from './import-words';

const PAGE = 50;
/** Questions shown at the same time; the next one takes the place of an answered one. */
const QUESTIONS = 5;

/** T82 (docs/modules/platform/import-excel.md): choose the file, look, confirm. Nothing is written before the last button. */
@Component({
  selector: 'app-import-page',
  imports: [ButtonComponent, ChoiceComponent, ErrorComponent, FileInputComponent, GridComponent, IconComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="w.title" [sub]="w.sub">
      <hydra-button action label="Retour à la liste" icon="narrow" [link]="w.back" />
      @if (result(); as r) {
        <section class="done" role="status">
          <h2><hydra-icon name="ok" /> {{ r.created ? say(r.created) + (r.created < 2 ? ' créé' : ' créés') : 'Rien à créer' }}</h2>
          @if (r.already) { <p>{{ r.already }} {{ r.already < 2 ? 'ligne déjà là' : 'lignes déjà là' }} : rien n'a changé pour {{ r.already < 2 ? 'elle' : 'elles' }}.</p> }
          @if (r.leftOut) { <p>{{ r.leftOut }} {{ r.leftOut < 2 ? 'ligne reste' : 'lignes restent' }} à corriger dans votre fichier. Importez-le de nouveau : les autres lignes ne seront pas créées deux fois.</p> }
          <div class="row"><hydra-button label="Voir la liste" icon="open" kind="main" [link]="w.back" /><hydra-button label="Importer un autre fichier" icon="redo" (press)="again()" /></div>
        </section>
      } @else {
        <section class="file">
          @if (kind === 'parties') {
            <div><strong>Si le fichier ne dit pas le type, ce sont des…</strong><hydra-choice label="Type quand le fichier ne le dit pas" [options]="types" [(value)]="type" /></div>
          }
          <hydra-file-input inputId="im-file" kind="sheet" [(file)]="file" />
          @if (!preview()) {
            <p class="hint"><hydra-icon name="info" /> Une ligne par {{ w.one }}, avec les titres en haut. HYDRA montre tout avant de créer quoi que ce soit.</p>
            <hydra-button label="Télécharger le modèle" icon="export" kind="quiet" (press)="model()" />
          }
        </section>
        @if (failed()) { <hydra-error [text]="failed()" (retry)="read()" /> }
        @if (busy() === 'read') { <p role="status">Lecture du fichier…</p> }
        @if (preview(); as p) {
          <p class="hint"><hydra-icon name="info" /> <span>Lu dans votre fichier : {{ mapping() }}. {{ ignored() }}</span></p>
          @if (asked().length) {
            <section class="ask" aria-labelledby="im-q">
              <h2 id="im-q">{{ asked().length === 1 ? '1 ligne à vérifier' : asked().length + ' lignes à vérifier' }}</h2>
              @for (r of asked().slice(0, questions); track r.line) {
                <div class="card">
                  <p><strong>{{ r.values['name'] }}</strong><span>Ligne {{ r.line }}. {{ r.note }}</span></p>
                  <div class="row"><hydra-button label="C'est le même" icon="ok" (press)="answer(r, false)" /><hydra-button label="Créer quand même" icon="add" (press)="answer(r, true)" /></div>
                </div>
              }
            </section>
          }
          <div class="tabs" role="group" aria-label="Montrer">
            @for (t of tabs(); track t.key) { <button type="button" [class.on]="t.key === only()" [attr.aria-pressed]="t.key === only()" (click)="only.set(t.key); page.set(0)">{{ t.label }} <b>{{ t.n }}</b></button> }
          </div>
          <hydra-grid [columns]="columns" [rows]="rows()" [total]="shown().length" [page]="page()" [size]="size" [statusVisual]="look" emptyText="Aucune ligne."
                      (pageChange)="page.set($event)" />
          @if (refused()) { <p class="bad" role="alert"><hydra-icon name="late" /> {{ refused() }}</p> }
          <div class="foot">
            <span>{{ asked().length ? 'Répondez d\\'abord aux lignes à vérifier.' : toCreate() ? 'Rien n\\'est encore créé.' : 'Aucune ligne à créer dans ce fichier.' }}</span>
            <hydra-button [label]="'Créer ' + say(toCreate())" icon="approve" kind="main" [busy]="busy() === 'run'" [disabled]="!toCreate() || asked().length > 0" [why]="asked().length ? 'Répondez aux lignes à vérifier.' : 'Aucune ligne nouvelle.'" (press)="run()" />
          </div>
        }
      }
    </hydra-page>
  `,
  styles: `
    section { display: grid; gap: var(--hy-3); margin-bottom: var(--hy-4); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; }
    .file { max-width: 640px; }
    .file > div { display: grid; gap: var(--hy-2); }
    .file hydra-button { justify-self: start; }
    .hint { display: flex; align-items: baseline; gap: var(--hy-2); margin-bottom: var(--hy-4); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .file .hint { margin: 0; }
    .row { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .done { padding: var(--hy-5); border-radius: var(--hy-r-l); background: var(--hy-ok-soft); }
    .done hydra-icon { color: var(--hy-ok); }
    .ask { padding: var(--hy-4); border-radius: var(--hy-r-l); background: var(--hy-wait-soft); }
    .card { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border-radius: var(--hy-r); background: var(--hy-surface); }
    .card p { display: grid; flex: 1 1 260px; overflow-wrap: anywhere; }
    .card span { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .tabs { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-bottom: var(--hy-3); }
    .tabs button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 500 var(--hy-text)/1 var(--hy-font); cursor: pointer; }
    .tabs .on { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .tabs button:focus-visible { outline: 3px solid var(--hy-focus); }
    .bad { margin-top: var(--hy-3); color: var(--hy-bad); font-weight: 600; }
    .foot { display: flex; flex-wrap: wrap; align-items: center; justify-content: flex-end; gap: var(--hy-3); margin-top: var(--hy-4); }
    .foot span { color: var(--hy-ink-2); }
  `,
})
export class ImportPageComponent implements Unsaved {
  private readonly http = inject(HttpClient);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly kind = (inject(ActivatedRoute).snapshot.data['list'] ?? 'parties') as ListKind;
  protected readonly w = LISTS[this.kind];
  protected readonly size = PAGE;
  protected readonly questions = QUESTIONS;
  protected readonly types: ChoiceOption[] = [{ value: 'SUPPLIER', label: 'Fournisseurs', icon: 'buy' }, { value: 'SUB', label: 'Sous-traitants', icon: 'work' }, { value: 'OTHER', label: 'Autres', icon: 'person' }];
  protected readonly columns: GridColumn[] = [{ key: 'name', label: 'Nom', sub: 'about' }, { key: 'state', label: 'Résultat', kind: 'status', card: 'state' }, ...this.w.columns];

  protected readonly type = signal('SUPPLIER');
  protected readonly file = signal<File | null>(null);
  protected readonly preview = signal<ImportPreview | null>(null);
  protected readonly answers = signal<Record<number, boolean>>({});
  protected readonly only = signal('ALL');
  protected readonly page = signal(0);
  protected readonly busy = signal<'' | 'read' | 'run'>('');
  protected readonly failed = signal('');
  protected readonly refused = signal('');
  protected readonly result = signal<ImportResult | null>(null);
  protected readonly look = (s: string) => LOOKS[s];
  protected readonly say = (n: number) => count(n, this.w);

  /** Each line with the state the person sees now. */
  private readonly all = computed(() => (this.preview()?.rows ?? []).map(r => ({ r, state: shownState(r, this.answers()[r.line]) })));
  protected readonly asked = computed(() => this.all().filter(x => x.state === 'SIMILAR').map(x => x.r));
  protected readonly toCreate = computed(() => this.all().filter(x => x.state === 'NEW').length);
  protected readonly shown = computed(() => this.only() === 'ALL' ? this.all() : this.all().filter(x => x.state === this.only()));
  protected readonly rows = computed(() => this.shown().slice(this.page() * PAGE, (this.page() + 1) * PAGE).map(({ r, state }) => ({
    ...r.values, id: r.line, name: r.values['name'] || '(sans nom)', about: `Ligne ${r.line}${r.note ? ' · ' + r.note : ''}`, state,
    typeText: this.types.some(t => t.value === r.values['type']) ? partyTypeVisual(r.values['type']).label : r.values['type'] }) as Record<string, unknown>));
  protected readonly tabs = computed(() => [{ key: 'ALL', label: 'Toutes les lignes', n: this.all().length },
    ...Object.entries(LOOKS).map(([key, l]) => ({ key, label: l.label, n: this.all().filter(x => x.state === key).length })).filter(t => t.n > 0)]);
  protected readonly mapping = computed(() => Object.entries(this.preview()!.columns).map(([title, as]) => title === as ? as : `${title} (${as})`).join(', '));
  protected readonly ignored = computed(() => ignoredText(this.preview()!.ignored));

  constructor() {
    effect(() => { this.file(); this.type(); untracked(() => this.read()); });
  }

  dirty(): boolean { return Object.keys(this.answers()).length > 0 && !this.result(); }

  protected answer(r: ImportRow, create: boolean): void { this.answers.update(a => ({ ...a, [r.line]: create })); }

  protected read(): void {
    const f = this.file();
    this.preview.set(null);
    this.answers.set({});
    this.only.set('ALL');
    this.page.set(0);
    this.failed.set('');
    this.refused.set('');
    if (!f) return;
    const body = new FormData();
    body.append('file', f);
    if (this.kind === 'parties') body.append('type', this.type());
    this.busy.set('read');
    this.http.post<ImportPreview>(this.w.api + '/preview', body).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.busy.set(''); if (f === this.file()) this.preview.set(p); },
      error: (e: HttpErrorResponse) => { this.busy.set(''); this.failed.set(e.error?.message ?? 'Impossible de lire ce fichier.'); },
    });
  }

  protected run(): void {
    this.busy.set('run');
    this.refused.set('');
    const lines = this.preview()!.rows.map(r => ({ line: r.line, values: r.values, create: this.answers()[r.line] ?? null }));
    this.http.post<ImportResult>(this.w.api, { fileName: this.file()!.name, type: this.type(), lines }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => { this.busy.set(''); this.result.set(r); },
      error: (e: HttpErrorResponse) => { this.busy.set(''); this.refused.set((e.error?.message ?? 'Rien n\'a été créé.') + ' Aucune ligne n\'a été créée.'); },
    });
  }

  protected again(): void { this.result.set(null); this.file.set(null); }

  protected model(): void {
    this.http.get(this.w.api + '/template', { responseType: 'blob' }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, this.w.model);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
      },
      error: () => this.failed.set('Impossible de télécharger le modèle.'),
    });
  }
}
