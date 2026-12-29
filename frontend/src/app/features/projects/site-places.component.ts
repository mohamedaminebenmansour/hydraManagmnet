import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Observable, map } from 'rxjs';
import { MessageService } from 'primeng/api';
import { RoleAssignee } from '@app/core/models/process.model';
import { ProjectMember } from '@app/core/models/project.model';
import { ProcessService } from '@app/core/services/process.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const PLACES = [{ code: 'CHEF_PROJET', label: 'Chef de projet' }, { code: 'CHEF_CHANTIER', label: 'Chef de chantier' }] as const;

/**
 * T162: who is chef de projet and chef de chantier here, and who replaces them. The same record as « Règles de validation » (project_role_assignee):
 * this person also receives what the circuits send to that role. A place may stay empty.
 */
@Component({
  selector: 'app-site-places',
  imports: [LoadingComponent, ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Responsables du chantier</h2>
    @if (list(); as all) {
      <ul>
        @for (p of places; track p.code) {
          <li>
            <span class="ic"><hydra-icon name="person" /></span>
            <span class="who"><strong>{{ p.label }}</strong>
              @if (of(p.code); as a) { <em>{{ a.userName }}@if (a.substituteUserName) { · remplaçant : {{ a.substituteUserName }} }</em> } @else { <em><b>Place libre</b></em> }</span>
            @if (canManage() && editing() !== p.code) { <hydra-button label="Modifier" icon="sign" kind="quiet" (press)="edit(p.code)" /> }
            @if (editing() === p.code) {
              <div class="edit">
                <label>Personne
                  <select class="hy-input" (change)="who.set($any($event.target).value)"><option value="">Place libre</option>
                    @for (m of members(); track m.userId) { <option [value]="m.userId" [selected]="m.userId === who()">{{ m.fullName }}</option> }</select></label>
                <label>Remplaçant
                  <select class="hy-input" [disabled]="!who()" (change)="deputy.set($any($event.target).value)"><option value="">Personne</option>
                    @for (m of members(); track m.userId) { @if (m.userId !== who()) { <option [value]="m.userId" [selected]="m.userId === deputy()">{{ m.fullName }}</option> } }</select></label>
                <p><hydra-icon name="info" /> Cette personne reçoit aussi les validations de ce rôle sur ce chantier.</p>
                <div class="do"><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save(p.code)" /><hydra-button kind="quiet" label="Annuler" (press)="editing.set('')" /></div>
              </div>
            }
          </li>
        }
      </ul>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: block; }
    h2 { margin: 0 0 var(--hy-2); font-size: var(--hy-text-l); }
    ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); padding: var(--hy-3) var(--hy-4); border-bottom: 1px solid var(--hy-line); }
    li:last-child { border-bottom: 0; }
    .ic { display: grid; place-items: center; flex: none; width: 40px; height: 40px; border-radius: var(--hy-r); background: var(--hy-brand-soft); color: var(--hy-brand-strong); }
    .who { flex: 1 1 180px; min-width: 0; overflow-wrap: anywhere; }
    em { display: block; font-size: var(--hy-text-s); font-style: normal; color: var(--hy-ink-2); }
    b { color: var(--hy-wait); }
    .edit { flex: 1 0 100%; display: grid; grid-template-columns: repeat(auto-fit, minmax(min(220px, 100%), 1fr)); gap: var(--hy-3); padding-top: var(--hy-2); }
    label { display: grid; gap: var(--hy-1); font-weight: 600; font-size: var(--hy-text-s); }
    .edit p, .do { grid-column: 1 / -1; }
    p { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .do { display: flex; gap: var(--hy-2); }
  `,
})
export class SitePlacesComponent implements OnInit {
  private readonly process = inject(ProcessService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly siteId = input.required<string>();
  readonly members = input.required<ProjectMember[]>();
  /** The gérant or an administrator of the chantier: the rule of the server. */
  readonly canManage = input(false);
  protected readonly places = PLACES;
  protected readonly list = signal<RoleAssignee[] | null>(null);
  protected readonly editing = signal('');
  protected readonly who = signal('');
  protected readonly deputy = signal('');
  protected readonly busy = signal(false);

  ngOnInit(): void { this.load(); }
  private load(): void { this.process.listRoleAssignees(this.siteId()).pipe(takeUntilDestroyed(this.gone)).subscribe(l => this.list.set(l)); }
  protected of(code: string): RoleAssignee | undefined { return this.list()?.find(a => a.roleCode === code); }

  protected edit(code: string): void {
    this.who.set(this.of(code)?.userId ?? '');
    this.deputy.set(this.of(code)?.substituteUserId ?? '');
    this.editing.set(code);
  }

  protected save(code: string): void {
    const who = this.who(), deputy = this.deputy() === who ? '' : this.deputy();
    if (!who && !this.of(code)) { this.editing.set(''); return; }
    const sent: Observable<boolean> = who
      ? this.process.upsertRoleAssignees(this.siteId(), { items: [{ roleCode: code, userId: who, substituteUserId: deputy || null }] }).pipe(map(l => !!l))
      : this.process.deleteRoleAssignee(this.siteId(), code);
    this.busy.set(true);
    // The service says itself what went wrong; the form then stays open with what was chosen.
    sent.pipe(takeUntilDestroyed(this.gone)).subscribe(ok => {
      this.busy.set(false);
      if (!ok) return;
      this.editing.set('');
      this.msgs.add({ severity: 'success', summary: 'Responsable enregistré' });
      this.load();
    });
  }
}
