import { ChangeDetectionStrategy, Component, ElementRef, DestroyRef, computed, inject, input, signal, viewChild } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';
import { Subject, catchError, debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { Found, Place, searchPages } from '@app/core/modules/places';
import { recentPages } from '@app/core/recent-pages';
import { ProjectService } from '@app/core/services/project.service';
import { IconComponent } from '@app/shared/ui/icon.component';

const MAX = 9;
/** The rest is for the server: one letter says nothing. */
const LEAST = 2;
/** What the server found: a record, with the address of its page. */
interface Hit { kind: string; label: string; detail: string | null; path: string }

/**
 * « Ctrl K »: go to a page or a chantier by typing a few letters. The old names work too (« Trésorerie » → Argent),
 * and only what the person may open is listed.
 * T242: a number, a name or an amount finds the record itself. T243: before a word is typed, the last pages opened here.
 */
@Component({
  selector: 'app-page-finder',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown)': 'shortcut($event)' },
  template: `
    <button type="button" class="seek" (click)="show()"><hydra-icon name="search" /><span>Chercher…</span><kbd>Ctrl K</kbd></button>
    <dialog #box aria-label="Chercher" (click)="beside($event)" (close)="open.set(false)">
      @if (open()) {
        <div class="field">
          <hydra-icon name="search" />
          <input #field type="text" role="combobox" aria-label="Page, chantier, numéro, nom ou montant" aria-expanded="true" aria-controls="finder-list" autocomplete="off"
                 [attr.aria-activedescendant]="results().length ? 'finder-' + at() : null"
                 placeholder="Page, numéro, nom, montant…" [value]="query()" (input)="type(field.value)" (keydown)="keys($event)" />
        </div>
        @if (!query().trim() && recents().length) { <h2>Dernières pages ouvertes</h2> }
        <div id="finder-list" role="listbox" aria-label="Résultats">
          @for (r of results(); track r.path; let i = $index) {
            <div role="option" [id]="'finder-' + i" [class.on]="i === at()" [attr.aria-selected]="i === at()" (click)="go(r)">
              <strong>{{ r.label }}</strong><em>{{ r.detail }}</em>
            </div>
          }
        </div>
        @if (searching()) { <p role="status">Recherche…</p> }
        @else if (failed()) { <p role="alert">La recherche des fiches ne répond pas. Les pages restent trouvées.</p> }
        @else if (!results().length) { <p role="status">Rien ne porte ce nom, ce numéro ni ce montant, ou vous n'y avez pas accès.</p> }
      }
    </dialog>
  `,
  styles: `
    .seek { display: flex; align-items: center; gap: var(--hy-2); width: 100%; min-height: var(--hy-touch); padding: 0 var(--hy-3);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-ground); color: var(--hy-ink-2);
      font: 500 var(--hy-text)/1.3 var(--hy-font); cursor: pointer; }
    .seek span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
    .seek:hover { border-color: var(--hy-field-line); }
    :focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    kbd { margin-left: auto; padding: 0 6px; border: 1px solid var(--hy-line); border-radius: 6px; background: var(--hy-surface);
      font: 500 var(--hy-text-s)/1.6 var(--hy-font); }
    dialog { width: min(560px, calc(100% - 24px)); margin: 10vh auto auto; padding: 0; border: 0; border-radius: var(--hy-r-l);
      background: var(--hy-surface); color: var(--hy-ink); box-shadow: var(--hy-shadow); }
    dialog::backdrop { background: var(--hy-veil); }
    .field { display: flex; align-items: center; gap: var(--hy-3); padding: 0 var(--hy-4); border-bottom: 1px solid var(--hy-line); color: var(--hy-ink-2); }
    input { flex: 1; min-width: 0; min-height: 56px; border: 0; outline: 0; background: none; color: var(--hy-ink); font: 500 var(--hy-text-l)/1.3 var(--hy-font); }
    input:focus-visible { outline: 0; }
    .field:focus-within { border-color: var(--hy-brand); box-shadow: 0 1px var(--hy-brand); }
    [role=listbox] { max-height: 55vh; overflow: auto; padding: var(--hy-1); }
    [role=option] { display: flex; flex-wrap: wrap; align-items: baseline; gap: 0 var(--hy-3); min-height: var(--hy-touch); padding: 10px var(--hy-3);
      border-radius: var(--hy-r-s); cursor: pointer; }
    [role=option]:hover { background: var(--hy-ground); }
    .on, .on:hover { background: var(--hy-brand-soft); }
    em { font-style: normal; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    h2 { margin: 0; padding: var(--hy-3) var(--hy-4) 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    p { margin: 0; padding: var(--hy-4); color: var(--hy-ink-2); }
    @media (max-width: 860px) { kbd { display: none; } }
  `,
})
export class PageFinderComponent {
  readonly places = input.required<Place[]>();
  /** The person may open chantiers: their names are searched too. */
  readonly withProjects = input(false);

  protected readonly open = signal(false);
  protected readonly query = signal('');
  protected readonly at = signal(0);
  private readonly projects = signal<Found[] | null>(null);
  private readonly box = viewChild.required<ElementRef<HTMLDialogElement>>('box');
  private readonly router = inject(Router);
  private readonly projectService = inject(ProjectService);

  protected readonly recents = signal<Found[]>([]);
  private readonly records = signal<Found[]>([]);
  protected readonly searching = signal(false);
  protected readonly failed = signal(false);
  private readonly asked = new Subject<string>();
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  constructor() {
    this.asked.pipe(debounceTime(250), distinctUntilChanged(), switchMap(q => q.length < LEAST ? of<Hit[]>([]) : this.http.get<Hit[]>('/api/find', { params: { q } }).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(inject(DestroyRef))).subscribe(list => {
      this.searching.set(false);
      this.failed.set(list === null);
      this.records.set((list ?? []).map(h => ({ label: h.label, detail: [h.kind, h.detail].filter(Boolean).join(', '), path: h.path })));
    });
  }

  protected readonly results = computed<Found[]>(() => {
    const q = this.query();
    if (!q.trim() && this.recents().length) return this.recents();
    const pages = this.found(q);
    // A number matches no page, so the record is first; a common word keeps its pages on top.
    return this.records().length ? [...pages.slice(0, 4), ...this.records()] : pages;
  });

  private found(q: string): Found[] {
    const pages = searchPages(this.places(), q);
    const wanted = q.trim().toLowerCase();
    const sites = wanted ? (this.projects() ?? []).filter(p => p.label.toLowerCase().includes(wanted)) : [];
    return [...pages.slice(0, sites.length ? MAX - 3 : MAX), ...sites].slice(0, MAX);
  }

  show(): void {
    this.query.set('');
    this.records.set([]);
    this.recents.set(recentPages(this.auth.me()?.id));
    this.at.set(0);
    this.open.set(true);
    const box = this.box().nativeElement;
    if (!box.open) box.showModal();
    setTimeout(() => box.querySelector('input')?.focus());
    if (this.withProjects() && this.projects() === null) {
      this.projects.set([]);
      this.projectService.options().subscribe({
        next: list => this.projects.set((list ?? []).map(p => ({ label: p.name, detail: 'Chantier', path: '/projects/' + p.id }))),
        error: () => this.projects.set(null), // the pages are still found; asked again at the next opening
      });
    }
  }

  protected shortcut(e: KeyboardEvent): void {
    if (!(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey || e.key?.toLowerCase() !== 'k') return;
    e.preventDefault(); // the browser would open its own search bar
    this.show();
  }

  protected type(text: string): void {
    const q = text.trim();
    this.query.set(text);
    this.at.set(0);
    this.records.set([]);
    this.failed.set(false);
    this.searching.set(q.length >= LEAST);
    this.asked.next(q);
  }

  protected keys(e: KeyboardEvent): void {
    const n = this.results().length;
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      if (n) this.at.update(i => (i + (e.key === 'ArrowDown' ? 1 : n - 1)) % n);
      setTimeout(() => this.box().nativeElement.querySelector('.on')?.scrollIntoView({ block: 'nearest' }));
    } else if (e.key === 'Enter' && n) {
      e.preventDefault();
      this.go(this.results()[this.at()]);
    }
  }

  protected go(r: Found): void {
    this.box().nativeElement.close();
    void (r.params ? this.router.navigate([r.path], { queryParams: r.params }) : this.router.navigateByUrl(r.path));
  }

  protected beside(e: MouseEvent): void {
    if (e.target === this.box().nativeElement) this.box().nativeElement.close();
  }
}
