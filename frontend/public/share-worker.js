/*
 * T176: receives a voice, a photo or a text shared from WhatsApp (Android, HYDRA installed from Chrome) and keeps it until the page takes it.
 * T184: shows the notices of HYDRA, and opens the page behind them (docs/modules/platform/prevenu.md).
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

/* One notice at a time: the last one replaces the one before. The browser asks that something is always shown. */
self.addEventListener('push', e => {
  let m = {};
  try { m = e.data.json(); } catch { /* the service lost the text: the words below are true too */ }
  e.waitUntil(self.registration.showNotification('HYDRA', {
    body: m.text || 'Quelque chose vous attend.', tag: 'hydra', renotify: true, lang: 'fr', icon: '/img/hydra-192.png', data: { page: m.page },
  }));
});

/* A page already open may hold a form that is not sent: it is never changed. The same page is shown again, else a new one opens. */
self.addEventListener('notificationclick', e => {
  e.notification.close();
  const said = (e.notification.data || {}).page, page = typeof said === 'string' && /^\/[a-z-]*$/.test(said) ? said : '/';
  e.waitUntil((async () => {
    const open = await self.clients.matchAll({ type: 'window' });
    const same = open.find(c => new URL(c.url).pathname === page);
    return same ? same.focus() : self.clients.openWindow(page);
  })());
});
