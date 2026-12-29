import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { HttpClient } from '@angular/common/http';
import { InputTextModule } from 'primeng/inputtext';
import { DialogModule } from 'primeng/dialog';
import { CheckboxModule } from 'primeng/checkbox';
import { MessageService } from 'primeng/api';
import { PERM_GROUPS, PERM_SENTENCES } from '../../core/permissions';
import { roleVisual, type RoleVisual } from '../../shared/hydra-design';
import { userStatusVisual, type UserStatusVisual } from '../users/user-status';
import { EmptyStateComponent } from '../../shared/empty-state.component';
import { LoadErrorComponent } from '../../shared/load-error.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ChoiceComponent } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { RoleScope, SCOPE_CHOICES, SCOPE_HELP, SCOPE_WORDS } from './role-scope';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

interface RoleRow {
  id: string;
  code: string;
  label: string;
  isSystem: boolean;
  permissions: string[];
  userCount?: number;
  moduleKeys?: string[];
  scope: RoleScope;
}

interface PermRow { id: string; description: string | null; }

interface RoleUserRow {
  id: string;
  fullName: string;
  email: string;
  status: string;
}

interface PermGroup {
  key: string;
  icon: string;
  title: string;
  ids: string[];
}

@Component({
    selector: 'app-role-detail',
    imports: [LoadingComponent, PageComponent, ButtonComponent, HistoryComponent, FormsModule,
        InputTextModule,
        DialogModule,
        CheckboxModule,
        EmptyStateComponent,
        LoadErrorComponent,
        ChoiceComponent, FieldComponent, IconComponent,
    ],
    templateUrl: './role-detail.component.html',
    styleUrl: './role-detail.component.scss'
})
export class RoleDetailComponent implements OnInit, OnDestroy {
  private http = inject(HttpClient);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);

  readonly groups: PermGroup[] = PERM_GROUPS;

  readonly role = signal<RoleRow | null>(null);
  readonly loading = signal<boolean>(true);
  readonly loadError = signal<boolean>(false);
  readonly notFound = signal<boolean>(false);

  readonly labelSig = signal<string>('');
  readonly selected = signal<Set<string>>(new Set());
  readonly scope = signal<RoleScope>('ASSIGNED');
  readonly scopeChoices = SCOPE_CHOICES;
  readonly scopeHelp = computed(() => SCOPE_HELP[this.scope()]);
  private original = signal<{ label: string; perms: Set<string>; scope: RoleScope } | null>(null);

  readonly allPermissions = signal<string[]>([]);

  readonly activeTab = signal<'perms' | 'users'>('perms');

  readonly users = signal<RoleUserRow[]>([]);
  readonly usersLoading = signal<boolean>(false);
  readonly usersError = signal<boolean>(false);

  readonly saving = signal<boolean>(false);
  readonly duplicateVisible = signal<boolean>(false);
  readonly duplicateLabel = signal<string>('');
  readonly confirmVisible = signal<boolean>(false);
  readonly confirmMessage = signal<string>('');

  private roleId: string | null = null;

  readonly visual = computed<RoleVisual>(() => roleVisual(this.role()?.code ?? null));
  readonly isSystem = computed<boolean>(() => this.role()?.isSystem ?? false);

  readonly modifications = computed<number>(() => {
    const orig = this.original();
    if (!orig) return 0;
    let n = 0;
    if (this.labelSig().trim() !== orig.label) n++;
    if (this.scope() !== orig.scope) n++;
    const cur = this.selected();
    for (const p of cur) if (!orig.perms.has(p)) n++;
    for (const p of orig.perms) if (!cur.has(p)) n++;
    return n;
  });

  private beforeUnloadHandler = (e: BeforeUnloadEvent): void => {
    if (this.modifications() > 0) {
      e.preventDefault();
      e.returnValue = '';
    }
  };

  ngOnInit(): void {
    this.roleId = this.route.snapshot.paramMap.get('id');
    window.addEventListener('beforeunload', this.beforeUnloadHandler);
    if (!this.roleId) {
      this.notFound.set(true);
      this.loading.set(false);
      return;
    }
    this.http.get<PermRow[]>('/api/roles/permissions').subscribe({
      next: p => this.allPermissions.set((p ?? []).map(x => x.id)),
      error: () => { /* catalog optional */ },
    });
    this.loadRole();
  }

  ngOnDestroy(): void {
    window.removeEventListener('beforeunload', this.beforeUnloadHandler);
  }

  loadRole(): void {
    if (!this.roleId) return;
    this.loading.set(true);
    this.loadError.set(false);
    this.notFound.set(false);
    this.http.get<RoleRow[]>('/api/roles').subscribe({
      next: list => {
        const r = (list ?? []).find(x => x.id === this.roleId);
        if (!r) {
          this.notFound.set(true);
          this.loading.set(false);
          return;
        }
        this.role.set(r);
        this.labelSig.set(r.label);
        const perms = new Set<string>(r.permissions ?? []);
        this.selected.set(new Set(perms));
        this.scope.set(r.scope);
        this.original.set({ label: r.label, perms, scope: r.scope });
        this.loading.set(false);
        this.loadUsers();
      },
      error: () => {
        this.loadError.set(true);
        this.loading.set(false);
      },
    });
  }

  loadUsers(): void {
    if (!this.roleId) return;
    this.usersLoading.set(true);
    this.usersError.set(false);
    this.http.get<RoleUserRow[]>(`/api/roles/${this.roleId}/users`).subscribe({
      next: u => { this.users.set(u ?? []); this.usersLoading.set(false); },
      error: () => { this.usersError.set(true); this.usersLoading.set(false); },
    });
  }

  setTab(tab: 'perms' | 'users'): void {
    this.activeTab.set(tab);
  }

  goToUsers(): void {
    const r = this.role();
    if (!r) return;
    this.router.navigate(['/users'], { queryParams: { role: r.code } });
  }

  scopeWord(scope?: RoleScope): string { return scope ? SCOPE_WORDS[scope] : ''; }

  sentence(code: string): string { return PERM_SENTENCES[code] ?? code; }

  countInGroup(g: PermGroup): number {
    const sel = this.selected();
    return g.ids.filter(p => sel.has(p)).length;
  }

  allInGroup(g: PermGroup): boolean {
    const sel = this.selected();
    return g.ids.length > 0 && g.ids.every(p => sel.has(p));
  }

  partialInGroup(g: PermGroup): boolean {
    const sel = this.selected();
    const n = g.ids.filter(p => sel.has(p)).length;
    return n > 0 && n < g.ids.length;
  }

  toggleAll(g: PermGroup, checked: boolean): void {
    if (this.isSystem()) return;
    const next = new Set(this.selected());
    if (checked) g.ids.forEach(p => next.add(p));
    else g.ids.forEach(p => next.delete(p));
    this.selected.set(next);
  }

  toggle(code: string, checked: boolean): void {
    if (this.isSystem()) return;
    const next = new Set(this.selected());
    if (checked) next.add(code); else next.delete(code);
    this.selected.set(next);
  }

  statusVisual(status: string): UserStatusVisual { return userStatusVisual(status); }

  cancel(): void {
    const orig = this.original();
    if (!orig) return;
    this.labelSig.set(orig.label);
    this.selected.set(new Set(orig.perms));
    this.scope.set(orig.scope);
  }

  save(): void { this.send(false); }

  confirmSave(): void { this.send(true); }

  private send(confirm: boolean): void {
    if (this.isSystem() || !this.roleId) return;
    const label = this.labelSig().trim();
    if (!label) {
      this.msgs.add({ severity: 'warn', summary: 'Libellé requis' });
      return;
    }
    this.confirmVisible.set(false);
    this.saving.set(true);
    this.http.put(`/api/roles/${this.roleId}`, { label, permissionCodes: [...this.selected()], scope: this.scope(), confirm }).subscribe({
      next: () => {
        this.saving.set(false);
        this.msgs.add({ severity: 'success', summary: 'Rôle enregistré' });
        this.commitOriginal();
        this.router.navigate(['/roles']);
      },
      error: err => {
        this.saving.set(false);
        if (!confirm && err?.status === 409 && err?.error?.code === 'CONFIRM_IMPACT') {
          this.confirmMessage.set(err?.error?.message ?? "Ce changement s'applique à plusieurs personnes.");
          this.confirmVisible.set(true);
          return;
        }
        this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Enregistrement impossible' });
      },
    });
  }

  openDuplicate(): void {
    const r = this.role();
    if (!r) return;
    this.duplicateLabel.set(r.label + ' (copie)');
    this.duplicateVisible.set(true);
  }

  submitDuplicate(): void {
    const r = this.role();
    if (!r) return;
    const trimmed = this.duplicateLabel().trim();
    if (!trimmed) {
      this.msgs.add({ severity: 'warn', summary: 'Libellé requis' });
      return;
    }
    this.http.post<RoleRow>(`/api/roles/${r.id}/duplicate`, { label: trimmed }).subscribe({
      next: created => {
        this.duplicateVisible.set(false);
        this.msgs.add({ severity: 'success', summary: 'Rôle dupliqué' });
        this.router.navigate(['/roles', created.id]);
      },
      error: err => this.msgs.add({
        severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? 'Duplication impossible',
      }),
    });
  }

  private commitOriginal(): void {
    const r = this.role();
    if (!r) return;
    this.original.set({ label: this.labelSig().trim(), perms: new Set(this.selected()), scope: this.scope() });
  }
}
