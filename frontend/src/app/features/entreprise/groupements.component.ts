import { Component, OnInit, ViewChild, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { CompanyProfile, CompanyService, Groupement } from '@app/core/services/company.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { GroupementPanelComponent } from './groupement-panel.component';

/** « Entreprise », Groupements: the companies we answer a tender with, and the part of each one. */
@Component({
  selector: 'app-groupements',
  imports: [ButtonComponent, FormsModule, GroupementPanelComponent],
  template: `
    <div class="grp-header">
      <h3>Groupements</h3>
      <hydra-button label="Nouveau groupement" icon="add" kind="main" (press)="panel.openNew()" />
    </div>
    <label class="toggle"><input type="checkbox" [(ngModel)]="showArchived" (ngModelChange)="loadGroupements()" /> Afficher les archivés</label>

    @if (groupements().length === 0) {
      <p class="empty">Aucun groupement.</p>
    } @else {
      <div class="grp-cards">
        @for (g of groupements(); track g.id) {
          <div class="grp-card" [class.archived]="g.archived">
            <div class="grp-card-head">
              <span class="grp-name">{{ g.nom }}</span>
              <span class="grp-type-badge" [class.conjoint]="g.type === 'CONJOINT'">{{ g.type === 'CONJOINT' ? 'Conjoint' : 'Solidaire' }}</span>
            </div>
            @if (g.referenceMarche) { <div class="grp-ref">Réf : {{ g.referenceMarche }}</div> }
            <div class="grp-bar">
              @for (m of g.membres; track m.id ?? m.raisonSociale) {
                <div class="bar-segment" [style.width.%]="m.partPct" [style.background]="memberColor($index, g.membres.length)">
                  <span class="bar-label">{{ m.partPct }}%</span>
                </div>
              }
            </div>
            <div class="bar-legend">
              @for (m of g.membres; track m.id ?? m.raisonSociale) {
                <div class="legend-item">
                  <span class="legend-dot" [style.background]="memberColor($index, g.membres.length)"></span>
                  <span class="legend-name">{{ m.raisonSociale }}{{ m.isSelf ? ' (nous)' : '' }} — {{ m.partPct }}%</span>
                  @if (m.role === 'MANDATAIRE') { <span class="mandataire-badge">Mandataire</span> }
                </div>
              }
            </div>
            <div class="grp-actions">
              @if (!g.archived) {
                <hydra-button label="Modifier" icon="sign" kind="quiet" (press)="editGroupement(g)" />
                <hydra-button label="Archiver" icon="folder" kind="quiet" (press)="confirmArchive(g)" />
              }
            </div>
          </div>
        }
      </div>
    }
  
    <app-groupement-panel #panel [profile]="profile()" (saved)="loadGroupements()" />
  `,
  styles: `
    :host { display: block; }
    .toggle { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text); }
    .grp-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: var(--hy-2); }
    .grp-header h3 { margin: 0; font-size: var(--hy-text); }
    .grp-cards { display: flex; flex-direction: column; gap: var(--hy-3); }
    .grp-card { background: var(--hy-ground); border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 14px; }
    .grp-card.archived { opacity: 0.6; }
    .grp-card-head { display: flex; justify-content: space-between; align-items: center; }
    .grp-name { font-weight: 700; font-size: var(--hy-text); }
    .grp-type-badge { padding: 2px 10px; border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600; background: var(--hy-brand-soft); color: var(--hy-brand); }
    .grp-type-badge.conjoint { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .grp-ref { font-size: var(--hy-text-s); color: var(--hy-ink-2); margin: var(--hy-1) 0; }
    .grp-bar { display: flex; height: 20px; border-radius: 4px; overflow: hidden; margin: var(--hy-2) 0 var(--hy-1); }
    .bar-segment { display: flex; align-items: center; justify-content: center; font-size: var(--hy-text-s); color: var(--hy-on-brand); font-weight: 700; min-width: 30px; }
    .bar-legend { display: flex; flex-direction: column; gap: var(--hy-1); }
    .legend-item { display: flex; align-items: center; gap: 6px; font-size: var(--hy-text-s); }
    .legend-dot { width: 10px; height: 10px; border-radius: 2px; }
    .legend-name { color: var(--hy-ink-2); }
    .mandataire-badge { background: var(--hy-wait-soft); color: var(--hy-wait); font-size: var(--hy-text-s); padding: 1px var(--hy-2); border-radius: 999px; }
    .grp-actions { display: flex; gap: var(--hy-1); margin-top: var(--hy-2); }
    .empty { color: var(--hy-ink-2); }
  `,
})
export class GroupementsComponent implements OnInit {
  private readonly company = inject(CompanyService);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  readonly profile = input<CompanyProfile | null>(null);
  readonly groupements = signal<Groupement[]>([]);
  showArchived = false;
  @ViewChild('panel') panel!: GroupementPanelComponent;

  ngOnInit(): void { this.loadGroupements(); }

  loadGroupements(): void {
    this.company.listGroupements(this.showArchived).subscribe({
      next: (g) => this.groupements.set(g ?? []),
      error: () => this.groupements.set([]),
    });
  }

  editGroupement(g: Groupement): void {
    this.panel.openEdit(g);
  }

  async confirmArchive(g: Groupement): Promise<void> {
    if (!await this.asker.ask({ title: 'Archiver le groupement', text: `Voulez-vous vraiment archiver « ${g.nom} » ?`, yes: 'Oui, archiver', danger: true })) return;
    this.company.archiveGroupement(g.id).subscribe({
      next: () => {
        this.msgs.add({ severity: 'warn', summary: 'Groupement archivé' });
        this.loadGroupements();
      },
      error: () => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Action impossible.' }),
    });
  }

  // ── Groupement card share bar colors ──────────────────────────────────
  // Color is never the only signal: each segment also has a percentage label
  // inside, and the legend below shows "Name — N%" + a Mandataire badge.
  private static readonly CARD_COLORS = ['var(--hy-brand)', 'var(--hy-info)', 'var(--hy-ok)', 'var(--hy-wait)', 'var(--hy-ink-2)', 'var(--hy-bad)'];
  memberColor(index: number, _total: number): string {
    return GroupementsComponent.CARD_COLORS[index % GroupementsComponent.CARD_COLORS.length];
  }
}
