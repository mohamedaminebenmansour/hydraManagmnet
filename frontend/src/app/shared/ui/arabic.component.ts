import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { ArabicService } from '@app/core/arabic.service';

/** T230: the Arabic word under a French one, when the person asked for it. It stays on the side of the French word. Takes no room otherwise. A screen reader keeps the French word, so no name changes. */
@Component({
  selector: 'hydra-ar',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `@if (word(); as w) {<span lang="ar" dir="rtl" aria-hidden="true">{{ w }}</span>}`,
  styles: `
    :host { display: block; }
    :host:empty { display: none; }
    span { display: inline-block; font-size: var(--hy-text); font-weight: 600; line-height: 1.3; letter-spacing: normal; }
  `,
})
export class ArabicComponent {
  readonly of = input.required<string>();
  private readonly arabic = inject(ArabicService);
  protected readonly word = computed(() => this.arabic.of(this.of()));
}
