import { Component, Input, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { ToggleSwitchModule } from 'primeng/toggleswitch';
import { DatePickerModule } from 'primeng/datepicker';
import { MessageService } from 'primeng/api';
import { ProcessService } from '@app/core/services/process.service';
import { UserService } from '@app/core/services/user.service';
import { AuthService } from '@app/core/auth.service';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import {
  RoleNeeded, ProjectTemplateConfig, PendingApproval, roleLabel,
} from '@app/core/models/process.model';
import { ButtonComponent } from '@app/shared/ui/button.component';

/**
 * ProjectRulesTabComponent — the "Règles" tab on the chantier page.
 * Three blocks: Rôles (main + substitute + absence), Règles actives
 * (toggle + threshold with error revert), En attente (pending approvals).
 */
@Component({
    selector: 'app-project-rules-tab',
    imports: [ButtonComponent, FormsModule, InputTextModule, SelectModule, ToggleSwitchModule, DatePickerModule, LoadErrorComponent],
    template: `
    <section class="rules-tab">
      <!-- ═══ 1. Rôles du chantier ═══ -->
      <div class="block">
        <h3><i class="pi pi-users"></i> Rôles du chantier</h3>
        <p class="hint">Pour chaque rôle, choisissez la personne responsable et un remplaçant.
          Le remplaçant agit quand la personne principale est absente.</p>
        @if (loadingRoles()) {
          <div class="loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
        } @else if (roles().length === 0) {
          <p class="empty">Aucun rôle défini pour ce chantier.</p>
        } @else {
          <table class="rt">
            <thead><tr><th>Rôle</th><th>Personne</th><th>Remplaçant</th></tr></thead>
            <tbody>
              @for (r of roles(); track r.roleCode) {
                <tr>
                  <td class="rt-role">{{ roleLabel(r.roleCode) }}</td>
                  <td>
                    <p-select [options]="selectOptions(r)" optionValue="userId" optionLabel="label"
                              [ngModel]="draftMain[r.roleCode]"
                              (ngModelChange)="draftMain[r.roleCode] = $event; rolesDirty.set(true)"
                              placeholder="Aucun" [showClear]="true" filter styleClass="rt-select"></p-select>
                    @if (mainAbsence(r)) {
                      <div class="absence-info">
                        <span class="absence-badge">Absent jusqu'au {{ fmtDate(mainAbsence(r)) }}</span>
                        <hydra-button label="Fin d'absence" kind="quiet" (press)="endAbsence(r.currentAssignee?.userId || null)" />
                      </div>
                    } @else {
                      @if (r.currentAssignee?.userId) {
                        <hydra-button label="Marquer absent" kind="quiet" (press)="openAbsencePicker(r.currentAssignee?.userId || '')" />
                      }
                    }
                  </td>
                  <td>
                    <p-select [options]="selectOptions(r)" optionValue="userId" optionLabel="label"
                              [ngModel]="draftSub[r.roleCode]"
                              (ngModelChange)="draftSub[r.roleCode] = $event; rolesDirty.set(true)"
                              placeholder="Aucun" [showClear]="true" filter styleClass="rt-select"></p-select>
                    @if (subAbsence(r)) {
                      <div class="absence-info">
                        <span class="absence-badge">Absent jusqu'au {{ fmtDate(subAbsence(r)) }}</span>
                        <hydra-button label="Fin d'absence" kind="quiet" (press)="endAbsence(r.currentAssignee?.substituteUserId || null)" />
                      </div>
                    } @else {
                      @if (r.currentAssignee?.substituteUserId) {
                        <hydra-button label="Marquer absent" kind="quiet" (press)="openAbsencePicker(r.currentAssignee?.substituteUserId || '')" />
                      }
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
          @if (canManage) {
            <hydra-button label="Enregistrer les rôles" icon="save" kind="main" [busy]="savingRoles()" [disabled]="!rolesDirty()" (press)="saveRoles()" />
          }
        }
      </div>

      <!-- ═══ 2. Règles actives ═══ -->
      <div class="block">
        <h3><i class="pi pi-sitemap"></i> Règles actives</h3>
        <p class="hint">Activez les règles d'approbation pour ce chantier. Le seuil (TND) remplace
          le montant minimum de la règle pour ce chantier.</p>
        <p class="hint-extra">Une règle désactivée ne s'applique plus à ce chantier.</p>
        @if (rulesError()) {
          <app-load-error message="Impossible de charger les règles du chantier." (retry)="loadRules()" />
        } @else if (loadingRules()) {
          <div class="loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
        } @else if (ruleConfigs.length === 0) {
          <p class="empty">Aucune règle d'entreprise disponible.</p>
        } @else {
          @for (cfg of ruleConfigs; track cfg.templateId) {
            <div class="rule-row">
              <div class="rule-toggle">
                <p-toggleswitch [ngModel]="cfg.enabled"
                                (ngModelChange)="onRuleToggle(cfg, $event)" />
                <span class="rule-name">{{ cfg.templateName }}</span>
                <code class="rule-key">{{ cfg.templateKey }}</code>
              </div>
              <div class="rule-threshold">
                <label>Seuil (TND)</label>
                <input pInputText type="number" [ngModel]="cfg.amountThresholdOverride"
                       (ngModelChange)="cfg.amountThresholdOverride = toNum($event)"
                       (change)="saveThreshold(cfg)" placeholder="—" />
              </div>
              @if (ruleErrors[cfg.templateKey]) {
                <div class="rule-error">{{ ruleErrors[cfg.templateKey] }}</div>
              }
            </div>
          }
        }
      </div>

      <!-- ═══ 3. En attente ═══ -->
      <div class="block">
        <h3><i class="pi pi-clock"></i> En attente</h3>
        @if (loadingPending()) {
          <div class="loading"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
        } @else if (pendingError()) {
          <app-load-error message="Impossible de charger les approbations en attente." (retry)="loadPending()" />
        } @else if (pending().length === 0) {
          <p class="empty">Aucune approbation en attente pour ce chantier.</p>
        } @else {
          <table class="pt">
            <thead><tr><th>Document</th><th>Étape</th><th>Qui</th><th>Depuis</th></tr></thead>
            <tbody>
              @for (p of pending(); track p.stepInstanceId) {
                <tr [class.late-row]="p.late">
                  <td>{{ p.subjectLabel ?? '—' }}
                    @if (p.subjectAmount != null) { <span class="amt">{{ p.subjectAmount }} TND</span> }
                  </td>
                  <td>{{ p.stepName }}</td>
                  <td>{{ p.assigneeName ?? roleLabel(p.assigneeRole) }}</td>
                  <td [class.late-text]="p.late">
                    {{ p.daysWaiting ?? 0 }} jour(s)
                    @if (p.late) { <i class="pi pi-exclamation-triangle" title="En retard"></i> }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        }
      </div>

      <!-- Absence date picker dialog -->
      @if (absencePickerUserId()) {
        <div class="absence-overlay" (click)="absencePickerUserId.set(null)">
          <div class="absence-dialog" (click)="$event.stopPropagation()">
            <h4>Marquer absent</h4>
            <p-datepicker [(ngModel)]="absenceDate" [minDate]="today" dateFormat="dd/mm/yy"
                          placeholder="Choisir une date" [inline]="true" />
            <div class="absence-actions">
              <hydra-button label="Annuler" kind="quiet" (press)="absencePickerUserId.set(null)" />
              <hydra-button label="Confirmer" kind="main" [disabled]="!absenceDate" (press)="confirmAbsence()" />
            </div>
            @if (absenceError()) {
              <div class="absence-error">{{ absenceError() }}</div>
            }
          </div>
        </div>
      }
    </section>
  `,
    styles: [`
    .rules-tab { display: flex; flex-direction: column; gap: 20px; padding: var(--hy-1) 0; }
    .block { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); padding: var(--hy-4) 18px; }
    h3 { margin: 0 0 6px; font-size: var(--hy-text); color: var(--hy-ink); display: inline-flex; align-items: center; gap: var(--hy-2);
         i { color: var(--hy-info); } }
    .hint { font-size: var(--hy-text-s); color: var(--hy-ink-2); margin: 0 0 var(--hy-3); }
    .hint-extra { font-size: var(--hy-text-s); color: var(--hy-ink-2); margin: 0 0 var(--hy-3); font-style: italic; }
    .empty { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .loading { color: var(--hy-ink-2); padding: var(--hy-2) 0; }
    table { width: 100%; border-collapse: collapse; font-size: var(--hy-text-s); }
    th { text-align: left; color: var(--hy-ink-2); font-weight: 600; padding: 6px var(--hy-2); border-bottom: 1px solid var(--hy-line); }
    td { padding: var(--hy-2); border-bottom: 1px solid var(--hy-line); vertical-align: middle; }
    .rt-role { font-weight: 600; color: var(--hy-ink); }
    .rt-select { min-width: 180px; }
    .absence-info { margin-top: var(--hy-1); display: flex; align-items: center; gap: 6px; }
    .absence-badge { font-size: var(--hy-text-s); color: var(--hy-wait); font-weight: 600; background: var(--hy-wait-soft); padding: 2px 6px; border-radius: 4px; }
    .rule-row { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-3);
      padding: 10px 0; border-bottom: 1px solid var(--hy-line); flex-wrap: wrap; }
    .rule-toggle { display: flex; align-items: center; gap: 10px; }
    .rule-name { font-weight: 600; color: var(--hy-ink); }
    .rule-key { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .rule-threshold { display: flex; align-items: center; gap: 6px; font-size: var(--hy-text-s); color: var(--hy-ink-2);
      input { width: 90px; } }
    .rule-error { width: 100%; color: var(--hy-bad); font-size: var(--hy-text-s); margin-top: var(--hy-1); }
    .late-row { background: var(--hy-bad-soft); }
    .late-text { color: var(--hy-bad); font-weight: 700; }
    .amt { color: var(--hy-brand); font-weight: 600; margin-left: var(--hy-1); }
    .absence-overlay { position: fixed; top: 0; left: 0; right: 0; bottom: 0; background: rgba(0,0,0,0.4);
      z-index: 999; display: flex; align-items: center; justify-content: center; }
    .absence-dialog { background: var(--hy-surface); border-radius: var(--hy-r-l); padding: 20px; min-width: 320px;
      h4 { margin: 0 0 var(--hy-3); color: var(--hy-ink); } }
    .absence-actions { display: flex; justify-content: flex-end; gap: var(--hy-2); margin-top: var(--hy-3); }
    .absence-error { color: var(--hy-bad); font-size: var(--hy-text-s); margin-top: var(--hy-2); }
    @media (max-width: 640px) { .rule-row { flex-direction: column; align-items: flex-start; } }
  `]
})
export class ProjectRulesTabComponent implements OnInit {
  @Input({ required: true }) projectId!: string;

  private processService = inject(ProcessService);
  private userService = inject(UserService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);

  canManage = false;
  roleLabel = roleLabel;

  // Block 1 — roles
  loadingRoles = signal(true);
  roles = signal<RoleNeeded[]>([]);
  draftMain: Record<string, string | null | undefined> = {};
  draftSub: Record<string, string | null | undefined> = {};
  rolesDirty = signal(false);
  savingRoles = signal(false);
  // Absence state: map userId → absentUntil date string (from the role assignee data)
  absenceMap: Record<string, string | null> = {};

  // Block 2 — active rules
  ruleConfigs: ProjectTemplateConfig[] = [];
  ruleErrors: Record<string, string> = {};
  loadingRules = signal(true);
  rulesError = signal(false);

  // Block 3 — pending approvals
  loadingPending = signal(true);
  pendingError = signal(false);
  pending = signal<PendingApproval[]>([]);

  // Absence picker
  absencePickerUserId = signal<string | null>(null);
  absenceDate: Date | null = null;
  today = new Date();
  absenceError = signal('');

  ngOnInit(): void {
    this.canManage = !!this.auth.me()?.isOwner;
    this.loadRoles();
    this.loadRules();
    this.loadPending();
  }

  // ── Block 1 ──
  private loadRoles(): void {
    this.loadingRoles.set(true);
    this.processService.listRolesNeeded(this.projectId).subscribe(roles => {
      this.roles.set(roles);
      this.draftMain = {};
      this.draftSub = {};
      this.absenceMap = {};
      for (const r of roles) {
        this.draftMain[r.roleCode] = r.currentAssignee?.userId ?? null;
        this.draftSub[r.roleCode] = r.currentAssignee?.substituteUserId ?? null;
        // V44 — seed absence from the server: main person, substitute, and
        // every candidate. Null when not absent / absence already ended.
        const mainId = r.currentAssignee?.userId;
        if (mainId) this.absenceMap[mainId] = r.currentAssignee?.absentUntil ?? null;
        const subId = r.currentAssignee?.substituteUserId;
        if (subId) this.absenceMap[subId] = r.currentAssignee?.substituteAbsentUntil ?? null;
        for (const c of r.candidates ?? []) {
          this.absenceMap[c.userId] = c.absentUntil ?? null;
        }
      }
      this.rolesDirty.set(false);
      this.loadingRoles.set(false);
    });
  }

  selectOptions(r: RoleNeeded): { userId: string; label: string }[] {
    return (r.candidates ?? []).map(c => {
      const parts = [c.userName];
      if (c.isOwner) parts.push('(gérant)');
      // V44 — show the absence hint next to absent people in both dropdowns.
      if (c.absentUntil) parts.push(`(absent jusqu'au ${this.fmtDate(c.absentUntil)})`);
      return { userId: c.userId, label: parts.join(' ') };
    });
  }

  saveRoles(): void {
    const items = this.roles()
      .filter(r => this.draftMain[r.roleCode])
      .map(r => ({
        roleCode: r.roleCode,
        userId: this.draftMain[r.roleCode]!,
        substituteUserId: this.draftSub[r.roleCode] ?? null,
      }));
    if (items.length === 0) {
      this.msgs.add({ severity: 'warn', summary: 'Rien à enregistrer', detail: 'Sélectionnez au moins une personne.' });
      return;
    }
    this.savingRoles.set(true);
    this.processService.upsertRoleAssignees(this.projectId, { items }).subscribe(updated => {
      this.savingRoles.set(false);
      if (updated) {
        this.rolesDirty.set(false);
        this.msgs.add({ severity: 'success', summary: 'Rôles enregistrés', detail: 'Remplaçants mis à jour.' });
        this.loadRoles();
      }
    });
  }

  // ── Absence ──
  mainAbsence(r: RoleNeeded): string | null {
    return this.absenceMap[r.currentAssignee?.userId ?? ''] ?? null;
  }

  subAbsence(r: RoleNeeded): string | null {
    return this.absenceMap[r.currentAssignee?.substituteUserId ?? ''] ?? null;
  }

  fmtDate(iso: string | null): string {
    if (!iso) return '—';
    const d = new Date(iso);
    if (isNaN(d.getTime())) return iso;
    return d.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  openAbsencePicker(userId: string): void {
    this.absencePickerUserId.set(userId);
    this.absenceDate = null;
    this.absenceError.set('');
  }

  confirmAbsence(): void {
    const userId = this.absencePickerUserId();
    if (!userId || !this.absenceDate) return;
    const iso = this.absenceDate.toISOString().split('T')[0];
    this.userService.setAbsence(userId, iso).subscribe(result => {
      if (result.ok) {
        this.absencePickerUserId.set(null);
        this.msgs.add({ severity: 'success', summary: 'Absence enregistrée', detail: 'Le remplaçant prendra le relais.' });
        // V44 — reload roles from the server so the absence badge reflects
        // the persisted state (not only the in-memory map).
        this.loadRoles();
      } else {
        this.absenceError.set(result.error ?? 'Erreur');
      }
    });
  }

  endAbsence(userId: string | null): void {
    if (!userId) return;
    this.userService.setAbsence(userId, null).subscribe(result => {
      if (result.ok) {
        this.msgs.add({ severity: 'success', summary: 'Fin d\u2019absence', detail: 'La personne est de nouveau disponible.' });
        // V44 — reload roles from the server so the absence badge clears from
        // the persisted state (not only the in-memory map).
        this.loadRoles();
      } else {
        this.msgs.add({ severity: 'error', summary: 'Erreur', detail: result.error ?? 'Erreur' });
      }
    });
  }

  // ── Block 2 ──
  loadRules(): void {
    this.loadingRules.set(true);
    this.rulesError.set(false);
    this.processService.listProjectTemplateConfigs(this.projectId).subscribe({
      next: cfgs => {
        this.ruleConfigs = cfgs;
        this.ruleErrors = {};
        this.loadingRules.set(false);
      },
      error: () => { this.ruleConfigs = []; this.rulesError.set(true); this.loadingRules.set(false); }
    });
  }

  onRuleToggle(cfg: ProjectTemplateConfig, enabled: boolean): void {
    const prevEnabled = cfg.enabled;
    cfg.enabled = enabled;
    this.ruleErrors[cfg.templateKey] = '';
    this.saveRule(cfg, prevEnabled, null);
  }

  saveThreshold(cfg: ProjectTemplateConfig): void {
    const prevThreshold = cfg.amountThresholdOverride;
    this.ruleErrors[cfg.templateKey] = '';
    this.saveRule(cfg, null, prevThreshold);
  }

  private saveRule(cfg: ProjectTemplateConfig, prevEnabled: boolean | null, prevThreshold: number | null | undefined): void {
    this.processService.assignTemplate(this.projectId, {
      templateKey: cfg.templateKey,
      enabled: cfg.enabled,
      defaultForSubjectType: cfg.defaultForSubjectType ?? null,
      amountThresholdOverride: cfg.amountThresholdOverride ?? null,
    }).subscribe(result => {
      if (result.ok) {
        this.msgs.add({ severity: 'success', summary: 'Règle mise à jour', detail: cfg.templateName });
      } else {
        // Revert to previous values.
        if (prevEnabled !== null) cfg.enabled = prevEnabled;
        if (prevThreshold !== undefined) cfg.amountThresholdOverride = prevThreshold ?? null;
        this.ruleErrors[cfg.templateKey] = result.error ?? 'Erreur';
      }
    });
  }

  toNum(v: any): number | null {
    if (v === null || v === undefined || v === '') return null;
    const n = typeof v === 'number' ? v : Number(String(v).replace(',', '.'));
    return isNaN(n) ? null : n;
  }

  // ── Block 3 ──
  loadPending(): void {
    this.loadingPending.set(true);
    this.pendingError.set(false);
    this.processService.listPendingApprovals(this.projectId).subscribe({
      next: list => { this.pending.set(list); this.loadingPending.set(false); },
      error: () => { this.pending.set([]); this.pendingError.set(true); this.loadingPending.set(false); }
    });
  }
}
