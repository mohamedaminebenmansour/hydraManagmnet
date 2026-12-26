/**
 * T184: a false service of notices, and browsers that believe it. Nothing reaches Google, Mozilla, Microsoft or Apple.
 * The server must be started with HYDRA_PUSH_KEY=<anything> and HYDRA_PUSH_INSTEAD=http://127.0.0.1:9911/ . What it sends is opened here as a browser does (RFC 8291),
 * then given to the true service worker of the page, which shows it.
 */
import { createDecipheriv, createECDH, createHmac, randomBytes, randomUUID } from 'node:crypto';
import { createServer } from 'node:http';

const b64 = b => b.toString('base64url');
const hkdf = (salt, key, info, n) => createHmac('sha256', createHmac('sha256', salt).update(key).digest()).update(Buffer.concat([info, Buffer.from([1])])).digest().subarray(0, n);

function openLetter(b, body) {
  const salt = body.subarray(0, 16), sender = body.subarray(21, 21 + body[20]), closed = body.subarray(21 + body[20]);
  const input = hkdf(b.auth, b.ecdh.computeSecret(sender), Buffer.concat([Buffer.from('WebPush: info\0'), b.ecdh.getPublicKey(), sender]), 32);
  const c = createDecipheriv('aes-128-gcm', hkdf(salt, input, Buffer.from('Content-Encoding: aes128gcm\0'), 16), hkdf(salt, input, Buffer.from('Content-Encoding: nonce\0'), 12));
  c.setAuthTag(closed.subarray(-16));
  return Buffer.concat([c.update(closed.subarray(0, -16)), c.final()]).subarray(0, -1).toString('utf8');
}

export class PushService {
  constructor(port = 9911) {
    this.browsers = new Map();
    this.answer = 201;
    this.asked = 0;
    this.server = createServer((q, r) => {
      const parts = [];
      q.on('data', d => parts.push(d)).on('end', () => {
        this.asked++;
        const b = this.browsers.get(q.headers['x-push-to']), code = this.answer !== 201 ? this.answer : b?.alive ? 201 : 410;
        if (code === 201) { const text = openLetter(b, Buffer.concat(parts)); b.notices.push({ ...JSON.parse(text), at: Date.now(), urgency: q.headers.urgency }); void b.show(text); }
        r.writeHead(code).end();
      });
    }).listen(port, '127.0.0.1');
  }
  stop() { this.server.close(); }

  /** This browser (a Person of lib.mjs) can say yes. Its address changes each time it subscribes, as in real life. */
  async give(person) {
    const all = person.notices = [], origin = new URL(person.page.url()).origin;
    await person.context.grantPermissions(['notifications', 'microphone'], { origin });
    const cdp = await person.context.newCDPSession(person.page);
    let registration;
    cdp.on('ServiceWorker.workerRegistrationUpdated', e => { registration = e.registrations.find(x => !x.isDeleted)?.registrationId ?? registration; });
    await cdp.send('ServiceWorker.enable');
    const show = data => registration && cdp.send('ServiceWorker.deliverPushMessage', { origin, registrationId: registration, data }).catch(() => {});
    await person.context.exposeFunction('__newPush', () => {
      const ecdh = createECDH('prime256v1'), auth = randomBytes(16), endpoint = 'https://fcm.googleapis.com/fcm/send/' + randomUUID();
      ecdh.generateKeys();
      this.browsers.set(endpoint, { ecdh, auth, notices: all, show, alive: true });
      return { endpoint, p256dh: b64(ecdh.getPublicKey()), auth: b64(auth) };
    });
    await person.context.exposeFunction('__endPush', endpoint => { const b = this.browsers.get(endpoint); if (b) b.alive = false; });
    await person.context.addInitScript(() => {
      const BOX = '__push', bytes = k => Uint8Array.from(atob(k.replace(/-/g, '+').replace(/_/g, '/')), c => c.charCodeAt(0)).buffer;
      const wrap = s => s && { endpoint: s.endpoint, options: { applicationServerKey: bytes(s.key) }, toJSON: () => ({ keys: { p256dh: s.p256dh, auth: s.auth } }),
        unsubscribe: async () => { localStorage.removeItem(BOX); await window.__endPush(s.endpoint); return true; } };
      PushManager.prototype.getSubscription = async () => wrap(JSON.parse(localStorage.getItem(BOX) || 'null'));
      PushManager.prototype.subscribe = async o => { const s = { ...await window.__newPush(), key: o.applicationServerKey }; localStorage.setItem(BOX, JSON.stringify(s)); return wrap(s); };
    });
    await person.page.reload();
    await person.quiet();
  }
}

/** The new notices of this person, waited for as long as a person would find normal. seconds: how long it took since `from`. */
export async function told(person, from, most = 60) {
  const had = person.seen ?? 0;
  for (let i = 0; i < most * 4 && person.notices.length === had; i++) await new Promise(r => setTimeout(r, 250));
  const fresh = person.notices.slice(had);
  person.seen = person.notices.length;
  return { texts: fresh.map(n => n.text), seconds: fresh.length ? Math.round((fresh[0].at - from) / 1000) : null, pages: fresh.map(n => n.page), urgency: fresh.map(n => n.urgency) };
}

/** What the true service worker shows now on this device. */
export const shown = person => person.page.evaluate(async () => (await (await navigator.serviceWorker.getRegistration()).getNotifications()).map(n => `${n.title} : ${n.body}`));
