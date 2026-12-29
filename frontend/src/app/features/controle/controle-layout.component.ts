import { Component, OnInit, effect, inject, signal } from '@angular/core';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { ControleStore } from './controle.store';
import { LineDrawerComponent } from './line-drawer.component';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { dfmt } from './controle-format';
import { LoadingComponent } from '@app/shared/ui/loading.component';

@Component({
    selector: 'app-controle-layout',
    imports: [LoadingComponent, RouterOutlet, RouterLink, RouterLinkActive, EmptyStateComponent, LoadErrorComponent, LineDrawerComponent],
    template: `
    <div class="ctl-page">
      <!-- Header (like the prototype top bar) -->
      <header class="ctl-top">
        <div class="ctl-brand">
          <h1>Contrôle de trésorerie</h1>
          @if (metaLine()) {
            <small>{{ metaLine() }}</small>
          }
        </div>
        @if (store.partner(); as partner) {
        <div class="ctl-seg" role="group" aria-label="Projets affichés">
          <button type="button" [attr.aria-pressed]="store.scope() === 'grp'"
                  (click)="store.setScope('grp')">
            Avec {{ partner }} · {{ store.partnerProjects().length }} projet(s)
          </button>
          <button type="button" [attr.aria-pressed]="store.scope() === 'all'"
                  (click)="store.setScope('all')">
            Tous les projets
          </button>
        </div>
        }
      </header>

      <!-- Tabs -->
      <nav class="ctl-tabs" aria-label="Pages">
        <a routerLink="synthese" routerLinkActive="active">Synthèse</a>
        <a routerLink="" routerLinkActive="active" [routerLinkActiveOptions]="{exact: true}">Vue d'ensemble</a>
        <a routerLink="comptes" routerLinkActive="active">Comptes</a>
        <a routerLink="projets" routerLinkActive="active">Projets</a>
        <a routerLink="sous-traitants" routerLinkActive="active">Sous-traitants</a>
        @if (store.partner(); as partner) {
          <a routerLink="partenaire" routerLinkActive="active">Réunion {{ partner }}</a>
        }
        <a routerLink="justificatifs" routerLinkActive="active">Justificatifs</a>
        @if (auth.can('CTL_JUSTIFY')) {
          <a routerLink="articles-regroupement" routerLinkActive="active">Regroupement des articles</a>
        }
        @if (auth.can('CTL_IMPORT')) {
          <a routerLink="import" routerLinkActive="active">Importer</a>
        }
      </nav>

      <!-- Content -->
      <main class="ctl-main">
        @if (store.loading()) {
          <hydra-loading shape="small" text="Chargement des lignes…" />
        } @else if (store.error() && !isImportRoute()) {
          <app-load-error message="Impossible de charger les données du contrôle." (retry)="store.reload()" />
        } @else if (store.data()?.imported === null && !isImportRoute()) {
          <app-empty-state icon="pi pi-upload" message="Aucun fichier importé"
                           buttonLabel="Importer le fichier"
                           (buttonAction)="goImport()">
            <p class="ctl-empty-text">Importez le fichier Excel Caisse des projets (.xlsx) ou son export .json.</p>
          </app-empty-state>
        } @else {
          <router-outlet />
        }
      </main>

      <!-- Line drawer (placed once, opened by any page via ControleDrawerService) -->
      <ctl-line-drawer />
    </div>
  `,
    styles: [`
    :host {
      /* Colors defined ONCE here, used by every child page via var(--ctl-*) */
      --ctl-accent: var(--hy-brand);
      --ctl-accent-soft: var(--hy-brand-soft);
      --ctl-ok: var(--hy-ok); --ctl-ok-soft: var(--hy-ok-soft);
      --ctl-warn: var(--hy-wait); --ctl-warn-soft: var(--hy-wait-soft);
      --ctl-bad: var(--hy-bad); --ctl-bad-soft: var(--hy-bad-soft);
      --ctl-vio: var(--hy-info); --ctl-vio-soft: var(--hy-info-soft);
      --ctl-line: var(--hy-line);
      --ctl-muted: var(--hy-ink-2);
      --ctl-bg: var(--hy-ground);
      --ctl-panel: var(--hy-surface);
      --ctl-panel-2: var(--hy-ground);
      --ctl-ink: var(--hy-ink);
      --ctl-radius: var(--hy-r);
      --ctl-font-num: var(--hy-font);
    }

    .ctl-page {
      display: flex; flex-direction: column;
      background: var(--ctl-bg); color: var(--ctl-ink);
      font-family: "Public Sans", "Segoe UI", Roboto, Arial, sans-serif;
    }

    .ctl-top {
      background: var(--ctl-panel);
      border-bottom: 1px solid var(--ctl-line);
      display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-4);
      align-items: center; padding: var(--hy-3) var(--hy-4);
    }
    .ctl-brand { display: flex; flex-direction: column; margin-right: auto; min-width: 0; }
    .ctl-brand h1 { margin: 0; font-size: var(--hy-text-l); letter-spacing: -.01em; }
    .ctl-brand small { color: var(--ctl-muted); font-size: var(--hy-text-s); }

    .ctl-seg {
      display: inline-flex; border: 1px solid var(--ctl-line);
      border-radius: 999px; padding: 2px; background: var(--ctl-panel-2);
    }
    .ctl-seg button {
      font: inherit; font-size: var(--hy-text-s); border: 0; background: none;
      color: var(--ctl-muted); padding: 5px var(--hy-3); border-radius: 999px; cursor: pointer;
    }
    .ctl-seg button[aria-pressed="true"] {
      background: var(--ctl-panel); color: var(--ctl-ink);
      box-shadow: 0 1px 2px rgba(16,33,43,.06), 0 4px 16px rgba(16,33,43,.06);
      font-weight: 600;
    }

    .ctl-tabs {
      display: flex; gap: 2px; overflow-x: auto; scrollbar-width: none;
      background: var(--ctl-panel); border-bottom: 1px solid var(--ctl-line);
      padding: 0 var(--hy-4);
    }
    .ctl-tabs a {
      color: var(--ctl-muted); text-decoration: none;
      padding: 9px var(--hy-3); border-bottom: 2px solid transparent;
      white-space: nowrap; font-weight: 500; font-size: var(--hy-text);
    }
    .ctl-tabs a.active { color: var(--ctl-ink); border-bottom-color: var(--ctl-accent); }
    .ctl-tabs::-webkit-scrollbar { display: none; }

    .ctl-main { flex: 1; padding: 20px var(--hy-4) 48px; display: flex; flex-direction: column; gap: var(--hy-4); }
    .ctl-empty-text { color: var(--ctl-muted); font-size: var(--hy-text); max-width: 60ch; text-align: center; }

    @media (max-width: 400px) {
      .ctl-top { flex-direction: column; align-items: stretch; }
      .ctl-seg { align-self: flex-start; }
      .ctl-tabs a { padding: 9px 10px; font-size: var(--hy-text-s); }
      .ctl-main { padding: var(--hy-4) var(--hy-3) 32px; }
    }
  `]
})
export class ControleLayoutComponent implements OnInit {
  protected store = inject(ControleStore);
  protected auth = inject(AuthService);
  private router = inject(Router);

  metaLine = signal<string | null>(null);

  constructor() {
    // Update the meta line when data arrives or scope changes
    effect(() => {
      const d = this.store.data();
      if (d?.imported) {
        const imp = d.imported;
        const date = imp.importedAt ? new Date(imp.importedAt) : null;
        const dateStr = date ? dfmt(date.toISOString().slice(0, 10)) : '—';
        const lines = (d.meta?.lines ?? imp.lineCount).toLocaleString('fr-FR');
        const stLines = (d.meta?.stLines ?? imp.stLineCount).toLocaleString('fr-FR');
        this.metaLine.set(
          `Fichier « ${imp.sourceName} » · importé le ${dateStr} par ${imp.importerName ?? '—'} · ${lines} lignes de caisse, ${stLines} lignes sous-traitants`);
      } else {
        this.metaLine.set(null);
      }
    }, { allowSignalWrites: true });
  }

  ngOnInit(): void {
    this.store.load();
    console.log('[CTL-LAYOUT] url', this.router.url, 'imported', this.store.data()?.imported ?? null);
  }

  /** The import page must always be reachable, even before the first import or after a load error. */
  isImportRoute(): boolean {
    return this.router.url.split('?')[0].endsWith('/controle/import');
  }

  goImport(): void {
    console.log('[CTL-LAYOUT] url', this.router.url, 'imported', this.store.data()?.imported ?? null);
    this.router.navigate(['/controle/import']);
  }
}
