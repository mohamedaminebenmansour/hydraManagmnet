import { Injector } from '@angular/core';

/** T184: the browser said yes for this person. Kept here: another person on this device must not be told, and the same one must not be asked twice. */
export const YES = 'hydra.push';

export const canPush = (): boolean => 'serviceWorker' in navigator && 'PushManager' in window && 'Notification' in window;

/** At each sign-in, only where somebody said yes: the rest of the code is not even loaded for the others. */
export async function resumePush(injector: Injector, person: string | undefined): Promise<void> {
  if (!person || !canPush() || Notification.permission !== 'granted') return;
  const { PushDevice } = await import('./push-device');
  await injector.get(PushDevice).resume(person);
}

/** This browser answers « gone » from now on. The server deletes its line by itself. */
export async function silence(): Promise<void> {
  if (!canPush() || Notification.permission !== 'granted') return;
  try { await (await (await navigator.serviceWorker.getRegistration())?.pushManager.getSubscription())?.unsubscribe(); } catch { /* no network: the server knows */ }
}
