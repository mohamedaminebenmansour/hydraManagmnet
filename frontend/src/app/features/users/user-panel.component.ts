import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { Component, EventEmitter, Input, Output, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { DatePickerModule } from 'primeng/datepicker';
import { DrawerModule } from 'primeng/drawer';
import { MessageService } from 'primeng/api';
import { changedByOther } from '@app/core/edition';
import { RoleOption, UserService } from '@app/core/services/user.service';
import { AccountService } from '@app/core/services/account.service';
import { UserDto, UserActivity } from '@app/core/models/user.model';
import { LeaveDialogComponent } from './leave-dialog.component';
import { PhoneCodeComponent } from '@app/shared/phone-code.component';
import { HistoryComponent } from '@app/shared/history/history.component';
import { roleVisual, avatarGradient, initials, ROLE_OPTIONS } from '@app/shared/hydra-design';
import { userStatusVisual } from './user-status';
import { ButtonComponent } from '@app/shared/ui/button.component';

@Component({
    selector: 'app-user-panel',
    imports: [ButtonComponent, HistoryComponent, FormsModule, InputTextModule, DatePickerModule, DrawerModule, LeaveDialogComponent, PhoneCodeComponent],
    template: `
    <p-drawer [visible]="visible()" (visibleChange)="visible.set($event)" position="right"
              [style]="{width: '560px'}" styleClass="user-panel-drawer">
      @if (user()) {
        <!-- Header -->
        <div class="panel-header">
          <div class="big-avatar" [style.background]="avatarBg()">
            <span>{{ avatarInitials() }}</span>
          </div>
          <div class="header-info">
            <div class="header-name">{{ user()?.fullName }}</div>
            <div class="header-status">
              <span class="status-pill" [style.color]="statusV().color" [style.background]="statusV().soft">
                <i class="pi {{ statusV().icon }}"></i> {{ statusV().label }}
              </span>
            </div>
            <div class="header-roles">
              @for (r of user()?.roleCodes ?? []; track r) {
                <span class="role-chip" [style.--rc-color]="roleColor(r)" [style.--rc-soft]="roleSoft(r)">
                  <i class="pi {{ roleIcon(r) }}"></i> {{ roleLabel(r) }}
                </span>
              }
            </div>
          </div>
        </div>

        <!-- Tabs -->
        <div class="tabs">
          <button class="tab" [class.active]="tab() === 'profil'" (click)="tab.set('profil')">Profil</button>
          <button class="tab" [class.active]="tab() === 'roles'" (click)="tab.set('roles')">Rôles</button>
          <button class="tab" [class.active]="tab() === 'chantiers'" (click)="tab.set('chantiers')">Chantiers</button>
          <button class="tab" [class.active]="tab() === 'activite'" (click)="tab.set('activite')">Activité</button>
          <button class="tab" [class.active]="tab() === 'securite'" (click)="tab.set('securite')">Sécurité</button>
        </div>

        <div class="tab-content">
          @if (tab() === 'profil') {
            <div class="fields">
              <div class="field">
                <label>Nom complet</label>
                <input pInputText [(ngModel)]="editFullName" />
              </div>
              <div class="field">
                <label>Email (non modifiable)</label>
                <input pInputText [value]="user()?.email ?? ''" disabled />
              </div>
              <div class="field">
                <label>Téléphone</label>
                <input pInputText type="tel" [(ngModel)]="editPhone" />
              </div>
              <div class="field">
                <label>Fonction</label>
                <input pInputText [(ngModel)]="editJobTitle" />
              </div>
              <hydra-button label="Enregistrer" icon="approve" kind="main" [busy]="savingProfile()" (press)="saveProfile()" />
            </div>
          }

          @if (tab() === 'roles') {
            <div class="fields">
              <div class="role-list">
                @for (r of roleOptions(); track r.code) {
                  <label class="role-item" [style.--rc-color]="r.color" [style.--rc-soft]="r.soft">
                    <input type="checkbox" [checked]="editRoles.has(r.code)" (change)="toggleRole(r.code)" />
                    <i class="pi {{ r.icon }}"></i>
                    <span>{{ r.label }}</span>
                  </label>
                }
              </div>
              @if (conflictMsg()) {
                <div class="conflict">
                  <i class="pi pi-exclamation-triangle"></i> {{ conflictMsg() }}
                  <div class="conflict-actions">
                    <input pInputText [(ngModel)]="overrideReason" placeholder="Motif de l'exception signée" />
                    <hydra-button label="Forcer quand même" kind="main" (press)="saveRoles(true)" />
                  </div>
                </div>
              }
              <hydra-button label="Enregistrer" icon="approve" kind="main" [busy]="savingRoles()" (press)="saveRoles(false)" />
            </div>
          }

          @if (tab() === 'chantiers') {
            <div class="chantiers">
              @if ((user()?.projectNames ?? []).length === 0) {
                <p class="empty">Aucun chantier assigné.</p>
              } @else {
                @for (p of user()?.projectNames ?? []; track p) {
                  <div class="chantier-row">
                    <i class="pi pi-briefcase"></i>
                    <span>{{ p }}</span>
                  </div>
                }
              }
            </div>
          }

          @if (tab() === 'activite') {
            <div class="activity">
              @if (activityLoading()) {
                <p class="loading">Chargement…</p>
              } @else if (activity().length === 0) {
                <p class="empty">Aucune activité récente.</p>
              } @else {
                @for (a of activity(); track a.at) {
                  <div class="activity-row">
                    <i class="pi pi-clock"></i>
                    <div class="act-info">
                      <span class="act-action">{{ a.action }}</span>
                      @if (a.subjectLabel) { <span class="act-subject">{{ a.subjectLabel }}</span> }
                      <span class="act-time">{{ relativeTime(a.at) }}</span>
                    </div>
                  </div>
                }
              }
            </div>
          }

          @if (tab() === 'securite') {
            <div class="securite">
              @if (mayConnect() && user(); as u) { <hydra-phone-code [person]="u.id" label="Connecter son téléphone" kind="plain" /> }
              <hydra-button label="Réinitialiser le mot de passe" icon="key" (press)="resetPassword()" />
              @if (mailEnabled()) {
                <hydra-button label="Envoyer un lien de réinitialisation" icon="send" (press)="sendResetLink()" />
                @if (isPending()) {
                  <hydra-button label="Renvoyer l'invitation" icon="send" (press)="resendInvitation()" />
                }
              }
              @if (!isOwner()) {
                <hydra-button label="Désactiver le compte" icon="stop" (press)="leaving.set(user())" />
              }
            </div>
          }
          @if (mayReadHistory && user(); as u) { <hydra-history kind="USER" [id]="u.id" [mark]="u" /> }
        </div>
      }
    </p-drawer>

    <app-leave-dialog [(person)]="leaving" (left)="closed($event)" />
  `,
    styles: [`
    .panel-header { padding: 20px; display: flex; gap: 14px; align-items: center; background: var(--hy-ground); color: var(--hy-ink); }
    .big-avatar { width: 52px; height: 52px; border-radius: var(--hy-r-l); color: var(--hy-on-brand);
      display: flex; align-items: center; justify-content: center; font-weight: 800; font-size: var(--hy-text-l); }
    .header-info { flex: 1; min-width: 0; }
    .header-name { font-weight: 700; font-size: var(--hy-text-l); }
    .header-status { margin: var(--hy-1) 0; }
    .status-pill { padding: 2px var(--hy-2); border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600; display: inline-flex;
      align-items: center; gap: var(--hy-1); }
    .header-roles { display: flex; flex-wrap: wrap; gap: var(--hy-1); }
    .role-chip { padding: 2px var(--hy-2); border-radius: 999px; font-size: var(--hy-text-s); font-weight: 600;
      color: var(--rc-color); background: var(--rc-soft); display: inline-flex; align-items: center; gap: 3px; }
    .tabs { display: flex; gap: 2px; padding: 0 var(--hy-3); border-bottom: 1px solid var(--hy-line); overflow-x: auto; }
    .tab { padding: 10px var(--hy-3); border: none; background: none; cursor: pointer; font-size: var(--hy-text-s); font-weight: 600;
      color: var(--hy-ink-2); white-space: nowrap; border-bottom: 2px solid transparent; }
    .tab.active { color: var(--hy-brand); border-bottom-color: var(--hy-brand); }
    .tab-content { padding: var(--hy-4); overflow-y: auto; }
    .fields { display: flex; flex-direction: column; gap: var(--hy-3); }
    .field { display: flex; flex-direction: column; gap: var(--hy-1); }
    .field label { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .field input { font-size: var(--hy-text); }
    .role-list { display: flex; flex-wrap: wrap; gap: 6px; }
    .role-item { display: flex; align-items: center; gap: 6px; padding: 6px 10px; border-radius: 999px;
      font-size: var(--hy-text-s); font-weight: 600; cursor: pointer; border: 1px solid var(--hy-line);
      color: var(--rc-color); background: var(--rc-soft); }
    .role-item input { accent-color: var(--rc-color); }
    .conflict { padding: 10px var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-wait-soft); color: var(--hy-wait); font-size: var(--hy-text-s);
      display: flex; flex-direction: column; gap: var(--hy-2); }
    .conflict-actions { display: flex; gap: 6px; align-items: center; }
    .conflict-actions input { flex: 1; font-size: var(--hy-text-s); }
    .chantiers { display: flex; flex-direction: column; gap: var(--hy-2); }
    .chantier-row { display: flex; align-items: center; gap: var(--hy-2); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r-s);
      border: 1px solid var(--hy-line); font-size: var(--hy-text); }
    .chantier-row i { color: var(--hy-ink-2); }
    .activity { display: flex; flex-direction: column; gap: var(--hy-2); }
    .activity-row { display: flex; gap: var(--hy-2); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    .activity-row i { color: var(--hy-ink-2); font-size: var(--hy-text); margin-top: 2px; }
    .act-info { display: flex; flex-direction: column; gap: 2px; }
    .act-action { font-size: var(--hy-text); font-weight: 600; color: var(--hy-ink); }
    .act-subject { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .act-time { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .securite { display: flex; flex-direction: column; gap: var(--hy-2); }
    :host ::ng-deep .full-btn { width: 100%; }
    .empty, .loading { color: var(--hy-ink-2); font-size: var(--hy-text); }
  `]
})
export class UserPanelComponent {
  private userService = inject(UserService);
  private accountService = inject(AccountService);
  private msgs = inject(MessageService);
  private auth = inject(AuthService);
  protected readonly mayConnect = computed(() => this.auth.can(PERM.USER_UPDATE) && !this.isOwner() && !!this.user()?.isActive && this.user()?.email !== this.auth.me()?.email);
  protected readonly mayReadHistory = this.auth.can(PERM.USER_CREATE) || this.auth.can(PERM.USER_UPDATE);

  visible = signal(false);
  user = signal<UserDto | null>(null);
  tab = signal<'profil' | 'roles' | 'chantiers' | 'activite' | 'securite'>('profil');

  // Profil editing
  editFullName = '';
  editPhone = '';
  editJobTitle = '';
  savingProfile = signal(false);

  // Roles editing
  editRoles = new Set<string>();
  overrideReason = '';
  conflictMsg = signal<string | null>(null);
  savingRoles = signal(false);

  // Activity
  activity = signal<UserActivity[]>([]);
  activityLoading = signal(false);

  // Mail
  mailEnabled = signal(false);

  /** The person whose account is being closed. */
  leaving = signal<UserDto | null>(null);

  roleOptions = signal<RoleOption[]>(ROLE_OPTIONS);

  @Output() userChanged = new EventEmitter<UserDto>();
  @Output() tempPasswordShown = new EventEmitter<{ name: string; pw: string }>();

  avatarBg = computed(() => avatarGradient(this.user()?.email));
  avatarInitials = computed(() => initials(this.user()?.fullName));
  statusV = computed(() => userStatusVisual(this.user()?.status));

  isOwner = computed(() => this.user()?.isOwner ?? false);
  isPending = computed(() => this.user()?.status === 'PENDING');

  constructor() {
    this.accountService.mailStatus().subscribe({
      next: s => this.mailEnabled.set(s.enabled),
      error: () => this.mailEnabled.set(false)
    });
  }

  open(u: UserDto): void {
    this.fill(u);
    this.visible.set(true);
    this.tab.set('profil');
    this.userService.roleOptions().subscribe(all => this.roleOptions.set(all));
    // The list may be an hour old: the form shows the account as it is now.
    this.userService.get(u.id).subscribe({ next: now => { if (this.user() === u && this.editFullName === u.fullName) this.fill(now); }, error: () => undefined });
  }

  private fill(u: UserDto): void {
    this.user.set(u);
    this.editFullName = u.fullName;
    this.editPhone = u.phone ?? '';
    this.editJobTitle = u.jobTitle ?? '';
    this.editRoles = new Set(u.roleCodes);
    this.overrideReason = '';
    this.conflictMsg.set(null);
  }

  saveProfile(): void {
    const u = this.user();
    if (!u) return;
    this.savingProfile.set(true);
    this.userService.update(u.id, { fullName: this.editFullName }, u.edition).subscribe({
      next: (updated) => {
        this.savingProfile.set(false);
        this.user.set(updated);
        this.userChanged.emit(updated);
        this.msgs.add({ severity: 'success', summary: 'Profil enregistré' });
      },
      error: (err) => {
        this.savingProfile.set(false);
        if (!changedByOther(err)) this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' });
      }
    });
  }

  toggleRole(code: string): void {
    if (this.editRoles.has(code)) this.editRoles.delete(code);
    else this.editRoles.add(code);
  }

  saveRoles(force: boolean): void {
    const u = this.user();
    if (!u) return;
    this.savingRoles.set(true);
    this.conflictMsg.set(null);
    this.userService.assignRoles(u.id, {
      roleCodes: [...this.editRoles],
      overrideReason: force ? this.overrideReason : undefined
    }, u.edition).subscribe({
      next: (updated) => {
        this.savingRoles.set(false);
        this.user.set(updated);
        this.userChanged.emit(updated);
        this.msgs.add({ severity: 'success', summary: 'Rôles mis à jour' });
      },
      error: (err) => {
        this.savingRoles.set(false);
        if (err?.status === 409 && err?.error?.code === 'TOXIC_PAIR') {
          this.conflictMsg.set(err.error.message ?? 'Conflit de rôles');
        } else if (!changedByOther(err)) {
          this.msgs.add({ severity: 'error', summary: 'Erreur', detail: err?.error?.message ?? 'Erreur' });
        }
      }
    });
  }

  loadActivity(): void {
    const u = this.user();
    if (!u) return;
    this.activityLoading.set(true);
    this.userService.activity(u.id).subscribe({
      next: (a) => { this.activity.set(a); this.activityLoading.set(false); },
      error: () => { this.activity.set([]); this.activityLoading.set(false); }
    });
  }

  resetPassword(): void {
    const u = this.user();
    if (!u) return;
    this.userService.resetPassword(u.id).subscribe({
      next: (r) => {
        if (r.temporaryPassword) {
          this.tempPasswordShown.emit({ name: u.fullName, pw: r.temporaryPassword });
          this.msgs.add({ severity: 'info', summary: 'Mot de passe réinitialisé',
            detail: 'Le nouveau mot de passe temporaire est affiché.' });
        } else {
          this.msgs.add({ severity: 'success', summary: 'Mot de passe réinitialisé' });
        }
      },
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? 'Erreur' })
    });
  }

  sendResetLink(): void {
    const u = this.user();
    if (!u) return;
    this.userService.sendResetLink(u.id).subscribe({
      next: () => this.msgs.add({ severity: 'success', summary: 'Lien envoyé',
        detail: `à ${u.email}` }),
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? "L'email n'est pas configuré" })
    });
  }

  resendInvitation(): void {
    const u = this.user();
    if (!u) return;
    this.userService.resendInvitation(u.id).subscribe({
      next: () => this.msgs.add({ severity: 'success', summary: 'Invitation renvoyée',
        detail: `à ${u.email}` }),
      error: (err) => this.msgs.add({ severity: 'error', summary: 'Erreur',
        detail: err?.error?.message ?? 'Erreur' })
    });
  }

  closed(u: UserDto): void {
    this.user.set(u);
    this.userChanged.emit(u);
  }

  // ── helpers ────────────────────────────────────────────────────────
  roleColor(code: string): string { return roleVisual(code).color; }
  roleSoft(code: string): string { return roleVisual(code).soft; }
  roleIcon(code: string): string { return roleVisual(code).icon; }
  roleLabel(code: string): string { return this.roleOptions().find(r => r.code === code)?.label ?? roleVisual(code).label; }

  relativeTime(iso: string): string {
    const d = new Date(iso);
    if (isNaN(d.getTime())) return '';
    const diff = Date.now() - d.getTime();
    const m = Math.floor(diff / 60000);
    if (m < 1) return "à l'instant";
    if (m < 60) return `il y a ${m} min`;
    const h = Math.floor(m / 60);
    if (h < 24) return `il y a ${h} h`;
    const days = Math.floor(h / 24);
    if (days < 30) return `il y a ${days} j`;
    return d.toLocaleDateString('fr-FR');
  }
}
