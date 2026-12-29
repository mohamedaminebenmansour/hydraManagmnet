import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PROJECT_ROLE_LABELS, ProjectMember } from '@app/core/models/project.model';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { SiteTeamsComponent } from '../field/site-teams.component';
import { MemberPanelComponent, ROLE_ICONS } from './member-panel.component';
import { SiteCheckerComponent } from './site-checker.component';
import { SitePlacesComponent } from './site-places.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** Tab « Équipe » of a chantier: who is responsible, the teams (T162), who sees it and with which role. The server refuses a change to who may not make it; here the buttons are absent. */
@Component({
  selector: 'app-site-team',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, ErrorComponent, IconComponent, MemberPanelComponent, StatusComponent, SiteCheckerComponent, SitePlacesComponent, SiteTeamsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (members(); as all) { <app-site-places class="part" [siteId]="siteId()" [members]="all" [canManage]="places()" />
      @if (works || places()) { <app-site-checker class="part" [siteId]="siteId()" [members]="all" [canManage]="places()" /> } }
    @if (teams) { <app-site-teams class="part" [siteId]="siteId()" /> }
    <h2>Membres du chantier</h2>
    <div class="head">
      <p><hydra-icon name="info" /> Ces personnes voient ce chantier, avec le gérant et les rôles qui voient tous les chantiers.</p>
      @if (canManage()) { <hydra-button label="Ajouter un membre" icon="add" kind="main" (press)="edit(null)" /> }
    </div>
    @if (failed()) { <hydra-error text="Impossible de lire l'équipe du chantier." (retry)="load()" /> }
    @else if (members(); as all) {
      <ul>
        @for (m of all; track m.userId) {
          <li>
            <span class="ic"><hydra-icon [name]="icon(m)" /></span>
            <span class="who"><strong>{{ m.fullName }}</strong>@if (m.active === false) { <hydra-status tone="off" label="Compte arrêté" /> }<em>{{ label(m) }}</em></span>
            @if (canManage()) {
              <span class="do">
                @if (m.active !== false) { <hydra-button label="Modifier" icon="sign" kind="quiet" (press)="edit(m)" /> }
                <hydra-button label="Retirer" icon="remove" kind="quiet" (press)="remove(m)" />
              </span>
            }
          </li>
        } @empty { <hydra-empty icon="person" text="Personne n'est encore dans l'équipe." /> }
      </ul>
    } @else { <hydra-loading shape="small" /> }
    @if (canManage()) { <app-member-panel [siteId]="siteId()" [members]="members() ?? []" [target]="target()" [(open)]="open" (saved)="load()" /> }
  `,
  styles: `
    .part { margin-bottom: var(--hy-5); }
    h2 { margin: 0 0 var(--hy-2); font-size: var(--hy-text-l); }
    .head { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); margin-bottom: var(--hy-3); }
    .head p { flex: 1 1 280px; margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; }
    .ic { display: grid; place-items: center; flex: none; width: 40px; height: 40px; border-radius: var(--hy-r); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .who { flex: 1 1 180px; min-width: 0; overflow-wrap: anywhere; }
    em { display: block; font-size: var(--hy-text-s); font-style: normal; color: var(--hy-ink-2); }
    .do { display: flex; }
  `,
})
export class SiteTeamComponent implements OnInit {
  private readonly projects = inject(ProjectService);
  private readonly auth = inject(AuthService);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  readonly siteId = input.required<string>();
  protected readonly members = signal<ProjectMember[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly target = signal<ProjectMember | null>(null);
  protected readonly open = signal(false);
  /** The rule of the server (ProjectController). */
  protected readonly canManage = computed(() => this.auth.can(PERM.PROJECT_ASSIGN) || this.auth.can(PERM.PROJECT_WRITE));

  /** T162: the rule of the server for « Responsables »: the gérant, or an administrator of this chantier. */
  protected readonly places = computed(() => !!this.auth.me()?.isOwner || !!this.members()?.some(m => m.userId === this.auth.me()?.id && m.projectRole === 'ADMIN'));
  /** T315: who sends or checks the work of the site, or names the person who checks it. */
  protected readonly works = this.auth.can(PERM.FIELD_CREATE) || this.auth.can(PERM.FIELD_CHECK);
  protected readonly teams = this.auth.can(PERM.SITE_DAY_READ);

  ngOnInit(): void { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.projects.listMembers(this.siteId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: l => this.members.set(l ?? []), error: () => this.failed.set(true) });
  }

  protected icon(m: ProjectMember) { return ROLE_ICONS[m.projectRole] ?? 'read'; }

  protected label(m: ProjectMember): string {
    return [PROJECT_ROLE_LABELS[m.projectRole] ?? m.projectRole, m.canUpload ? 'dépose des documents' : '', m.email].filter(Boolean).join(' · ');
  }

  protected edit(m: ProjectMember | null): void { this.target.set(m); this.open.set(true); }

  protected async remove(m: ProjectMember): Promise<void> {
    if (!await this.asker.ask({ title: 'Retirer de l\'équipe', text: m.active === false ? `Le compte de ${m.fullName} est arrêté. Son travail sur ce chantier garde son nom.` : `${m.fullName} ne verra plus ce chantier par l'équipe. Son travail garde son nom.`, yes: 'Oui, retirer', danger: true })) return;
    this.projects.removeMember(this.siteId(), m.userId).subscribe({
      next: () => { this.msgs.add({ severity: 'success', summary: 'Retiré de l\'équipe', detail: m.fullName }); this.load(); },
      error: (e: HttpErrorResponse) => this.msgs.add({ severity: 'error', summary: 'Rien n\'a changé', detail: e.error?.message ?? 'Retrait impossible' }),
    });
  }
}
