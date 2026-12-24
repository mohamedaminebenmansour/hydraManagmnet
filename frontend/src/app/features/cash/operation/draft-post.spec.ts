import { TestBed } from '@angular/core/testing';
import { DraftPostComponent } from './draft-post.component';

/** T126: « Valider » only for who the server lets validate. */
describe('Validate a receipt or a transfer (T126)', () => {
  const show = (inputs: Record<string, unknown>) => {
    const f = TestBed.createComponent(DraftPostComponent);
    for (const [k, v] of Object.entries({ allowed: true, refusal: null, ...inputs })) f.componentRef.setInput(k, v);
    let pressed = 0;
    f.componentInstance.post.subscribe(() => pressed++);
    f.detectChanges();
    const el = f.nativeElement as HTMLElement, button = el.querySelector('button');
    button?.click();
    return { text: el.textContent!, button, pressed };
  };

  it('its author above the limit reads the reason of the server, and has no button', () => {
    const refusal = "Au-delà de 1000 TND, une autre personne doit valider ce mouvement (vous l'avez saisi).";
    const { text, button } = show({ refusal });
    expect(button).toBeNull();
    expect(text).toContain(refusal);
    expect(text).toContain('Mes actions');
  });

  it('who may validate presses once', () => {
    expect(show({}).pressed).toBe(1);
    expect(show({ busy: true }).pressed).withContext('nothing while the server answers').toBe(0);
  });

  it('without the right: no button, and why', () => {
    const { text, button } = show({ allowed: false });
    expect(button).toBeNull();
    expect(text).toContain('Seul un utilisateur autorisé');
  });
});
