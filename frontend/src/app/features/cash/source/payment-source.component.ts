import { ChangeDetectionStrategy, Component, computed, inject, input, linkedSignal, output, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, catchError, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { SourceReasonComponent } from './reason-field.component';
import { PaymentSource, SourceApi } from './source.api';
import { sourceLook } from './source-words';

/** « Payé pour quoi ? » (T57): the document behind a payment; when there is none, add it or say why. Shows nothing when nothing is to be justified. */
@Component({
  selector: 'app-payment-source',
  imports: [ButtonComponent, FieldComponent, FileInputComponent, IconComponent, SourceReasonComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (view(); as v) {
      @if (look(); as l) {
        <section [class.missing]="v.source === 'NONE'" aria-label="Payé pour quoi ?">
          <div class="line"><hydra-icon name="document" /><strong>Payé pour quoi ?</strong><hydra-status [tone]="l.tone" [label]="l.label" /></div>
          @if (v.reason) { <p>« {{ v.reason }} » <small>{{ v.reasonBy }}, le {{ v.reasonOn!.split('-').reverse().join('/') }}</small></p> }
          @if (v.canFix && !fixing()) { <hydra-button [label]="v.source === 'NONE' ? 'Ajouter un document ou une raison' : 'Ajouter le document'" icon="add" (press)="fixing.set(true)" /> }
          @if (v.canFix && fixing()) {
            <hydra-field label="Document" [for]="fieldId + 'f'" [optional]="true"><hydra-file-input [inputId]="fieldId + 'f'" [(file)]="file" /></hydra-field>
            @if (!file()) { <app-source-reason [inputId]="fieldId + 'r'" [(reason)]="reason" [error]="wrong() ? 'Ajoutez un document, ou dites pourquoi il n\\'y en a pas.' : ''" /> }
            <div class="acts">
              <hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
              <hydra-button kind="quiet" label="Annuler" [disabled]="busy()" (press)="close()" />
            </div>
          }
        </section>
      }
    }
  `,
  styles: `
    :host { display: block; } :host:empty { display: none; }
    section { display: grid; justify-items: start; gap: var(--hy-3); margin: var(--hy-4) 0; padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .missing { background: var(--hy-wait-soft); }
    .line { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); } .line hydra-icon { color: var(--hy-ink-2); }
    p { margin: 0; overflow-wrap: anywhere; } small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    hydra-field, app-source-reason { width: 100%; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class PaymentSourceComponent {
  private static count = 0;
  readonly movementId = input.required<string>();
  /** A document or a reason was saved. */
  readonly saved = output<void>();
  private readonly api = inject(SourceApi);
  private readonly msgs = inject(MessageService);
  protected readonly fieldId = `src-${++PaymentSourceComponent.count}`;

  private readonly loaded = toSignal(toObservable(this.movementId).pipe(switchMap(id => this.api.of(id).pipe(catchError(() => of(null))))), { initialValue: null });
  protected readonly view = linkedSignal<PaymentSource | null>(() => this.loaded());
  protected readonly look = computed(() => { const s = this.view()?.source; return s ? sourceLook(s) : null; });
  protected readonly fixing = linkedSignal(() => { this.movementId(); return false; });
  protected readonly file = linkedSignal<File | null>(() => { this.movementId(); return null; });
  readonly reason = linkedSignal(() => this.loaded()?.reason ?? '');
  private readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly wrong = computed(() => this.tried() && this.reason().trim().length < 3);

  protected close(): void { this.fixing.set(false); this.tried.set(false); this.file.set(null); this.reason.set(this.view()?.reason ?? ''); }

  protected save(): void {
    const file = this.file();
    this.tried.set(true);
    if (this.busy() || !file && this.wrong()) return;
    const call: Observable<PaymentSource> = file ? this.api.attach(this.movementId(), file) : this.api.explain(this.movementId(), this.reason().trim());
    this.busy.set(true);
    call.subscribe({
      next: v => {
        this.busy.set(false);
        this.view.set(v);
        this.close();
        this.msgs.add({ severity: 'success', summary: file ? 'Document ajouté' : 'Raison enregistrée' });
        this.saved.emit();
      },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }
}
