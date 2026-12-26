import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { DialogModule } from 'primeng/dialog';
import { TooltipModule } from 'primeng/tooltip';
import { MessageService } from 'primeng/api';

import { StockService } from '@app/core/services/stock.service';
import { ProjectService } from '@app/core/services/project.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import {
  StockLocation, StockLocationType,
  locationTypeVisual,
} from '@app/core/models/stock.model';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

interface ProjectOption { id: string; name: string; projectType?: string | null; }

/**
 * LocationsAdminComponent — /stock/emplacements
 *
 * List of stock locations: one CENTRAL per org + N SITE locations
 * (one per project). Visible to anyone with STOCK_VIEW; create requires
 * STOCK_ADMIN or owner.
 *
 * Layout: hand-built HTML table + a create dialog. The dialog enforces
 * the CENTRAL/SITE choice: CENTRAL needs no project (one per org, the
 * backend rejects duplicates with 409 CENTRAL_EXISTS), SITE requires
 * a project selection.
 */
@Component({
    selector: 'app-locations-admin',
    imports: [PageComponent, ButtonComponent, FormsModule, InputTextModule, SelectModule, DialogModule, TooltipModule],
    template: `
    <hydra-page class="la" title="Emplacements" sub="Dépôt central + un emplacement par chantier.">
      <div action>@if (canAdmin()) { <hydra-button label="Nouvel emplacement" icon="add" kind="main" (press)="openAdd()" /> }</div>

      @if (loading()) {
        <div class="la-loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
      } @else if (locations().length === 0) {
        <div class="la-empty">
          <i class="pi pi-map-marker"></i>
          <h3>Aucun emplacement</h3>
          <p>Créez d'abord le dépôt central, puis un emplacement par chantier.</p>
          @if (canAdmin()) {
            <hydra-button label="Créer" icon="add" kind="main" (press)="openAdd()" />
          }
        </div>
      } @else {
        <div class="la-table-wrap">
          <table class="la-table">
            <thead>
              <tr>
                <th>Type</th>
                <th>Nom</th>
                <th>Code</th>
                <th>Chantier</th>
                <th>Statut</th>
              </tr>
            </thead>
            <tbody>
              @for (loc of locations(); track loc.id) {
                <tr [class.inactive]="!loc.active">
                  <td>
                    <span class="type-chip" [style.--lc-color]="ltv(loc.type).color">
                      <i class="pi" [class]="ltv(loc.type).icon"></i>
                      {{ ltv(loc.type).label }}
                    </span>
                  </td>
                  <td class="c-name">{{ loc.name }}</td>
                  <td class="c-code">{{ loc.code || '—' }}</td>
                  <td class="c-proj">
                    @if (loc.type === 'CENTRAL') {
                      <span class="proj-central">Entreprise (central)</span>
                    } @else {
                      <span>{{ loc.projectName ?? '—' }}</span>
                    }
                  </td>
                  <td>
                    <span class="status-chip" [class.active]="loc.active" [class.inactive]="!loc.active">
                      <i class="pi" [class]="loc.active ? 'pi-check-circle' : 'pi-ban'"></i>
                      {{ loc.active ? 'Actif' : 'Inactif' }}
                    </span>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }

      <!-- Add dialog -->
      <p-dialog header="Nouvel emplacement" [(visible)]="formVisible" [modal]="true" [style]="{ width: '460px' }">
        <div class="form-grid">
          <div class="field">
            <label>Type <span class="req">*</span></label>
            <div class="type-choice">
              <button type="button" class="type-pick"
                      [class.active]="formType === 'CENTRAL'"
                      [style.--tp-color]="ltv('CENTRAL').color"
                      (click)="pickType('CENTRAL')">
                <i class="pi" [class]="ltv('CENTRAL').icon"></i>
                <span>Dépôt central</span>
                <small>Un seul par entreprise</small>
              </button>
              <button type="button" class="type-pick"
                      [class.active]="formType === 'SITE'"
                      [style.--tp-color]="ltv('SITE').color"
                      (click)="pickType('SITE')">
                <i class="pi" [class]="ltv('SITE').icon"></i>
                <span>Chantier</span>
                <small>Lié à un projet</small>
              </button>
            </div>
          </div>

          @if (formType === 'SITE') {
            <div class="field">
              <label>Chantier <span class="req">*</span></label>
              <p-select [options]="projectOptions()" [(ngModel)]="formProjectId"
                        placeholder="Sélectionner un chantier"
                        optionLabel="name" optionValue="id"
                        filter="true" filterBy="name" styleClass="w-100"
                        (onChange)="onProjectPicked()" />
              <small class="field-hint">L'emplacement sera visible par les membres du projet.</small>
            </div>
          }

          <div class="field">
            <label>Nom <span class="req">*</span></label>
            <input pInputText [(ngModel)]="formName" [placeholder]="formType === 'CENTRAL' ? 'Dépôt central' : 'Stock chantier'" />
          </div>

          <div class="field">
            <label>Code <small>(optionnel)</small></label>
            <input pInputText [(ngModel)]="formCode" placeholder="Ex : DEP-CENTRAL" />
            <small class="field-hint">Code court visible dans la liste des emplacements.</small>
          </div>
        </div>
        <ng-template pTemplate="footer">
          <hydra-button label="Annuler" kind="quiet" (press)="formVisible.set(false)" />
          <hydra-button label="Créer" icon="approve" kind="main" [busy]="saving()" [disabled]="!canSave()" (press)="save()" />
        </ng-template>
      </p-dialog>
    </hydra-page>
  `,
    styles: [`
    .la { display: flex; flex-direction: column; gap: 14px; }


    .la-table-wrap { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); overflow: hidden; }
    .la-table { width: 100%; border-collapse: collapse; font-size: var(--hy-text); }
    .la-table th {
      background: var(--hy-ground); color: var(--hy-ink-2); font-weight: 600; font-size: var(--hy-text-s);
      text-transform: uppercase; letter-spacing: .04em;
      text-align: left; padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line);
    }
    .la-table td {
      padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); vertical-align: middle;
    }
    .la-table tr:last-child td { border-bottom: none; }
    .la-table tr:hover td { background: var(--hy-ground); }
    .la-table tr.inactive td { opacity: 0.6; }
    .c-name { font-weight: 600; }
    .c-code { font-family: 'Courier New', monospace; color: var(--hy-ink-2); }
    .c-proj { color: var(--hy-ink-2); }
    .proj-central { color: var(--hy-wait); font-weight: 600; }

    .type-chip {
      display: inline-flex; align-items: center; gap: 6px;
      padding: var(--hy-1) 10px; border-radius: 999px;
      font-size: var(--hy-text-s); font-weight: 700;
      background: color-mix(in srgb, var(--lc-color, var(--hy-brand)) 12%, transparent);
      color: var(--lc-color, var(--hy-brand));
    }
    .status-chip {
      display: inline-flex; align-items: center; gap: 5px;
      padding: 3px 10px; border-radius: 999px;
      font-size: var(--hy-text-s); font-weight: 700;
    }
    .status-chip.active  { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .status-chip.inactive { background: var(--hy-ground); color: var(--hy-ink-2); }

    /* Form */
    .form-grid { display: flex; flex-direction: column; gap: 14px; }
    .field { display: flex; flex-direction: column; gap: 6px; }
    .field label { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .field .req { color: var(--hy-bad); }
    .field small { font-weight: 400; color: var(--hy-ink-2); }
    .field-hint { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    :host ::ng-deep .w-100 { width: 100%; }

    .type-choice { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
    .type-pick {
      background: var(--hy-surface); border: 2px solid var(--hy-line); border-radius: var(--hy-r-l);
      padding: 14px 10px; cursor: pointer; transition: all .14s ease;
      display: flex; flex-direction: column; align-items: center; gap: var(--hy-1);
      color: var(--hy-ink-2); text-align: center;
      --tp-color: var(--hy-brand);
    }
    .type-pick:hover { border-color: var(--tp-color); transform: translateY(-1px); }
    .type-pick.active {
      background: color-mix(in srgb, var(--tp-color) 8%, white);
      border-color: var(--tp-color); color: var(--tp-color);
    }
    .type-pick i { font-size: var(--hy-title); }
    .type-pick span { font-weight: 700; font-size: var(--hy-text); }
    .type-pick small { font-size: var(--hy-text-s); color: var(--hy-ink-2); }

    .la-loading, .la-empty {
      background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l);
      padding: 50px 20px; text-align: center; color: var(--hy-ink-2);
      display: flex; flex-direction: column; align-items: center; gap: 10px;
    }
    .la-loading i, .la-empty i { font-size: 2.4rem; color: var(--hy-ink-2); }
    .la-empty h3 { margin: 0; }
    .la-empty p { margin: 0 0 6px; }
  `]
})
export class LocationsAdminComponent implements OnInit {
  private stock = inject(StockService);
  private projectService = inject(ProjectService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);

  canAdmin = computed(() => this.auth.can(PERM.STOCK_ADMIN) || !!this.auth.me()?.isOwner);

  loading = signal(true);
  locations = computed(() => this.stock.locations());

  projectOptions = signal<ProjectOption[]>([]);

  // Form dialog state
  formVisible = signal(false);
  formType: StockLocationType = 'CENTRAL';
  formProjectId: string | null = null;
  formName = '';
  formCode = '';
  saving = signal(false);

  // Visual helpers
  ltv = locationTypeVisual;

  ngOnInit(): void {
    this.stock.loadLocations().subscribe(() => this.loading.set(false));
    this.projectService.options().subscribe(opts => {
      this.projectOptions.set((opts ?? []).map(p => ({ id: p.id, name: p.name, projectType: p.projectType })));
    });
  }

  pickType(t: StockLocationType): void {
    this.formType = t;
    if (t === 'CENTRAL') {
      this.formProjectId = null;
      this.formName = this.formName || 'Dépôt central';
    } else {
      this.formName = '';
    }
  }

  onProjectPicked(): void {
    if (this.formType === 'SITE' && this.formProjectId) {
      const p = this.projectOptions().find(o => o.id === this.formProjectId);
      if (p && !this.formName) this.formName = `Stock ${p.name}`;
    }
  }

  canSave(): boolean {
    if (!this.formName.trim()) return false;
    if (this.formType === 'SITE' && !this.formProjectId) return false;
    return true;
  }

  save(): void {
    if (!this.canSave()) return;
    this.saving.set(true);
    this.stock.createLocation({
      type: this.formType,
      projectId: this.formType === 'SITE' ? this.formProjectId : null,
      name: this.formName.trim(),
      code: this.formCode.trim() || null,
    }).subscribe(loc => {
      this.saving.set(false);
      if (loc) {
        this.msgs.add({
          severity: 'success', summary: 'Emplacement créé',
          detail: `${loc.name} (${this.ltv(loc.type).label})`,
        });
        this.formVisible.set(false);
      }
    });
  }

  openAdd(): void {
    this.formType = this.locations().some(l => l.type === 'CENTRAL') ? 'SITE' : 'CENTRAL';
    this.formProjectId = null;
    this.formName = this.formType === 'CENTRAL' ? 'Dépôt central' : '';
    this.formCode = '';
    this.formVisible.set(true);
  }
}
