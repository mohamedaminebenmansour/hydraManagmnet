import { Component, OnInit, OnDestroy, HostListener, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { DatePipe } from '@angular/common';
import { ButtonModule } from 'primeng/button';
import { RouterLink } from '@angular/router';
import { forkJoin, of } from 'rxjs';
import { catchError, first, map } from 'rxjs/operators';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { ToggleSwitchModule } from 'primeng/toggleswitch';
import { TabsModule } from 'primeng/tabs';
import { DialogModule } from 'primeng/dialog';
import { TagModule } from 'primeng/tag';
import { ChipModule } from 'primeng/chip';
import { BadgeModule } from 'primeng/badge';
import { CardModule } from 'primeng/card';
import { TooltipModule } from 'primeng/tooltip';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { ProcessService } from '@app/core/services/process.service';
import { MyTask, STATUS_INFO } from '@app/core/models/process.model';
import { FolderAccessService } from '@app/core/services/folder-access.service';
import { UserService } from '@app/core/services/user.service';
import { CashService } from '@app/core/services/cash.service';
import { balanceText, formatAmount } from '@app/core/models/cash.model';
import {
  Project, ProjectFolder, ProjectMember, ProjectRole,
  PROJECT_TYPE_LABELS, PROJECT_ROLE_OPTS, PROJECT_ROLE_LABELS
} from '@app/core/models/project.model';
import { folderTotalCount } from '@app/core/models/folder.model';
import { UserOptionDto, UserDto } from '@app/core/models/user.model';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { OuvragesTabComponent } from './ouvrages-tab.component'; // PHASE-OUVRAGE-EXTRACT
import { ProjectRulesTabComponent } from './project-rules-tab.component';
import { BordereauTabComponent } from './bordereau-tab.component';
import {
  typeVisual, statusVisual, folderIcon,
  processTypeVisual, roleVisual, stepStatusVisual,
  avatarGradient, initials,
} from '@app/shared/hydra-design';
import { FolderAccessDialogComponent } from './folder-access-dialog.component';
import { SiteDashboardComponent } from '@app/features/cash/dashboard/site.component';
import { ProjectRoleAssigneesComponent } from './project-role-assignees.component';

@Component({
    selector: 'app-project-detail',
    imports: [
        FormsModule,
        ButtonModule,
        InputTextModule,
        SelectModule,
        ToggleSwitchModule,
        TabsModule,
        DialogModule,
        TagModule,
        ChipModule,
        BadgeModule,
        CardModule,
        TooltipModule,
        RouterLink,
        DatePipe,
        EmptyStateComponent,
        LoadErrorComponent,
        OuvragesTabComponent,
        ProjectRulesTabComponent,
        BordereauTabComponent,
        FolderAccessDialogComponent,
        ProjectRoleAssigneesComponent,
        SiteDashboardComponent
    ],
    templateUrl: './project-detail.component.html',
    styleUrl: './project-detail.component.scss'
})
export class ProjectDetailComponent implements OnInit, OnDestroy {
  private projectService = inject(ProjectService);
  private processService = inject(ProcessService);
  private folderAccessService = inject(FolderAccessService);
  private userService = inject(UserService);
  private cashService = inject(CashService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);

  project = signal<Project | null>(null);
  /** Bumped on every ouvrage change so the Bordereau tab reloads its ouvrage list. */
  ouvragesVersion = signal(0);
  members = signal<ProjectMember[]>([]);
  membersLoading = signal(true);
  membersError = signal(false);
  foldersLoading = signal(true);
  foldersError = signal(false);
  usersError = signal(false);
  processesError = signal(false);
  folders = signal<ProjectFolder[]>([]);
  /** Dossiers tab: main folders only (sub-folders are listed when a main folder is opened). */
  mainFolders = computed(() => this.folders().filter(f => !f.parentId));
  /** Documents in a main folder and its sub-folders. */
  folderCount(f: ProjectFolder): number {
    return folderTotalCount(this.folders(), f);
  }
  folderAccessCounts = signal<Record<string, number>>({});
  users = signal<UserDto[]>([]);

  loading = signal(true);
  notFound = signal(false);
  processesLoading = signal(false);
  projectId: string | null = null;
  activeTab = signal<string | number>(this.route.snapshot.queryParamMap?.get('onglet') === 'equipe' ? '1' : 'b'); // b = L'essentiel, 0 = Dossiers, 1 = Équipe
  processes = signal<MyTask[]>([]);

  readonly roleOpts = PROJECT_ROLE_OPTS;

  readonly addRoleBtns = [
    { value: 'ADMIN' as ProjectRole, icon: 'pi pi-shield', color: '#dc2626' },
    { value: 'MANAGER' as ProjectRole, icon: 'pi pi-briefcase', color: '#f97316' },
    { value: 'ENGINEER' as ProjectRole, icon: 'pi pi-cog', color: '#2563eb' },
    { value: 'VIEWER' as ProjectRole, icon: 'pi pi-eye', color: '#6b7280' },
  ];

  // add dialog
  showAddDialog = false;
  addUserId: string | null = null;
  addFilter = '';
  addRole: ProjectRole = 'ENGINEER';
  addCanUpload = false;

  // edit dialog
  showEditDialog = false;
  editTarget: ProjectMember | null = null;
  editRole: ProjectRole = 'ENGINEER';
  editCanUpload = false;

  // remove dialog
  showRemoveDialog = false;
  removeTarget: ProjectMember | null = null;

  // folder access dialog
  showAccessDialog = false;
  accessFolder: ProjectFolder | null = null;

  canManage = computed(() => this.auth.can(PERM.PROJECT_ASSIGN) || this.auth.can(PERM.PROJECT_WRITE));

  canWrite = computed(() => this.auth.can(PERM.PROJECT_WRITE));

  // TASK 5 — money actions of the chantier strip (form re-checks CASH_SUBMIT
  // for « Envoyer pour validation », CASH_DRAFT for draft saving)
  canSeeCash = this.auth.can(PERM.CASH_READ);
  canPay = computed(() => this.auth.can(PERM.CASH_DRAFT));
  canReceive = computed(() => this.auth.can(PERM.CASH_DRAFT));

  // Aides visuelles pour le template (langage icône + couleur)
  tv = typeVisual;
  sv = statusVisual;
  fi = folderIcon;

  stats = computed(() => ({
    folders: this.folders().length,
    members: this.members().length,
    processes: this.processes().length,
    ouvrages: 0 // PHASE-OUVRAGE-EXTRACT — the Ouvrages tab is a standalone
                // component; the count is shown inside it. The hero tile
                // shows "—" until the tab loads. To avoid a circular dep
                // (project-detail → ouvrages-tab → project-detail), we
                // don't track the count here.
  }));

  // Configurer l'accès aux dossiers : visible pour ADMIN / OWNER (PROJECT_ASSIGN/PROJECT_MANAGE)
  canConfigureProject = computed(() => this.auth.can(PERM.PROJECT_ASSIGN) || this.auth.can(PERM.PROJECT_MANAGE));

  // Users not yet on this project, shaped for the picker list.
  // Now includes roleCodes so we can display the person's business role in the dialog.
  availableUserOpts = computed(() => {
    const ids = new Set(this.members().map(m => m.userId));
    return this.users()
      .filter(u => !ids.has(u.id))
      .map(u => ({
        value: u.id,
        name: u.fullName || u.email,
        email: u.email,
        roleCodes: u.roleCodes ?? [],
        gradient: avatarGradient(u.id),
        initials: initials(u.fullName),
      }));
  });

  ngOnInit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    this.projectId = id;
    if (!id) { this.notFound.set(true); this.loading.set(false); return; }

    this.projectService.get(id).subscribe({
      next: p => this.project.set(p),
      error: (err) => {
        // 403 â†’ not a member; 404 â†’ missing. Backend still enforces membership.
        this.loading.set(false);
        this.notFound.set(true);
        if (err.status !== 403 && err.status !== 404) {
          this.msgs.add({ severity: 'error', summary: 'Erreur', detail: 'Chargement impossible' });
        }
      }
    });

    this.loadMembers();
    this.loadFolders();

    this.loading.set(false);

    if (this.canManage()) { this.loadMemberOptions(); }

    this.loadProcesses();
    this.loadProjectCash();
  }

  loadMembers(): void {
    if (!this.projectId) { return; }
    this.membersLoading.set(true);
    this.membersError.set(false);
    this.projectService.listMembers(this.projectId).subscribe({
      next: list => { this.members.set(list ?? []); this.membersLoading.set(false); },
      error: () => { this.members.set([]); this.membersError.set(true); this.membersLoading.set(false); }
    });
  }

  loadFolders(): void {
    if (!this.projectId) { return; }
    this.foldersLoading.set(true);
    this.foldersError.set(false);
    this.projectService.listFolders(this.projectId).subscribe({
      next: list => {
        this.folders.set(list ?? []);
        this.foldersLoading.set(false);
        this.loadFolderAccessCounts();
      },
      error: () => { this.folders.set([]); this.foldersError.set(true); this.foldersLoading.set(false); }
    });
  }

  loadMemberOptions(): void {
    // Use list() (full UserDto with roleCodes) instead of options() (lightweight)
    // so we can display the person's business role when adding them to the team.
    this.usersError.set(false);
    this.userService.list().subscribe({
      next: list => this.users.set(list ?? []),
      error: () => { this.users.set([]); this.usersError.set(true); }
    });
  }

  isActive(): boolean { return (this.project()?.status ?? 'ACTIF') === 'ACTIF'; }

  typeLabel(t: string | null | undefined): string {
    return t ? (PROJECT_TYPE_LABELS[t] ?? t) : '';
  }

  roleLabel(r: string | null | undefined): string {
    return r ? (PROJECT_ROLE_LABELS[r] ?? r) : '—';
  }

  taskStatusFrench(status: string): string {
    const m: Record<string, string> = {
      PENDING: 'En attente',
      DONE: 'Terminé',
      REJECTED: 'Refusé',
    };
    return m[status] ?? status;
  }

  roleSeverity(r: string | null | undefined): 'success' | 'info' | 'secondary' {
    if (r === 'ADMIN' || r === 'MANAGER') { return 'success'; }
    if (r === 'ENGINEER') { return 'info'; }
    return 'secondary';
  }

  fmtDate(iso: string | null | undefined): string {
    if (!iso) { return '—'; }
    const d = new Date(iso);
    if (isNaN(d.getTime())) { return iso; }
    return d.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
  }

  back(): void { this.router.navigate(['/projects']); }

  /** Listen for the "open-rules-tab" custom event from the read-only role-assignees component. */
  @HostListener('window:open-rules-tab')
  onOpenRulesTab(): void {
    this.activeTab.set('4');
  }

  ngOnDestroy(): void {}

  /** Ouvrir la modification du chantier courant (réutilise le dialogue du composant liste). */
  openEditFromDetail(): void {
    this.router.navigate(['/projects'], { queryParams: { edit: this.projectId } });
  }

  openFolder(f: { id: string }): void {
    if (!this.projectId) { return; }
    this.router.navigate(['/projects', this.projectId, 'folders', f.id]);
  }

  openAdd(): void {
    this.addUserId = null;
    this.addFilter = '';
    this.addRole = 'ENGINEER';
    this.addCanUpload = false;
    this.showAddDialog = true;
  }

  selectedAddUser(): { value: string; name: string; email: string } | null {
    return this.availableUserOpts().find(u => u.value === this.addUserId) ?? null;
  }

  setAddRole(role: ProjectRole): void {
    this.addRole = role;
  }

  isAddRoleSelected(role: ProjectRole): boolean {
    return this.addRole === role;
  }

  filteredUsers(): { value: string; name: string; email: string; roleCodes: string[]; gradient: string; initials: string }[] {
    const q = this.addFilter.trim().toLowerCase();
    const list = this.availableUserOpts();
    if (!q) { return list; }
    return list.filter(u =>
      u.name.toLowerCase().includes(q) || u.email.toLowerCase().includes(q));
  }

  saveAdd(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id || !this.addUserId) { return; }
    this.projectService.addMember(id, {
      userId: this.addUserId,
      projectRole: this.addRole,
      canUpload: this.addCanUpload
    }).subscribe({
      next: () => {
        this.msgs.add({ severity: 'success', summary: 'Membre ajouté' });
        this.showAddDialog = false;
        this.reloadMembers();
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err.error?.message ?? 'Ajout impossible' })
    });
  }

  openEdit(m: ProjectMember): void {
    this.editTarget = m;
    this.editRole = (m.projectRole as ProjectRole) ?? 'ENGINEER';
    this.editCanUpload = !!m.canUpload;
    this.showEditDialog = true;
  }

  saveEdit(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id || !this.editTarget) { return; }
    this.projectService.updateMember(id, this.editTarget.userId, {
      projectRole: this.editRole,
      canUpload: this.editCanUpload
    }).subscribe({
      next: () => {
        this.msgs.add({ severity: 'success', summary: 'Membre modifié' });
        this.showEditDialog = false;
        this.reloadMembers();
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err.error?.message ?? 'Modification impossible' })
    });
  }

  confirmRemove(m: ProjectMember): void {
    this.removeTarget = m;
    this.showRemoveDialog = true;
  }

  doRemove(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id || !this.removeTarget) { return; }
    this.projectService.removeMember(id, this.removeTarget.userId).subscribe({
      next: () => {
        this.msgs.add({ severity: 'success', summary: 'Membre retiré' });
        this.showRemoveDialog = false;
        this.reloadMembers();
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err.error?.message ?? 'Retrait impossible' })
    });
  }

  private reloadMembers(): void {
    const id = this.route.snapshot.paramMap.get('id');
    if (!id) { return; }
    this.projectService.listMembers(id).subscribe({
      next: list => this.members.set(list ?? []),
      error: () => { /* keep current list */ }
    });
  }

  private loadFolderAccessCounts(): void {
    const projectId = this.projectId;
    if (!projectId) return;
    const folderIds = this.folders().map(f => f.id).filter(Boolean);
    if (!folderIds.length) return;
    forkJoin(folderIds.map(fid =>
      this.folderAccessService.list(projectId, fid).pipe(
        map(accs => ({ fid, count: accs.filter(a => a.userId == null).length })),
        catchError(() => of({ fid, count: 0 }))
      )
    )).subscribe(results => {
      const counts: Record<string, number> = {};
      results.forEach(r => counts[r.fid] = r.count);
      this.folderAccessCounts.set(counts);
    });
  }

  badgeCount(folderId: string): number {
    return this.folderAccessCounts()[folderId] ?? 0;
  }

  openAccess(folder: ProjectFolder): void {
    this.accessFolder = folder;
    this.showAccessDialog = true;
  }

  onAccessSaved(): void {
    this.showAccessDialog = false;
    this.accessFolder = null;
    this.loadFolderAccessCounts();
  }

  /** Load processes for this project (graceful 404 -> empty list). */
  loadProcesses(): void {
    if (!this.projectId) { return; }
    this.processesLoading.set(true);
    this.processesError.set(false);
    this.processService.listByProject(this.projectId).subscribe({
      next: (list) => { this.processes.set(list ?? []); this.processesLoading.set(false); },
      error: () => { this.processes.set([]); this.processesError.set(true); this.processesLoading.set(false); },
    });
  }

  /** Start a new process for this project. */
  startProcess(): void {
    this.router.navigate(['/processes/start'], {
      queryParams: { projectId: this.projectId },
    });
  }

  /** Start a payment approval process for this project (1-click from chantier). */
  startPaymentApproval(): void {
    this.router.navigate(['/processes/start'], {
      queryParams: { projectId: this.projectId, template: 'PAYMENT_APPROVAL' },
    });
  }

  addFolder(): void {
    this.msgs.add({ severity: 'info', summary: 'Dossier', detail: 'Creation de dossier a implementer' });
  }

  // ───────────────────────────────────────────────────────────────────
  //  PROCESS HELPERS — for the rich Processus tab cards
  // ───────────────────────────────────────────────────────────────────

  procTypeIcon = (key: string | undefined): string => processTypeVisual(key).icon;
  procTypeColor = (key: string | undefined): string => processTypeVisual(key).color;
  procTypeGradient = (key: string | undefined): string => processTypeVisual(key).gradient;
  roleIcon = (role: string | undefined): string => roleVisual(role).icon;
  roleColor = (role: string | undefined): string => roleVisual(role).color;
  roleLabelFR = (role: string | undefined): string => roleVisual(role).label;

  procStatusClass(status: string | undefined): string {
    const s = String(status ?? '').toUpperCase();
    if (s === 'COMPLETED' || s === 'DONE') return 'st-done';
    if (s === 'RUNNING' || s === 'PENDING') return 'st-pending';
    if (s === 'REJECTED') return 'st-rejected';
    if (s === 'CANCELLED' || s === 'SKIPPED') return 'st-skipped';
    return 'st-pending';
  }

  procStatusIcon(status: string | undefined): string {
    return stepStatusVisual(status).icon;
  }

  procStatusLabel(status: string | undefined): string {
    return stepStatusVisual(status).label;
  }

  /** Safe progress percent for template use (no Math object needed). */
  progressPct(total: number | undefined, current: number | undefined): number {
    if (!total || total <= 0) return 0;
    return Math.round(((current ?? 0) / total) * 100);
  }

  /** Expose roleVisual from hydra-design for template use. */
  roleV = roleVisual;

  /** Pick the user's main business role for the avatar border color. */
  userMainRoleColor(roleCodes: string[] | undefined): string {
    if (!roleCodes?.length) return '#64748b';
    const priority = ['OWNER', 'DIRECTION', 'CHEF_PROJET', 'CONDUCTEUR', 'INGENIEUR', 'BUREAU',
      'QA', 'DOC_CTRL', 'ACHAT', 'FINANCE', 'CHEF_CHANTIER', 'HSE', 'SOUS_TRAITANT'];
    for (const p of priority) {
      if (roleCodes.includes(p)) return roleVisual(p).color;
    }
    return roleVisual(roleCodes[0]).color;
  }

  // ───────────────────────────────────────────────────────────────────
  //  ARGENT DU CHANTIER — project cash pot (Phase 1 Trésorerie)
  // ───────────────────────────────────────────────────────────────────

  projectPot = signal<any | null>(null);
  projectPotBalance = signal<number | null | undefined>(undefined);
  readonly balanceText = balanceText;
  cashLoading = signal(false);


  /** Load (and auto-ensure) this project's cash pot, then its balance. */
  loadProjectCash(): void {
    if (!this.projectId || !this.canSeeCash) return;
    this.cashLoading.set(true);
    this.cashService.ensureProjectPot(this.projectId).subscribe(pot => {
      if (pot) {
        this.projectPot.set(pot);
        this.cashService.getBalance(pot.id).subscribe(bal => {
          this.projectPotBalance.set(bal);
          this.cashLoading.set(false);
        });
      } else {
        this.cashLoading.set(false);
      }
    });
  }

  payFromProjectPot(): void {
    const pot = this.projectPot();
    if (!pot) return;
    this.router.navigate(['/tresorerie/operations/new'], {
      queryParams: { fromPotId: pot.id, projectId: this.projectId, type: 'OUT' },
    });
  }

  receiveToProjectPot(): void {
    const pot = this.projectPot();
    if (!pot) return;
    this.router.navigate(['/tresorerie/operations/new'], {
      queryParams: { toPotId: pot.id, projectId: this.projectId, type: 'IN' },
    });
  }

  viewProjectPot(): void {
    const pot = this.projectPot();
    if (!pot) return;
    this.router.navigate(['/tresorerie/caisses', pot.id]);
  }

  /** PHASE-OUVRAGE-EXTRACT — re-fetch the project so ouvrageSummary on the
   *  hero strip updates after an ouvrage is created/updated/deleted in the
   *  Ouvrages tab (which is now a standalone component). */
  onOuvragesChanged(): void {
    if (!this.projectId) { return; }
    this.ouvragesVersion.update(v => v + 1);
    this.projectService.get(this.projectId).subscribe({
      next: p => this.project.set(p),
      error: () => { /* keep current project */ }
    });
  }
}
