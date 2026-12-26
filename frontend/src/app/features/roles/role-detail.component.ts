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
    imports: [PageComponent, ButtonComponent, HistoryComponent, FormsModule,
        InputTextModule,
        DialogModule,
        CheckboxModule,
        EmptyStateComponent,
        LoadErrorComponent,
        ChoiceComponent, FieldComponent, IconComponent,
    ],
    template: `
    <hydra-page class="page" [title]="role()?.label ?? 'Rôle'">
        <ng-container ngProjectAs="[action]">
          <hydra-button label="Rôles" icon="back" kind="quiet" link="/roles" />
        </ng-container>
        @if (role(); as r) {
          <div class="title-block">
            <span class="role-dot" [style.background]="visual().color"></span>
            <i class="pi {{ visual().icon }}" [style.color]="visual().color"></i>
            @if (r.isSystem) {
              <span class="sys-tag"><i class="pi pi-lock"></i> Système</span>
            } @else {
              <span class="custom-tag">Personnalisé</span>
              <hydra-button label="Dupliquer" icon="copy" kind="quiet" (press)="openDuplicate()" />
            }
          </div>
        }

      @if (role(); as r) {
        @if (r.isSystem) {
          <div class="sys-banner">
            <div class="sys-banner-text">
              <i class="pi pi-lock"></i>
              <span>Rôle de HYDRA : copiez-le pour le changer.</span>
            </div>
            <hydra-button label="Dupliquer" icon="copy" kind="main" (press)="openDuplicate()" />
          </div>
        }

        <nav class="tabs">
          <button class="tab" [class.active]="activeTab() === 'perms'" (click)="setTab('perms')">
            <i class="pi pi-shield"></i> Permissions
          </button>
          <button class="tab" [class.active]="activeTab() === 'users'" (click)="setTab('users')">
            <i class="pi pi-users"></i> Personnes
            <span class="tab-count">{{ users().length }}</span>
          </button>
        </nav>

        @if (activeTab() === 'perms') {
          <section class="perms-tab">
            <div class="name-block">
              <label class="field-label">Nom du rôle</label>
              <input pInputText class="role-name"
                     [ngModel]="labelSig()" (ngModelChange)="labelSig.set($event)"
                     [readonly]="r.isSystem" [disabled]="r.isSystem"
                     placeholder="Nom du rôle" />
              <hydra-field label="Chantiers visibles" for="role-scope" [help]="scopeHelp()">
                @if (r.isSystem) {
                  <span id="role-scope" class="scope"><hydra-icon [name]="r.scope === 'ALL' ? 'manage' : 'site'" /> {{ scopeWord(r.scope) }}</span>
                } @else {
                  <hydra-choice id="role-scope" label="Chantiers visibles" [options]="scopeChoices" [value]="scope()" (valueChange)="scope.set($any($event))" />
                }
              </hydra-field>
            </div>

            <div class="cards">
              @for (g of groups; track g.key) {
                <article class="perm-card">
                  <header class="pc-head">
                    <div class="pc-title">
                      <i [className]="g.icon"></i>
                      <span>{{ g.title }}</span>
                    </div>
                    <div class="pc-meta">
                      <span class="pc-count">{{ countInGroup(g) }} / {{ g.ids.length }}</span>
                      <p-checkbox [binary]="true"
                                  [ngModel]="allInGroup(g)"
                                  [indeterminate]="partialInGroup(g)"
                                  [disabled]="r.isSystem"
                                  (onChange)="toggleAll(g, $event.checked)"
                                  [ariaLabel]="'Tout sélectionner pour ' + g.title" />
                    </div>
                  </header>
                  <ul class="perm-list">
                    @for (pid of g.ids; track pid) {
                      <li class="perm-row" [class.disabled]="r.isSystem">
                        <label class="perm-label">
                          <p-checkbox [binary]="true"
                                      [ngModel]="selected().has(pid)"
                                      [disabled]="r.isSystem"
                                      (onChange)="toggle(pid, $event.checked)" />
                          <span class="perm-sentence">{{ sentence(pid) }}</span>
                        </label>
                      </li>
                    }
                  </ul>
                </article>
              }
            </div>
          </section>
        } @else {
          <section class="users-tab">
            @if (usersLoading()) {
              <div class="state"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
            } @else if (usersError()) {
              <app-load-error message="Impossible de charger les personnes." (retry)="loadUsers()" />
            } @else if (users().length === 0) {
              <app-empty-state icon="pi pi-users" message="Aucune personne avec ce rôle." />
            } @else {
              <ul class="user-list">
                @for (u of users(); track u.id) {
                  <li class="user-row" (click)="goToUsers()" role="button" tabindex="0"
                      (keyup.enter)="goToUsers()"
                      [attr.aria-label]="'Voir les utilisateurs du rôle ' + r.code">
                    <span class="user-name">{{ u.fullName }}</span>
                    <span class="user-email">{{ u.email }}</span>
                    <span class="status-pill"
                          [style.color]="statusVisual(u.status).color"
                          [style.background]="statusVisual(u.status).soft">
                      <i class="pi {{ statusVisual(u.status).icon }}"></i>
                      {{ statusVisual(u.status).label }}
                    </span>
                  </li>
                }
              </ul>
            }
          </section>
        }
      } @else if (loading()) {
        <div class="state"><i class="pi pi-spin pi-spinner"></i> Chargement…</div>
      } @else if (loadError()) {
        <app-load-error message="Impossible de charger le rôle." (retry)="loadRole()" />
      } @else if (notFound()) {
        <app-empty-state icon="pi pi-exclamation-triangle" message="Rôle introuvable." />
      }

      @if (role(); as r) { <hydra-history kind="ROLE" [id]="r.id" [mark]="r" /> }

      @if (modifications() > 0 && !saving()) {
        <div class="save-bar">
          <span class="mod-count">{{ modifications() }} modification{{ modifications() > 1 ? 's' : '' }}</span>
          <div class="save-actions">
            <hydra-button label="Annuler" kind="quiet" (press)="cancel()" />
            <hydra-button label="Enregistrer" icon="approve" kind="main" (press)="save()" />
          </div>
        </div>
      }
      @if (saving()) {
        <div class="save-bar">
          <span class="mod-count"><i class="pi pi-spin pi-spinner"></i> Enregistrement…</span>
        </div>
      }
    </hydra-page>

    <!-- Duplicate dialog (system roles) -->
    <p-dialog header="Dupliquer le rôle" [visible]="duplicateVisible()" (visibleChange)="duplicateVisible.set($event)"
              [modal]="true" [style]="{ width: '460px' }" [dismissableMask]="true">
      <div class="dlg">
        <p class="dlg-text">Le nouveau rôle sera une copie modifiable : mêmes permissions, mêmes chantiers visibles ({{ scopeWord(role()?.scope) }}).</p>
        <label class="field-label">Libellé du nouveau rôle</label>
        <input pInputText [ngModel]="duplicateLabel()" (ngModelChange)="duplicateLabel.set($event)"
               class="dlg-input"
               placeholder="Ex. : Chef de chantier (copie)" />
      </div>
      <ng-template pTemplate="footer">
        <hydra-button label="Annuler" kind="quiet" (press)="duplicateVisible.set(false)" />
        <hydra-button label="Dupliquer" icon="copy" kind="main" [disabled]="!duplicateLabel().trim()" (press)="submitDuplicate()" />
      </ng-template>
    </p-dialog>

    <!-- Confirm impact dialog (409 CONFIRM_IMPACT) -->
    <p-dialog header="Confirmation requise" [visible]="confirmVisible()" (visibleChange)="confirmVisible.set($event)"
              [modal]="true" [style]="{ width: '480px' }" [closable]="false">
      <div class="dlg">
        <div class="confirm-icon"><i class="pi pi-exclamation-triangle"></i></div>
        <p class="confirm-text">{{ confirmMessage() }}</p>
        <p class="confirm-hint">Confirmer la modification pour toutes les personnes concernées ?</p>
      </div>
      <ng-template pTemplate="footer">
        <hydra-button label="Annuler" kind="quiet" (press)="confirmVisible.set(false)" />
        <hydra-button label="Confirmer" icon="approve" kind="main" (press)="confirmSave()" />
      </ng-template>
    </p-dialog>
  `,
    styles: [`
    .page { display: flex; flex-direction: column; gap: var(--hy-4); padding-bottom: 80px; }
    .title-block { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
    .role-dot { width: 12px; height: 12px; border-radius: 999px; flex: none; }
    .title-block .pi { font-size: var(--hy-text-l); }
    .role-code { font-size: var(--hy-text-s); color: var(--hy-ink-2); font-family: ui-monospace, SFMono-Regular, monospace; }
    .sys-tag, .custom-tag {
      display: inline-flex; align-items: center; gap: var(--hy-1);
      padding: 3px 10px; border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600;
    }
    .sys-tag { background: var(--hy-ground); color: var(--hy-ink-2); }
    .custom-tag { background: var(--hy-brand-soft); color: var(--hy-brand); }

    .sys-banner {
      display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3);
      padding: var(--hy-3) var(--hy-4); border-radius: var(--hy-r);
      background: var(--hy-wait-soft); border: 1px solid var(--hy-wait); color: var(--hy-wait);
    }
    .sys-banner-text { display: inline-flex; align-items: center; gap: 10px; font-weight: 600; }

    .tabs { display: flex; gap: var(--hy-1); border-bottom: 1px solid var(--hy-line); }
    .tab {
      display: inline-flex; align-items: center; gap: var(--hy-2);
      padding: 10px var(--hy-4); border: none; background: transparent;
      font-size: var(--hy-text); font-weight: 600; color: var(--hy-ink-2); cursor: pointer;
      border-bottom: 2px solid transparent; font-family: inherit;
    }
    .tab:hover { color: var(--hy-ink); }
    .tab.active { color: var(--hy-ink); border-bottom-color: var(--hy-ink); }
    .tab-count {
      background: var(--hy-ground); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 700;
      padding: 1px var(--hy-2); border-radius: 999px;
    }

    .perms-tab { display: flex; flex-direction: column; gap: var(--hy-4); }
    .name-block { display: flex; flex-direction: column; gap: var(--hy-3); max-width: 480px; }
    .field-label { font-size: var(--hy-text-s); font-weight: 700; color: var(--hy-ink-2);
      text-transform: uppercase; letter-spacing: .04em; }
    .role-name { font-size: var(--hy-text-l); padding: 10px var(--hy-3); width: 100%; box-sizing: border-box; }

    .scope { display: inline-flex; align-items: center; gap: var(--hy-2); font-weight: 600; }
    .cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(320px, 1fr)); gap: 14px; }
    .perm-card { background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l);
      padding: 14px var(--hy-4); display: flex; flex-direction: column; gap: var(--hy-2); }
    .pc-head { display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3); }
    .pc-title { display: inline-flex; align-items: center; gap: var(--hy-2);
      font-size: var(--hy-text); font-weight: 700; color: var(--hy-ink); }
    .pc-title i { color: var(--hy-ink-2); }
    .pc-meta { display: inline-flex; align-items: center; gap: 10px; }
    .pc-count { font-size: var(--hy-text-s); font-weight: 700; color: var(--hy-ink-2); font-variant-numeric: tabular-nums; }

    .perm-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 2px; }
    .perm-row { padding: var(--hy-1) 0; }
    .perm-row.disabled { opacity: .7; }
    .perm-label { display: flex; align-items: center; gap: 10px; cursor: pointer; flex-wrap: wrap; }
    .perm-sentence { font-size: var(--hy-text); color: var(--hy-ink); flex: 1; }

    .users-tab { display: flex; flex-direction: column; gap: var(--hy-3); }
    .user-list { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column;
      gap: 6px; background: var(--hy-surface); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); overflow: hidden; }
    .user-row {
      display: flex; align-items: center; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4);
      border-bottom: 1px solid var(--hy-line); cursor: pointer; transition: background .15s;
    }
    .user-row:last-child { border-bottom: none; }
    .user-row:hover { background: var(--hy-ground); }
    .user-name { font-weight: 600; color: var(--hy-ink); font-size: var(--hy-text); min-width: 160px; }
    .user-email { color: var(--hy-ink-2); font-size: var(--hy-text-s); flex: 1; }
    .status-pill {
      display: inline-flex; align-items: center; gap: 5px;
      padding: 3px 10px; border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600;
    }

    .state { padding: 40px; text-align: center; color: var(--hy-ink-2); font-size: var(--hy-text); }

    .save-bar {
      position: fixed; left: 0; right: 0; bottom: 0;
      display: flex; justify-content: space-between; align-items: center; gap: var(--hy-3);
      padding: var(--hy-3) var(--hy-5); background: var(--hy-surface); border-top: 1px solid var(--hy-line);
      box-shadow: 0 -4px 16px rgba(15, 23, 42, .08);
      z-index: 50;
    }
    .mod-count { font-size: var(--hy-text); font-weight: 600; color: var(--hy-ink);
      display: inline-flex; align-items: center; gap: var(--hy-2); }
    .save-actions { display: inline-flex; gap: var(--hy-2); align-items: center; }

    .dlg { display: flex; flex-direction: column; gap: 10px; }
    .dlg-text { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text); }
    .dlg-input { width: 100%; box-sizing: border-box; padding: 10px var(--hy-3); font-size: var(--hy-text); }
    .confirm-icon { text-align: center; font-size: var(--hy-title); color: var(--hy-wait); }
    .confirm-text { margin: 0; color: var(--hy-ink); font-size: var(--hy-text); font-weight: 600; text-align: center; }
    .confirm-hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); text-align: center; }
  `]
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
