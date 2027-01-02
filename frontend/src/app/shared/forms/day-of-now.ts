import { DestroyRef, WritableSignal, inject, signal } from '@angular/core';
import { localDay } from '@app/core/models/payable.model';

/**
 * T439: the date that a form proposes, today. A page left open since yesterday must not save with the day before while it says « Aujourd'hui »:
 * as soon as the person touches the page again, the proposed day follows. A day that the person chose, or that comes from a paper, never changes.
 */
export function dayOfNow(): WritableSignal<string> {
  let proposed = localDay(new Date());
  const day = signal(proposed), follow = () => {
    const now = localDay(new Date());
    if (now === proposed) return;
    if (day() === proposed) day.set(now);
    proposed = now;
  };
  const moments = ['visibilitychange', 'pointerdown', 'keydown', 'focusin', 'input'];
  moments.forEach(m => document.addEventListener(m, follow, true));
  inject(DestroyRef).onDestroy(() => moments.forEach(m => document.removeEventListener(m, follow, true)));
  return day;
}
