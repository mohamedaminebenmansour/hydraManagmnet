import { Component, Input, OnInit, inject, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ProcessService } from '@app/core/services/process.service';
import {
  RoleNeeded,
  roleLabel,
} from '@app/core/models/process.model';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * ProjectRoleAssigneesComponent — "Qui valide quoi" section, now READ-ONLY.
 *
 * Shows Rôle → Personne (→ Remplaçant if any). A link "Modifier dans l'onglet
 * Règles" opens the Règles tab. No save button, no write calls.
 */
@Component({
    selector: 'app-project-role-assignees',
    imports: [LoadingComponent, ButtonComponent],
    template: `
    <section class="role-assignees">
      <header class="ra-head">
        <h2><i class="pi pi-user-edit"></i> Qui valide quoi</h2>
        <p class="ra-sub">
          Aperçu en lecture seule. Pour modifier les rôles et les remplaçants,
          utilisez l'onglet Règles.
        </p>
      </header>

      @if (loading()) {
        <hydra-loading shape="small" />
      } @else if (roles().length === 0) {
        <div class="ra-empty">
          <i class="pi pi-info-circle"></i>
          <p>Aucun rôle défini — les rôles apparaîtront dès qu'un modèle sera utilisé sur ce projet.</p>
        </div>
      } @else {
        <div class="ra-grid">
          @for (r of roles(); track r.roleCode) {
            <div class="ra-row">
              <div class="ra-role">
                <span class="ra-role-label">{{ roleLabel(r.roleCode) }}</span>
              </div>
              <div class="ra-person">
                <span class="ra-person-name">{{ r.currentAssignee?.userName ?? '—' }}</span>
                @if (r.currentAssignee?.substituteUserName) {
                  <span class="ra-sub-name">→ {{ r.currentAssignee!.substituteUserName }}</span>
                }
              </div>
            </div>
          }
        </div>

        <div class="ra-actions">
          <hydra-button label="Modifier dans l'onglet Règles" icon="open" [link]="'/projects/' + projectId" [params]="{ onglet: 'regles' }" />
        </div>
      }
    </section>
  `,
    styles: [`
    .role-assignees {
      margin-top: 18px; background: var(--hy-surface); border: 1px solid var(--hy-line);
      border-radius: var(--hy-r-l); padding: var(--hy-4) 18px 18px;
    }
    .ra-head { margin-bottom: var(--hy-3);
      h2 { font-size: var(--hy-text); font-weight: 700; color: var(--hy-ink); margin: 0 0 var(--hy-1);
           display: inline-flex; align-items: center; gap: var(--hy-2);
           i { color: var(--hy-info); font-size: var(--hy-text-l); } }
      .ra-sub { font-size: var(--hy-text-s); color: var(--hy-ink-2); margin: 0; line-height: 1.4; }
    }
    .ra-loading, .ra-empty { padding: 18px; text-align: center; color: var(--hy-ink-2);
      i { font-size: var(--hy-title); color: var(--hy-ink-2); display: block; margin-bottom: 6px; }
      p { margin: 0; font-size: var(--hy-text-s); } }
    .ra-grid { display: flex; flex-direction: column; gap: 10px; }
    .ra-row {
      display: grid; grid-template-columns: 220px 1fr; gap: var(--hy-3);
      align-items: center; padding: 10px var(--hy-3);
      background: var(--hy-ground); border-radius: var(--hy-r);
      @media (max-width: 640px) { grid-template-columns: 1fr; }
    }
    .ra-role { display: flex; flex-direction: column; gap: 2px; }
    .ra-role-label { font-size: var(--hy-text); font-weight: 700; color: var(--hy-ink); }
    .ra-role-code { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .ra-person { display: flex; align-items: center; gap: var(--hy-2); font-size: var(--hy-text); }
    .ra-person-name { color: var(--hy-ink); }
    .ra-sub-name { color: var(--hy-ink-2); font-style: italic; }
    .ra-actions { margin-top: 14px; }
  `]
})
export class ProjectRoleAssigneesComponent implements OnInit {
  @Input({ required: true }) projectId!: string;

  private processService = inject(ProcessService);

  loading = signal(true);
  roles = signal<RoleNeeded[]>([]);
  roleLabel = roleLabel;

  ngOnInit(): void {
    this.loading.set(true);
    this.processService.listRolesNeeded(this.projectId).subscribe(roles => {
      this.roles.set(roles);
      this.loading.set(false);
    });
  }
}
