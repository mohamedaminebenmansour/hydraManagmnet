import { ChangeDetectionStrategy, Component, ElementRef, computed, inject, input, signal, viewChild } from '@angular/core';
import { Router } from '@angular/router';
import { Found, Place, searchPages } from '@app/core/modules/places';
import { ProjectService } from '@app/core/services/project.service';
import { IconComponent } from '@app/shared/ui/icon.component';

const MAX = 9;

/**
 * « Ctrl K »: go to a page or a chantier by typing a few letters. The old names work too (« Trésorerie » → Argent),
 * and only what the person may open is listed.
 */
@Component({
  selector: 'app-page-finder',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown)': 'shortcut($event)' },
  template: `
    <button type="button" class="seek" (click)="show()"><hydra-icon name="search" /><span>Aller à…</span><kbd>Ctrl K</kbd></button>
    <dialog #box aria-label="Aller à une page" (click)="beside($event)" (close)="open.set(false)">
      @if (open()) {
        <div class="field">
          <hydra-icon name="search" />
          <input #field type="text" role="combobox" aria-label="Page ou chantier" aria-expanded="true" aria-controls="finder-list" autocomplete="off"
                 [attr.aria-activedescendant]="results().length ? 'finder-' + at() : null"
                 placeholder="Page ou chantier" [value]="query()" (input)="type(field.value)" (keydown)="keys($event)" />
        </div>
        <div id="finder-list" role="listbox" aria-label="Résultats">
          @for (r of results(); track r.path; let i = $index) {
            <div role="option" [id]="'finder-' + i" [class.on]="i === at()" [attr.aria-selected]="i === at()" (click)="go(r)">
              <strong>{{ r.label }}</strong><em>{{ r.detail }}</em>
            </div>
          }
        </div>
        @if (!results().length) { <p role="status">Aucune page ni chantier de ce nom.</p> }
      }
    </dialog>
  `,
  styles: `
    .seek { display: flex; align-items: center; gap: var(--hy-2); width: 100%; min-height: var(--hy-touch); padding: 0 var(--hy-3);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-ground); color: var(--hy-ink-2);
      font: 500 var(--hy-text)/1.3 var(--hy-font); cursor: pointer; }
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

  protected readonly results = computed<Found[]>(() => {
    const q = this.query();
    const pages = searchPages(this.places(), q);
    const wanted = q.trim().toLowerCase();
    const sites = wanted ? (this.projects() ?? []).filter(p => p.label.toLowerCase().includes(wanted)) : [];
    return [...pages.slice(0, sites.length ? MAX - 3 : MAX), ...sites].slice(0, MAX);
  });

  show(): void {
    this.query.set('');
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
    this.query.set(text);
    this.at.set(0);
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
    void this.router.navigate([r.path], { queryParams: r.params });
  }

  protected beside(e: MouseEvent): void {
    if (e.target === this.box().nativeElement) this.box().nativeElement.close();
  }
}
