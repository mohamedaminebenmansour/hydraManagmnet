import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, model, signal, untracked } from '@angular/core';
import { compressImage } from '@app/shared/image-compress';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

interface Shown { file: File; url: string }

/**
 * T127: several photos, the camera first (DESIGN-RULES §2), each one shown small and easy to remove. Photos are made smaller before they leave.
 * Used by every form of the site.
 * `<hydra-photos label="Photos" [max]="5" [pdf]="true" [(files)]="files" />`
 */
@Component({
  selector: 'hydra-photos',
  imports: [ArabicComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h3>{{ label() }} <small>{{ files().length ? files().length + ' sur ' + max() : hint() }}</small><hydra-ar [of]="label()" /></h3>
    @if (files().length < max()) {
      <div class="pick">
        <label class="camera"><input type="file" accept="image/*" capture="environment" (change)="pick($event)" /><hydra-icon name="photo" /> <span>Prendre une photo<hydra-ar [of]="'Prendre une photo'" /></span></label>
        <label><input type="file" [accept]="pdf() ? 'image/jpeg,image/png,image/webp,application/pdf' : 'image/*'" multiple (change)="pick($event)" /><hydra-icon name="upload" /> <span>Choisir<hydra-ar [of]="'Choisir'" /></span></label>
      </div>
    }
    @if (preparing()) { <p role="status"><hydra-icon name="busy" /> Préparation de la photo…</p> }
    @if (shown().length) {
      <ul>
        @for (x of shown(); track x.url; let i = $index) {
          <li>
            @if (x.file.type === 'application/pdf') { <span><hydra-icon name="pdf" /> PDF</span> } @else { <img [src]="x.url" [alt]="'Photo ' + (i + 1)" /> }
            <button type="button" (click)="drop(i)"><hydra-icon name="close" /> Retirer</button>
          </li>
        }
      </ul>
    }
    @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    h3, p, ul { margin: 0; padding: 0; }
    h3 { font-size: var(--hy-text); }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .pick { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .pick label { display: inline-flex; flex: 1 1 auto; align-items: center; justify-content: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-field-line);
      border-radius: var(--hy-r); background: var(--hy-surface); font-weight: 600; cursor: pointer; }
    .pick .camera { border-color: var(--hy-brand); color: var(--hy-brand-strong); background: var(--hy-brand-soft); }
    .pick label:focus-within { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .pick input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    ul { display: grid; grid-template-columns: repeat(auto-fill, minmax(120px, 1fr)); gap: var(--hy-2); list-style: none; }
    li { display: grid; border: 1px solid var(--hy-line); border-radius: var(--hy-r); overflow: hidden; }
    img, li span { width: 100%; height: 100px; object-fit: cover; }
    li span { display: grid; place-content: center; grid-auto-flow: column; gap: var(--hy-1); background: var(--hy-ground); }
    button { display: inline-flex; align-items: center; justify-content: center; gap: var(--hy-1); min-height: var(--hy-touch); border: 0; background: var(--hy-surface); color: var(--hy-brand); font: 600 var(--hy-text)/1 var(--hy-font); cursor: pointer; }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 640px) { .pick .camera { flex-basis: 100%; min-height: var(--hy-touch-site); font-size: var(--hy-text-l); } }
  `,
})
export class PhotosComponent {
  readonly label = input('Photos');
  readonly hint = input('');
  readonly max = input(5);
  /** A paper may also be a PDF. */
  readonly pdf = input(false);
  readonly files = model<File[]>([]);
  protected readonly shown = signal<Shown[]>([]);
  protected readonly preparing = signal(false);
  protected readonly problem = signal('');

  constructor() {
    // The page may empty the list: the small pictures follow the files, and their memory is given back.
    effect(() => {
      const files = this.files(), before = untracked(this.shown);
      const next = files.map(file => before.find(x => x.file === file) ?? { file, url: URL.createObjectURL(file) });
      before.filter(x => !files.includes(x.file)).forEach(x => URL.revokeObjectURL(x.url));
      this.shown.set(next);
    });
    inject(DestroyRef).onDestroy(() => this.shown().forEach(x => URL.revokeObjectURL(x.url)));
  }

  protected async pick(e: Event): Promise<void> {
    const box = e.target as HTMLInputElement, chosen = Array.from(box.files ?? []);
    box.value = '';
    this.problem.set('');
    this.preparing.set(true);
    for (const f of chosen) {
      if (this.files().length >= this.max()) { this.problem.set(`${this.max()} au plus : les autres ne sont pas ajoutées.`); break; }
      // A photo that cannot be read here is sent as it is: the server decides.
      const file = f.type.startsWith('image/') ? await compressImage(f).catch(() => f) : f;
      this.files.update(all => [...all, file]);
    }
    this.preparing.set(false);
  }

  protected drop(i: number): void { this.files.update(all => all.filter((_, x) => x !== i)); }
}
