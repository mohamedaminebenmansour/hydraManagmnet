/*
 * T176: receives a voice, a photo or a text shared from WhatsApp (Android, HYDRA installed from Chrome) and keeps it until the page takes it.
 * It answers this one address and nothing else: no page and no answer of the server is ever kept here.
 */
const BOX = 'hydra-share';
const DOOR = '/a-ecouter/partage';
const MOST = 10;

self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));

self.addEventListener('fetch', e => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'POST' || url.origin !== self.location.origin || url.pathname !== DOOR) return;
  e.respondWith((async () => {
    try {
      const form = await e.request.formData();
      await caches.delete(BOX);                                   // one share at a time: the last one
      const box = await caches.open(BOX), now = String(Date.now());
      const files = form.getAll('files').filter(f => typeof f !== 'string').slice(0, MOST);
      await Promise.all(files.map((f, i) => box.put(`${DOOR}/${i}`, new Response(f, { headers: { 'Content-Type': f.type || 'application/octet-stream', 'X-Name': encodeURIComponent(f.name), 'X-Kept': now } }))));
      const text = ['title', 'text', 'url'].map(k => form.get(k)).filter(v => typeof v === 'string' && v.trim()).join('\n').slice(0, 2000);
      if (text) await box.put(`${DOOR}/text`, new Response(text, { headers: { 'X-Kept': now } }));
      return Response.redirect('/a-ecouter?partage=1', 303);
    } catch {
      return Response.redirect('/a-ecouter?partage=perdu', 303);
    }
  })());
});
