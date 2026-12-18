import { Component, OnInit, computed, effect, inject, signal } from '@angular/core';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { ButtonModule } from 'primeng/button';
import { ToastModule } from 'primeng/toast';
import { TooltipModule } from 'primeng/tooltip';
import { AuthService } from '@app/core/auth.service';
import { MODULE_MANIFESTS, buildMenu } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { roleVisual, avatarGradient, initials } from '@app/shared/hydra-design';

@Component({
  selector: 'app-shell',
  standalone: true,
  imports: [RouterOutlet, RouterLink, RouterLinkActive, ButtonModule, ToastModule, TooltipModule, LoadErrorComponent],
  template: `
    <p-toast position="top-right" />
    <div class="shell" (keydown.escape)="navOpen.set(false)">
      <aside id="app-menu" [class.open]="navOpen()">
        <!-- Brand -->
        <div class="brand">
          <div class="brand-disc"><i class="pi pi-shield"></i></div>
          <div class="brand-text">
            <div class="brand-name">HYDRA</div>
            <div class="brand-sub">BTP hydraulique</div>
          </div>
        </div>

        <!-- User identity card with role badge -->
        <div class="user-card" [style.background]="userGradient()">
          <div class="user-avatar">
            <span class="user-initials">{{ userInitials() }}</span>
          </div>
          <div class="user-info">
            <div class="user-name">{{ name() }}</div>
            <div class="user-role">
              @if (me()?.isOwner) {
                <i class="pi pi-crown"></i> Gérant
              } @else {
                <i class="pi pi-user"></i> Membre
              }
            </div>
          </div>
        </div>

        <!-- Navigation (icon-first, color-coded) -->
        <nav>
          @for (line of menu(); track $index) {
            @if (line.kind === 'group') {
              <!-- Expandable group (e.g. Achats), built from the module manifests -->
              <button type="button" class="nav-item nav-parent"
                      [style.--nav-color]="line.color"
                      [attr.aria-expanded]="isOpen(line.label)"
                      (click)="toggle(line.label)">
                <span class="nav-icon"><i class="pi" [class]="line.icon"></i></span>
                <span class="nav-label">{{ line.label }}</span>
                <i class="pi nav-chev" [class.pi-chevron-down]="isOpen(line.label)" [class.pi-chevron-right]="!isOpen(line.label)"></i>
              </button>
              @if (isOpen(line.label)) {
                @for (child of line.children; track child.path) {
                  <a [routerLink]="child.path" routerLinkActive="active"
                     [style.--nav-color]="child.color"
                     class="nav-item nav-child">
                    <span class="nav-icon"><i class="pi" [class]="child.icon"></i></span>
                    <span class="nav-label">{{ child.label }}</span>
                  </a>
                }
              }
            } @else {
              <a [routerLink]="line.entry.path" routerLinkActive="active"
                 [routerLinkActiveOptions]="{ exact: line.entry.path === '/' }"
                 [style.--nav-color]="line.entry.color"
                 pTooltip="{{ line.entry.label }}" tooltipPosition="right"
                 class="nav-item">
                <span class="nav-icon"><i class="pi" [class]="line.entry.icon"></i></span>
                <span class="nav-label">{{ line.entry.label }}</span>
                @if (line.entry.badge === 'count' && taskCount() > 0) {
                  <span class="nav-badge">{{ taskCount() }}</span>
                }
              </a>
            }
          }
        </nav>

        <!-- Side projects (chantiers) -->
        @if (showProjects()) {
          <div class="side-projects">
            <div class="side-title">
              <i class="pi pi-briefcase"></i> Mes chantiers
            </div>
            @if (projectsError()) {
              <app-load-error message="Impossible de charger vos chantiers." (retry)="loadSideProjects()" />
            }
            @for (p of projects(); track p.id) {
              <a [routerLink]="['/projects', p.id]" routerLinkActive="active" class="side-proj">
                <i class="pi pi-folder"></i>
                <span class="side-proj-name">{{ p.name }}</span>
              </a>
            }
            <a class="see-all" [routerLink]="['/projects']">
              <i class="pi pi-list"></i> Voir tout
            </a>
          </div>
        }

        <!-- Logout -->
        <div class="side-bottom">
          <button pButton label="Déconnexion" icon="pi pi-power-off" severity="danger"
                  size="small" [text]="true" (click)="logout()" class="logout-btn"></button>
        </div>
      </aside>
      @if (navOpen()) { <div class="nav-backdrop" (click)="navOpen.set(false)"></div> }
      <div class="col">
        <header class="topbar">
          <div class="who">
            <!-- Narrow screens: the menu is a drawer, so the page keeps the whole width. -->
            <button type="button" class="menu-btn" (click)="navOpen.set(true)"
                    [attr.aria-expanded]="navOpen()" aria-controls="app-menu">
              <i class="pi pi-bars" aria-hidden="true"></i> Menu
            </button>
            @if (tasksError()) {
              <i class="pi pi-bell" aria-hidden="true"></i>
              <app-load-error message="Impossible de charger vos actions." (retry)="loadTaskCount()" />
            } @else {
              <!-- F7: the bell is a shortcut to « Mes actions » (doc 36 NOT-B). -->
              <a class="bell-link" routerLink="/mes-actions"
                 [attr.aria-label]="taskCount() > 0 ? 'Mes actions : ' + taskCount() + ' à faire' : 'Mes actions : rien à faire'">
                <i class="pi pi-bell" [class.has-tasks]="taskCount() > 0" aria-hidden="true"></i>
                <span class="who-tasks">{{ taskCount() > 0 ? taskCount() + ' action(s) à faire' : 'Rien à faire' }}</span>
              </a>
            }
          </div>
          <!-- U3: avatar menu (top right) -->
          <div class="avatar-menu">
            <button class="avatar-btn" (click)="avatarMenuOpen.set(!avatarMenuOpen())"
                    [attr.aria-expanded]="avatarMenuOpen()"
                    aria-label="Mon compte">
              <span class="avatar-circle" [style.background]="userGradient()">
                {{ userInitials() }}
              </span>
            </button>
            @if (avatarMenuOpen()) {
              <div class="avatar-dropdown" (click)="avatarMenuOpen.set(false)">
                <a routerLink="/mon-compte" class="dropdown-item">
                  <i class="pi pi-user"></i> Mon compte
                </a>
                <button class="dropdown-item danger" (click)="logout()">
                  <i class="pi pi-power-off"></i> Se déconnecter
                </button>
              </div>
            }
          </div>
        </header>
        <main>
          @if (storageNotPersistent()) {
            <div class="storage-banner" role="alert">
              <i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
              <span>Stockage temporaire : les fichiers seront perdus au prochain déploiement.
                Configurez un stockage S3 (par exemple Supabase Storage).</span>
            </div>
          }
          <router-outlet />
        </main>
      </div>
    </div>
  `,
  styles: [`
    .shell { display: flex; min-height: 100vh; }
    aside {
      width: 240px;
      background: linear-gradient(180deg, #0f172a 0%, #1e293b 100%);
      color: #fff;
      padding: 18px 12px 12px;
      flex-shrink: 0;
      display: flex; flex-direction: column;
      gap: 14px;
    }

    /* Brand */
    .brand { display: flex; align-items: center; gap: 12px; padding: 4px 8px 12px; }
    .brand-disc {
      width: 38px; height: 38px;
      border-radius: 10px;
      background: linear-gradient(135deg, #0ea5e9, #2563eb);
      display: grid; place-items: center;
      font-size: 18px; color: #fff;
    }
    .brand-name { font-weight: 800; letter-spacing: 2px; font-size: 18px; }
    .brand-sub { font-size: 10px; color: #64748b; text-transform: uppercase; letter-spacing: .08em; }

    /* User card */
    .user-card {
      display: flex; align-items: center; gap: 12px;
      padding: 10px 12px;
      border-radius: 12px;
      color: #fff;
      box-shadow: 0 4px 12px -4px rgba(0,0,0,0.3);
    }
    .user-avatar {
      width: 38px; height: 38px;
      border-radius: 50%;
      background: rgba(255, 255, 255, 0.2);
      display: grid; place-items: center;
      flex-shrink: 0;
    }
    .user-initials { font-weight: 800; font-size: 14px; }
    .user-name { font-weight: 700; font-size: 14px; line-height: 1.1; }
    .user-role {
      font-size: 11px;
      color: rgba(255, 255, 255, 0.85);
      display: inline-flex; align-items: center; gap: 4px;
      margin-top: 2px;
    }

    /* Navigation */
    nav { display: flex; flex-direction: column; gap: 3px; flex: 1; min-height: 0; }
    .nav-item {
      display: flex; align-items: center; gap: 12px;
      color: #cbd5e1; text-decoration: none;
      padding: 11px 12px;
      border-radius: 10px;
      font-size: 14px; font-weight: 500;
      position: relative;
      transition: all .12s ease;
      --nav-color: #0ea5e9;
    }
    .nav-item:hover {
      background: rgba(255, 255, 255, 0.06);
      color: #fff;
    }
    .nav-item.active {
      background: var(--nav-color);
      color: #fff;
      box-shadow: 0 4px 12px -3px color-mix(in srgb, var(--nav-color) 60%, transparent);
    }
    .nav-parent { background: none; border: none; cursor: pointer; width: 100%;
      text-align: left; }
    .nav-chev { margin-left: auto; font-size: 12px; color: #94a3b8; }
    .nav-child { padding-left: 36px; font-size: 13px; }
    .nav-child .nav-icon { width: 18px; }
    .nav-child::before { left: 12px !important; }
    .nav-item.active::before {
      content: ''; position: absolute; left: -12px; top: 8px; bottom: 8px; width: 4px;
      background: var(--nav-color); border-radius: 0 4px 4px 0;
    }
    .nav-icon {
      width: 22px; height: 22px;
      display: grid; place-items: center;
      font-size: 16px;
    }
    .nav-label { flex: 1; }
    .nav-badge {
      background: #dc2626; color: #fff;
      font-size: 11px; font-weight: 700;
      padding: 1px 7px;
      border-radius: 999px;
      min-width: 18px; text-align: center;
    }
    .nav-item.active .nav-badge {
      background: rgba(255, 255, 255, 0.25);
      color: #fff;
    }

    /* Side projects */
    .side-projects {
      padding-top: 10px;
      border-top: 1px solid #1e293b;
      display: flex; flex-direction: column; gap: 2px;
      max-height: 220px; overflow-y: auto;
    }
    .side-title {
      font-size: 11px; font-weight: 700;
      color: #64748b;
      text-transform: uppercase;
      letter-spacing: .08em;
      padding: 6px 12px;
      display: flex; align-items: center; gap: 6px;
      i { color: #64748b; }
    }
    .side-proj {
      color: #cbd5e1; text-decoration: none;
      padding: 8px 12px; border-radius: 8px;
      font-size: 13px;
      display: flex; align-items: center; gap: 8px;
      overflow: hidden;
    }
    .side-proj-name {
      overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
    }
    .side-proj i { color: #64748b; flex-shrink: 0; }
    .side-proj:hover { background: rgba(255, 255, 255, 0.06); color: #fff; }
    .side-proj.active { background: #0d9488; color: #fff; }
    .side-proj.active i { color: #fff; }
    .see-all {
      margin-top: 4px;
      padding: 8px 12px;
      font-size: 12px; font-weight: 700;
      color: #38bdf8; text-decoration: none;
      display: flex; align-items: center; gap: 6px;
      border-radius: 6px;
    }
    .see-all:hover { background: rgba(56, 189, 248, 0.1); }

    /* Side bottom */
    .side-bottom { padding-top: 10px; border-top: 1px solid #1e293b; }
    .logout-btn { width: 100%; }

    /* Topbar */
    .col { flex: 1; display: flex; flex-direction: column; min-width: 0; }
    .topbar {
      background: #fff; border-bottom: 1px solid #e2e8f0;
      padding: 12px 24px;
      display: flex; justify-content: space-between; align-items: center;
    }
    .who {
      display: flex; align-items: center; gap: 8px;
      font-size: 13px; color: #475569;
    }
    .who i.pi-bell { font-size: 18px; color: #94a3b8; }
    .bell-link { display: inline-flex; align-items: center; gap: 8px; color: inherit; text-decoration: none; border-radius: 8px; padding: 4px 8px; }
    .bell-link:hover { background: #f1f5f9; }
    .bell-link:focus-visible { outline: 2px solid #2563eb; outline-offset: 2px; }
    .who i.pi-bell.has-tasks { color: #dc2626; animation: pulse 1.6s infinite; }
    @keyframes pulse {
      0%, 100% { transform: scale(1); }
      50% { transform: scale(1.15); }
    }
    .who-tasks { font-weight: 600; }
    /* U3: avatar menu (top right) */
    .avatar-menu { position: relative; }
    .avatar-btn { background: none; border: none; cursor: pointer; padding: 0; border-radius: 50%; }
    .avatar-circle {
      width: 36px; height: 36px; border-radius: 50%; display: flex; align-items: center;
      justify-content: center; color: #fff; font-weight: 800; font-size: 13px;
    }
    .avatar-dropdown {
      position: absolute; right: 0; top: 44px; background: #fff; border: 1px solid #e2e8f0;
      border-radius: 10px; box-shadow: 0 4px 16px rgba(0,0,0,0.12); min-width: 180px;
      display: flex; flex-direction: column; padding: 4px; z-index: 100;
    }
    .dropdown-item {
      display: flex; align-items: center; gap: 8px; padding: 10px 12px; border-radius: 6px;
      font-size: 14px; color: #0f172a; text-decoration: none; background: none; border: none;
      cursor: pointer; width: 100%; box-sizing: border-box; text-align: left;
    }
    .dropdown-item:hover { background: #f1f5f9; }
    .dropdown-item.danger { color: #dc2626; }
    .dropdown-item.danger:hover { background: #fef2f2; }
    main { flex: 1; padding: 24px; overflow-y: auto; }
    .storage-banner {
      display: flex; align-items: flex-start; gap: 10px; margin: 0 0 16px;
      padding: 12px 16px; border-radius: 10px; font-weight: 600;
      background: #b91c1c; color: #fff;
    }
    .storage-banner i { margin-top: 2px; }

    .menu-btn, .nav-backdrop { display: none; }
    @media (max-width: 860px) {
      .menu-btn {
        display: inline-flex; align-items: center; gap: 8px; min-height: 44px; padding: 0 12px;
        border: 1px solid #cbd5e1; border-radius: 8px; background: #fff; color: #0f172a;
        font: inherit; font-weight: 600; cursor: pointer;
      }
      .menu-btn:focus-visible { outline: 2px solid #2563eb; outline-offset: 2px; }
      aside {
        position: fixed; inset: 0 auto 0 0; width: min(280px, 85vw); box-sizing: border-box;
        overflow-y: auto; z-index: 1000; visibility: hidden; transform: translateX(-100%);
        transition: transform .18s ease, visibility .18s;
      }
      aside.open { visibility: visible; transform: none; }
      nav { flex: none; }
      .nav-backdrop { display: block; position: fixed; inset: 0; background: rgba(15, 23, 42, .5); z-index: 999; }
      .topbar { padding: 8px 12px; }
      main { padding: 16px 12px; }
    }
    @media (prefers-reduced-motion: reduce) { aside { transition: none; } }
  `]
})
export class ShellComponent implements OnInit {
  private auth = inject(AuthService);
  private router = inject(Router);
  private projectService = inject(ProjectService);
  private myActions = inject(MyActionsService);
  private http = inject(HttpClient);

  /** Owner only: red banner when files are on non-persistent storage (GET /api/system/storage). */
  storageNotPersistent = signal(false);

  projects = signal<{ id: string; name: string }[]>([]);
  taskCount = signal(0);
  tasksError = signal(false);
  projectsError = signal(false);
  showProjects = computed(() => this.auth.can(PERM.PROJECT_READ));
  name = computed(() => this.auth.me()?.fullName ?? '');
  me = this.auth.me;

  /** F6 (SH-01): the menu comes from the module manifests (app.modules.ts) and the user's permissions. */
  private manifests = inject(MODULE_MANIFESTS);
  menu = computed(() => buildMenu(this.manifests, e => (!e.perm || this.auth.can(e.perm))
      && (!e.ownerOnly || !!this.auth.me()?.isOwner)));
  private openGroups = signal<ReadonlySet<string>>(new Set());
  isOpen(label: string): boolean { return this.openGroups().has(label); }
  toggle(label: string): void {
    this.openGroups.update(set => {
      const next = new Set(set);
      if (next.has(label)) next.delete(label); else next.add(label);
      return next;
    });
  }
  avatarMenuOpen = signal(false);
  /** The menu drawer on narrow screens; it closes when a page opens. */
  navOpen = signal(false);

  userInitials = computed(() => initials(this.auth.me()?.fullName));
  userGradient = computed(() => {
    const me = this.auth.me();
    if (me?.isOwner) return 'linear-gradient(135deg, #f59e0b 0%, #b45309 100%)';
    return avatarGradient(me?.id ?? me?.email);
  });

  private storageChecked = false;

  constructor() {
    this.router.events.pipe(takeUntilDestroyed()).subscribe(e => {
      if (e instanceof NavigationEnd) this.navOpen.set(false);
    });
    // Once the current user is known to be the owner, ask the backend (no banner for others).
    effect(() => {
      if (this.storageChecked || !this.auth.me()?.isOwner) return;
      this.storageChecked = true;
      this.http.get<{ type: string; persistent: boolean }>('/api/system/storage').subscribe({
        next: s => this.storageNotPersistent.set(s?.persistent === false),
        error: () => this.storageNotPersistent.set(false) // unknown: no banner
      });
    });
  }

  ngOnInit(): void {
    if (!this.showProjects()) { return; }
    this.loadSideProjects();

    // Load pending task count for the bell + sidebar badge
    // Open the group whose page is shown (e.g. Achats when a BC is open)
    const url = this.router.url;
    for (const line of this.menu()) {
      if (line.kind === 'group' && line.children.some(c => url.startsWith(c.path))) this.toggle(line.label);
    }

    this.loadTaskCount();
  }

  loadSideProjects(): void {
    this.projectsError.set(false);
    this.projectService.options().subscribe({
      next: list => this.projects.set((list ?? []).slice(0, 6)),
      error: () => { this.projects.set([]); this.projectsError.set(true); }
    });
  }

  /** Pending task count for the bell + sidebar badge. */
  loadTaskCount(): void {
    this.tasksError.set(false);
    this.myActions.count().subscribe({
      next: n => this.taskCount.set(n),
      error: () => { this.taskCount.set(0); this.tasksError.set(true); },
    });
  }

  logout(): void { this.auth.logout(); }
}
