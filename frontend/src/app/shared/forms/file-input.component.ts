import { ChangeDetectionStrategy, Component, computed, input, model, signal } from '@angular/core';
import { compressImage } from '@app/shared/image-compress';
import { IconComponent } from '@app/shared/ui/icon.component';

const MAX = 50 * 1024 * 1024;
const KINDS = {
  paper: { types: /\.(pdf|png|jpe?g|webp)$/i, accept: '.pdf,.png,.jpg,.jpeg,.webp,image/*', what: 'Photo ou fichier', hint: 'PDF ou image, 50 Mo au plus', wrong: 'Choisissez un PDF ou une image.', icon: 'photo' },
  sheet: { types: /\.(xlsx|xls|csv)$/i, accept: '.xlsx,.xls,.csv', what: 'Fichier Excel', hint: '.xlsx, .xls ou .csv', wrong: 'Choisissez un fichier Excel ou CSV.', icon: 'export' },
} as const;

/** `kind="sheet"`: an Excel list. Otherwise one paper: choose it, drop it on a computer, or photograph it on a phone. Photos are made smaller before they leave. */
@Component({
  selector: 'hydra-file-input',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (file(); as f) {
      <div class="kept">
        <hydra-icon name="document" /><span>{{ f.name }} <em>{{ size(f.size) }}</em></span>
        <button type="button" (click)="file.set(null)" [attr.aria-label]="'Retirer ' + f.name"><hydra-icon name="close" /> Retirer</button>
      </div>
    } @else {
      <label [class.over]="over()" (dragover)="$event.preventDefault(); over.set(true)" (dragleave)="over.set(false)" (drop)="drop($event)">
        <input type="file" [accept]="k().accept" [id]="inputId()" (change)="take($any($event.target))" />
        <hydra-icon [name]="k().icon" /> <span>{{ k().what }} <em>{{ k().hint }}</em></span>
      </label>
    }
    @if (problem()) { <p role="alert">{{ problem() }}</p> }
  `,
  styles: `
    :host { display: block; }
    label, .kept { display: flex; align-items: center; gap: var(--hy-3); min-height: 56px; padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); }
    label { border: 1px dashed var(--hy-field-line); cursor: pointer; color: var(--hy-brand-strong); font-weight: 600; }
    label:hover, .over { background: var(--hy-brand-soft); }
    label:focus-within { outline: 3px solid var(--hy-focus); }
    input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .kept { border: 1px solid var(--hy-line); background: var(--hy-ground); }
    span { display: grid; flex: 1; min-width: 0; overflow-wrap: anywhere; }
    em { font-size: var(--hy-text-s); font-style: normal; font-weight: 400; color: var(--hy-ink-2); }
    button { display: inline-flex; align-items: center; gap: var(--hy-1); min-height: var(--hy-touch); border: 0; background: none; color: var(--hy-brand);
      font: 600 var(--hy-text)/1 var(--hy-font); cursor: pointer; }
    p { margin: 6px 0 0; font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-bad); }
  `,
})
export class FileInputComponent {
  readonly inputId = input.required<string>();
  readonly kind = input<keyof typeof KINDS>('paper');
  readonly file = model<File | null>(null);
  protected readonly k = computed(() => KINDS[this.kind()]);
  protected readonly over = signal(false);
  protected readonly problem = signal('');

  protected size(bytes: number): string {
    return bytes >= 1024 * 1024 ? `${(bytes / 1024 / 1024).toFixed(1).replace('.', ',')} Mo` : `${Math.max(1, Math.round(bytes / 1024))} Ko`;
  }

  protected take(box: HTMLInputElement): void {
    const f = box.files?.[0];
    box.value = '';
    if (f) void this.keep(f);
  }

  protected drop(e: DragEvent): void {
    e.preventDefault();
    this.over.set(false);
    const f = e.dataTransfer?.files[0];
    if (f) void this.keep(f);
  }

  private async keep(f: File): Promise<void> {
    if (!this.k().types.test(f.name)) return this.problem.set(this.k().wrong);
    if (f.size > MAX) return this.problem.set('Ce fichier dépasse 50 Mo.');
    this.problem.set('');
    // A photo that cannot be read here is sent as it is: the server decides.
    this.file.set(f.type.startsWith('image/') ? await compressImage(f).catch(() => f) : f);
  }
}
