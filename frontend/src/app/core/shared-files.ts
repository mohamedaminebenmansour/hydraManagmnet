/**
 * T176: what WhatsApp gave to HYDRA by « Partager ». `share-worker.js` keeps the files in this box of the browser until the page takes them.
 * They wait there through the sign-in, one day at most. Read once: the box is emptied when the files are taken.
 */
const BOX = 'hydra-share';
const KEPT = '/a-ecouter/partage/';
const DAY = 24 * 3600 * 1000;

export async function sharedWaiting(): Promise<boolean> {
  if (typeof caches === 'undefined' || !(await caches.has(BOX))) return false;
  return (await (await caches.open(BOX)).keys()).length > 0;
}

export async function takeShared(): Promise<{ files: File[]; text: string }> {
  const out = { files: [] as File[], text: '' };
  if (!(await sharedWaiting())) return out;
  const box = await caches.open(BOX);
  for (const key of await box.keys()) {
    const r = await box.match(key);
    if (!r || Date.now() - Number(r.headers.get('X-Kept') ?? 0) > DAY) continue;
    if (key.url.endsWith(KEPT + 'text')) { out.text = await r.text(); continue; }
    out.files.push(new File([await r.blob()], decodeURIComponent(r.headers.get('X-Name') ?? 'partage'), { type: r.headers.get('Content-Type') ?? '' }));
  }
  await caches.delete(BOX);
  return out;
}

/** The worker only receives a share. It keeps no page: nobody works on an old version of HYDRA because of it. */
export function listenToShares(): void {
  if ('serviceWorker' in navigator && window.isSecureContext) void navigator.serviceWorker.register('/share-worker.js').catch(() => {});
}
