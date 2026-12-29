import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { Project } from '@app/core/models/project.model';
import { PERM } from '@app/core/permissions';
import { ProjectService, SiteEnd } from '@app/core/services/project.service';
import { AlertComponent } from '@app/shared/ui/alert.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { MessageService } from 'primeng/api';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** T306 (docs/modules/project/fin-de-chantier.md): close a chantier, open it again, delete one created by mistake. The server decides and says why. */
@Component({
  selector: 'app-site-end',
  imports: [AlertComponent, ButtonComponent, ErrorComponent, LoadingComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (site().status === 'CLOTURE') {
      <hydra-alert title="Chantier clôturé" text="Il ne reçoit plus de travaux, de commandes, de plans, de photos ni de personnes. L'argent encore dû se paie et s'encaisse.">
        @if (manages()) { <hydra-button label="Rouvrir le chantier" icon="open" [busy]="busy()" (press)="reopen()" /> }
        @else { <span>Le gérant peut le rouvrir.</span> }
      </hydra-alert>
    }
    <hydra-panel title="Fin du chantier" [(open)]="open">
      @if (failed()) { <hydra-error [text]="failed()" (retry)="read()" /> }
      @else if (end(); as e) {
        <section>
          <h3>Clôturer</h3>
          <p>Le chantier reste visible avec tout son passé. Il ne reçoit plus de travaux, de commandes, de plans, de photos ni de personnes. L'argent encore dû se paie et s'encaisse.</p>
          @if (e.open.length) { <hydra-alert tone="wait" title="Pas encore terminé" [text]="e.open.join(', ') + '.'" /> }
          <hydra-button label="Clôturer le chantier" kind="main" icon="private" [busy]="busy()" (press)="close(e)" />
        </section>
        @if (manages()) {
          <section>
            <h3>Supprimer</h3>
            @if (e.stops.length) { <p>Seul un chantier vide se supprime. Celui-ci contient : {{ e.stops.join(', ') }}.</p> }
            @else {
              <p>Rien n'est écrit sur ce chantier. Son nom reste dans le journal.</p>
              <hydra-button label="Supprimer le chantier" kind="danger" icon="remove" [busy]="busy()" (press)="remove()" />
            }
          </section>
        }
      } @else { <hydra-loading /> }
    </hydra-panel>
  `,
  styles: `
    hydra-alert { margin-bottom: var(--hy-4); }
    section + section { margin-top: var(--hy-5); padding-top: var(--hy-5); border-top: 1px solid var(--hy-line); }
    h3 { margin: 0 0 var(--hy-2); font-size: var(--hy-text); }
    p { margin: 0 0 var(--hy-4); color: var(--hy-ink-2); }
  `,
})
export class SiteEndComponent {
  private readonly api = inject(ProjectService);
  private readonly asker = inject(AskService);
  private readonly said = inject(MessageService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  readonly site = input.required<Project>();
  readonly open = model(false);
  readonly changed = output<void>();

  protected readonly manages = computed(() => this.auth.can(PERM.PROJECT_MANAGE));
  protected readonly end = signal<SiteEnd | null>(null);
  protected readonly failed = signal('');
  protected readonly busy = signal(false);

  constructor() {
    effect(() => { if (this.open()) untracked(() => this.read()); });
  }

  protected read(): void {
    this.failed.set('');
    this.end.set(null);
    this.api.end(this.site().id).subscribe({
      next: e => this.end.set(e),
      error: (e: HttpErrorResponse) => this.failed.set(e.error?.message ?? 'Impossible de lire ce qui reste sur ce chantier.'),
    });
  }

  protected async close(e: SiteEnd): Promise<void> {
    const rest = e.open.length ? ` Il reste : ${e.open.join(', ')}.` : '';
    if (await this.asker.ask({ title: `Clôturer « ${this.site().name} » ?`, text: `Plus personne n'y ajoute de travail.${rest} Le gérant peut le rouvrir.`, yes: 'Oui, clôturer' }))
      this.send(this.api.close(this.site().id), 'Chantier clôturé');
  }

  protected reopen(): void { this.send(this.api.reopen(this.site().id), 'Chantier rouvert'); }

  protected async remove(): Promise<void> {
    if (await this.asker.ask({ title: `Supprimer « ${this.site().name} » ?`, text: 'Ses dossiers vides et son équipe partent avec lui. Cela ne se défait pas.', yes: 'Oui, supprimer', danger: true }))
      this.send(this.api.remove(this.site().id), 'Chantier supprimé', () => this.router.navigateByUrl('/projects'));
  }

  private send(call: Observable<unknown>, done: string, then: () => void = () => this.changed.emit()): void {
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.said.add({ severity: 'success', summary: done }); then(); },
      error: (e: HttpErrorResponse) => { this.busy.set(false); this.said.add({ severity: 'error', summary: 'Impossible', detail: e.error?.message ?? 'Réessayez dans un instant.' }); },
    });
  }
}
