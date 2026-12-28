import { Component, Input, OnInit, computed, inject, signal } from '@angular/core';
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
import { AlertComponent } from '@app/shared/ui/alert.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * ProjectRulesTabComponent — the "Règles" tab on the chantier page.
 * Three blocks: Rôles (main + substitute + absence), Règles actives
 * (toggle + threshold with error revert), En attente (pending approvals).
 */
@Component({
    selector: 'app-project-rules-tab',
    imports: [LoadingComponent, AlertComponent, ButtonComponent, FormsModule, InputTextModule, SelectModule, ToggleSwitchModule, DatePickerModule, LoadErrorComponent],
    templateUrl: './project-rules-tab.component.html',
    styleUrl: './project-rules-tab.component.scss'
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
  /** D351: names that no longer count, until the gérant says yes. */
  readonly toConfirm = computed(() => this.roles().filter(r => !!r.toConfirm));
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

  confirmText(r: RoleNeeded): string {
    const n = r.toConfirm!;
    return n.userName + (n.substituteUserName ? `, remplaçant ${n.substituteUserName}` : '')
      + '. Ce choix ne vient pas du gérant : il ne compte plus tant que vous ne l\'avez pas confirmé.';
  }

  confirmName(r: RoleNeeded): void {
    const n = r.toConfirm!;
    this.savingRoles.set(true);
    this.processService.upsertRoleAssignees(this.projectId, { items: [{ roleCode: r.roleCode, userId: n.userId, substituteUserId: n.substituteUserId }] }).subscribe(done => {
      this.savingRoles.set(false);
      if (!done) return;
      this.msgs.add({ severity: 'success', summary: 'Personne confirmée', detail: n.userName });
      this.loadRoles();
    });
  }

  removeName(r: RoleNeeded): void {
    this.processService.deleteRoleAssignee(this.projectId, r.roleCode).subscribe(done => {
      if (!done) return;
      this.msgs.add({ severity: 'success', summary: 'Personne retirée', detail: 'HYDRA demande à qui a ce rôle sur le chantier.' });
      this.loadRoles();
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

  /** T301: why the rule is on or off, in words. */
  ruleState(cfg: ProjectTemplateConfig): string {
    if (cfg.replacedBy) return `Remplacée par « ${cfg.replacedBy} »`;
    if (!cfg.enabled) return 'Désactivée sur ce chantier';
    return cfg.chosenHere ? 'Activée pour ce chantier' : 'Activée (règle de l\'entreprise)';
  }

  /** A rule that stops can bring another one back: the server says the new state of all. */
  private readRulesAgain(): void {
    this.processService.listProjectTemplateConfigs(this.projectId).subscribe({ next: cfgs => this.ruleConfigs = cfgs, error: () => this.loadRules() });
    if (!this.rolesDirty()) this.loadRoles();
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
        this.readRulesAgain();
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
