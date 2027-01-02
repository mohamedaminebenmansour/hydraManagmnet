import { AfterViewInit, Component, OnInit, computed, inject, signal, ViewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute } from '@angular/router';
import { InputTextModule } from 'primeng/inputtext';
import { TableModule } from 'primeng/table';
import { SelectModule } from 'primeng/select';
import { TooltipModule } from 'primeng/tooltip';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { UserService } from '@app/core/services/user.service';
import { UserDto, UserSummary } from '@app/core/models/user.model';
import { ViewModeService } from '@app/core/view-mode.service';
import { EmptyStateComponent } from '@app/shared/empty-state.component';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { roleVisual, avatarGradient, initials } from '@app/shared/hydra-design';
import { userStatusVisual } from './user-status';
import { LeaveDialogComponent } from './leave-dialog.component';
import { UserPanelComponent } from './user-panel.component';
import { PeopleAddComponent } from './people-add.component';
import { UserCreateDialogComponent } from './user-create-dialog.component';
import { saveFile } from '@app/shared/list/list-state';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';

@Component({
    selector: 'app-users',
    imports: [PageComponent, ButtonComponent, FormsModule, InputTextModule, TableModule, SelectModule, TooltipModule, EmptyStateComponent, LoadErrorComponent, UserPanelComponent, PeopleAddComponent, UserCreateDialogComponent, LeaveDialogComponent],
    templateUrl: './users.component.html',
    styleUrl: './users.component.scss'
})
export class UsersComponent implements OnInit, AfterViewInit {
  private userService = inject(UserService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);
  private viewModeService = inject(ViewModeService);
  private route = inject(ActivatedRoute);

  users = signal<UserDto[]>([]);
  summary = signal<UserSummary | null>(null);
  loadError = signal(false);
  mailEnabled = signal(false);

  viewMode = this.viewModeService.forPage('users', 'table');

  // Filters
  // T340: a signal behind the box. As a plain field, the list kept its first answer and the words typed filtered nothing.
  private readonly searchText_ = signal<string>('');
  get searchText(): string { return this.searchText_(); }
  set searchText(v: string) { this.searchText_.set(v); }
  filterStatus = signal<string | null>(null);
  filterStatusVal: string | null = null;
  private readonly filterChantier_ = signal<string | null>(null);
  get filterChantier(): string | null { return this.filterChantier_(); }
  set filterChantier(v: string | null) { this.filterChantier_.set(v); }
  filterRole = signal<string | null>(null);

  // Row menu
  rowMenuUser = signal<UserDto | null>(null);
  /** T454: the whole team in one table. */
  protected readonly many = signal(false);
  /** The person whose account is being closed. */
  leaving = signal<UserDto | null>(null);

  @ViewChild(UserPanelComponent) panel!: UserPanelComponent;
  @ViewChild(UserCreateDialogComponent) createDialog!: UserCreateDialogComponent;

  canCreate = computed(() => this.auth.can(PERM.USER_CREATE));

  statusOptions = [
    { label: 'Tous', value: null },
    { label: 'Actifs', value: 'ACTIVE' },
    { label: 'Jamais connectés', value: 'PENDING' },
    { label: 'Inactifs', value: 'INACTIVE' },
  ];

  chantierOptions = computed(() => {
    const names = new Set<string>();
    for (const u of this.users()) {
      for (const p of u.projectNames ?? []) names.add(p);
    }
    return [...names].sort().map(n => ({ label: n, value: n }));
  });

  filtered = computed(() => {
    let list = this.users();
    const s = this.searchText.trim().toLowerCase();
    if (s) {
      list = list.filter(u =>
        u.fullName.toLowerCase().includes(s) ||
        u.email.toLowerCase().includes(s) ||
        (u.phone ?? '').toLowerCase().includes(s));
    }
    const st = this.filterStatus();
    if (st === 'DORMANT') {
      list = list.filter(u => this.isDormant(u));
    } else if (st === 'EXCEPTION') {
      // not filterable client-side; show all (the counter is just a badge)
    } else if (st) {
      list = list.filter(u => u.status === st);
    }
    if (this.filterChantier) {
      list = list.filter(u => (u.projectNames ?? []).includes(this.filterChantier!));
    }
    const role = this.filterRole();
    if (role) {
      list = list.filter(u => u.roleCodes.includes(role!));
    }
    return list;
  });

  activeChips = computed(() => {
    const chips: { label: string; remove: () => void }[] = [];
    if (this.searchText) chips.push({ label: `« ${this.searchText} »`, remove: () => { this.searchText = ''; this.applyFilters(); } });
    const st = this.filterStatus();
    if (st) chips.push({ label: this.statusOptions.find(o => o.value === st)?.label ?? st, remove: () => { this.filterStatus.set(null); this.filterStatusVal = null; } });
    if (this.filterChantier) chips.push({ label: this.filterChantier, remove: () => { this.filterChantier = null; } });
    return chips;
  });

  ngOnInit(): void {
    this.load();
    this.userService.roleOptions().subscribe(all => this.roleNames.set(new Map(all.map(r => [r.code, r.label]))));
    this.userService.summary().subscribe({ next: s => this.summary.set(s), error: () => {} });
    // U5: read ?role=CODE to preselect the filter (from the roles page)
    const roleCode = this.route.snapshot.queryParamMap.get('role');
    if (roleCode) this.filterRole.set(roleCode);
    this.auth.check().subscribe(() => {});
  }

  load(): void {
    this.loadError.set(false);
    this.userService.list().subscribe({
      next: (u) => { this.users.set(u ?? []); },
      error: () => { this.loadError.set(true); this.users.set([]); }
    });
  }

  setView(mode: 'table' | 'cards'): void {
    this.viewModeService.set('users', mode);
  }

  applyFilters(): void {
    // signals are reactive; this just triggers change detection
  }

  onStatusFilter(v: string | null): void {
    this.filterStatus.set(v);
  }

  openPanel(u: UserDto): void {
    this.rowMenuUser.set(null);
    if (this.panel) {
      this.panel.open(u);
    }
  }

  onUserChanged(u: UserDto): void {
    this.users.update(list => list.map(x => x.id === u.id ? u : x));
  }

  onCreated(u: UserDto): void {
    this.users.update(list => [...list, u]);
    this.userService.roleOptions().subscribe(all => this.roleNames.set(new Map(all.map(r => [r.code, r.label]))));
    this.userService.summary().subscribe({ next: s => this.summary.set(s), error: () => {} });
  }

  /** T157: ?creer=CHEF_CHANTIER opens the form with this role. */
  ngAfterViewInit(): void {
    const role = this.route.snapshot.queryParamMap.get('creer');
    if (role) setTimeout(() => this.createDialog?.show(role));
  }

  onTempPw(e: { name: string; pw: string }): void {
    if (this.createDialog) {
      this.createDialog.showTempPassword(e.name, e.pw);
    }
  }

  showCreate(): void {
    if (this.createDialog) this.createDialog.show();
  }

  resetPw(u: UserDto): void {
    this.rowMenuUser.set(null);
    this.userService.resetPassword(u.id).subscribe({
      next: (r) => {
        if (r.temporaryPassword && this.createDialog) {
          this.createDialog.showTempPassword(u.fullName, r.temporaryPassword);
        }
        this.msgs.add({ severity: 'info', summary: 'Mot de passe réinitialisé' });
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' })
    });
  }

  sendLink(u: UserDto): void {
    this.rowMenuUser.set(null);
    this.userService.sendResetLink(u.id).subscribe({
      next: () => this.msgs.add({ severity: 'success', summary: 'Lien envoyé', detail: `à ${u.email}` }),
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' })
    });
  }

  resendInvite(u: UserDto): void {
    this.rowMenuUser.set(null);
    this.userService.resendInvitation(u.id).subscribe({
      next: () => this.msgs.add({ severity: 'success', summary: 'Invitation renvoyée', detail: `à ${u.email}` }),
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' })
    });
  }

  exporting = signal(false);

  toggleActive(u: UserDto): void {
    this.rowMenuUser.set(null);
    if (u.isActive) return this.leaving.set(u);
    this.userService.activate(u.id).subscribe({
      next: () => {
        this.msgs.add({ severity: 'success', summary: 'Compte réactivé' });
        this.load();
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' })
    });
  }

  /** T222: the server writes the lines the filters show. */
  exportExcel(): void {
    this.exporting.set(true);
    const asked = { q: this.searchText.trim(), status: this.filterStatus(), project: this.filterChantier, role: this.filterRole() };
    this.userService.excel(Object.fromEntries(Object.entries(asked).filter(([, v]) => v && v !== 'EXCEPTION').map(([k, v]) => [k, String(v)]))).subscribe({
      next: file => { this.exporting.set(false); saveFile(file, 'utilisateurs.xlsx'); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }

  // ── helpers ────────────────────────────────────────────────────────
  avatarFor(u: UserDto): string {
    return u.roleCodes.length > 0 ? roleVisual(u.roleCodes[0]).color : avatarGradient(u.email);
  }
  initialsFor(u: UserDto): string { return initials(u.fullName); }
  firstRoles(u: UserDto): string[] { return u.roleCodes.slice(0, 2); }
  allRolesTooltip(u: UserDto): string {
    return u.roleCodes.map(c => this.roleVisual(c).label).join(', ');
  }
  statusVisual(status?: string) { return userStatusVisual(status); }
  /** The name of the role as the company wrote it, never its code. */
  private readonly roleNames = signal(new Map<string, string>());
  roleVisual(code: string) { const v = roleVisual(code); return { ...v, label: this.roleNames().get(code) ?? v.label }; }

  isDormant(u: UserDto): boolean {
    if (!u.lastLoginAt) return false;
    const d = new Date(u.lastLoginAt);
    return !isNaN(d.getTime()) && (Date.now() - d.getTime()) > 30 * 24 * 3600000;
  }

  lastLoginLabel(u: UserDto): string {
    if (!u.lastLoginAt) return 'Jamais';
    const d = new Date(u.lastLoginAt);
    if (isNaN(d.getTime())) return 'Jamais';
    const diff = Date.now() - d.getTime();
    const h = Math.floor(diff / 3600000);
    if (h < 1) return "à l'instant";
    if (h < 24) return `il y a ${h} h`;
    const days = Math.floor(h / 24);
    if (days < 30) return `il y a ${days} j`;
    return d.toLocaleDateString('fr-FR');
  }

  fullDate(iso: string | null | undefined): string {
    if (!iso) return '';
    const d = new Date(iso);
    return isNaN(d.getTime()) ? '' : d.toLocaleString('fr-FR');
  }
}
