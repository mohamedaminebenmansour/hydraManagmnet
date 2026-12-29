import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { CatalogueApi, Family } from './catalogue.api';
import { FamilyFormComponent } from './family-form.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** « Familles et caractéristiques » (D259): HYDRA gives a first list, the company makes it its own. */
@Component({
  selector: 'app-catalogue-settings',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FamilyFormComponent, HistoryComponent, IconComponent, PageComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    @if (editing(); as e) {
      <hydra-page [title]="e.family ? e.family.name : 'Nouvelle famille'" sub="Rien n'est effacé : ce que vous retirez reste sur les articles déjà créés.">
        @if (e.family) { <hydra-button action icon="history" label="Historique" (press)="history.set(true)" /> }
        <app-family-form [family]="e.family" (saved)="done($event)" (cancelled)="editing.set(null)" />
      </hydra-page>
      @if (e.family; as f) { <hydra-panel [title]="'Historique : ' + f.name" [(open)]="history"><hydra-history kind="ITEM_FAMILY" [id]="f.id" [open]="history()" /></hydra-panel> }
    } @else {
      <hydra-page title="Familles et caractéristiques" sub="Ce que HYDRA demande pour chaque sorte de matériel. Tout se change ici.">
        <hydra-button action kind="main" icon="add" label="Nouvelle famille" (press)="editing.set({ family: null })" />
        @if (failed()) { <hydra-error text="Impossible de lire les familles." (retry)="load()" /> }
        @else if (families(); as all) {
          <ul>
            @for (f of all; track f.id) {
              <li><button type="button" (click)="editing.set({ family: f })">
                <span class="code">{{ f.prefix }}</span>
                <span class="what"><strong>{{ f.name }}</strong><small>{{ words(f) }}</small></span>
                @if (f.stopped) { <hydra-status tone="off" label="Retirée" /> }
                <hydra-icon name="open" /></button></li>
            }
          </ul>
        } @else { <hydra-loading shape="page" /> }
      </hydra-page>
    }
  `,
  styles: `
    ul { display: grid; gap: var(--hy-2); max-width: 900px; margin: 0; padding: 0; list-style: none; }
    li button { display: flex; align-items: center; gap: var(--hy-3); width: 100%; min-height: var(--hy-touch); padding: var(--hy-2) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r);
      background: var(--hy-surface); color: var(--hy-ink); font: inherit; text-align: start; cursor: pointer; }
    li button:hover { border-color: var(--hy-brand); }
    li button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .code { flex: 0 0 4ch; font-weight: 600; color: var(--hy-brand-strong); }
    .what { flex: 1; min-width: 0; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class CatalogueSettingsComponent implements Unsaved {
  private readonly api = inject(CatalogueApi);
  private readonly msgs = inject(MessageService);
  private readonly form = viewChild(FamilyFormComponent);
  protected readonly families = signal<Family[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly editing = signal<{ family: Family | null } | null>(null);
  protected readonly history = signal(false);
  private readonly typing = computed(() => this.form()?.touched() ?? false);

  constructor() { this.load(); }

  dirty(): boolean { return this.typing(); }
  protected words(f: Family): string { return f.traits.filter(t => !t.stopped).map(t => t.label).join(', '); }

  protected load(): void {
    this.failed.set(false);
    this.api.families().subscribe({ next: f => this.families.set(f), error: () => this.failed.set(true) });
  }

  protected done(all: Family[]): void {
    this.families.set(all);
    this.editing.set(null);
    this.msgs.add({ severity: 'success', summary: 'Famille enregistrée' });
  }
}
