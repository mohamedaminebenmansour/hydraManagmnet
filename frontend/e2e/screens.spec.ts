import { expect, Page, test } from '@playwright/test';

/**
 * Every page of the menu, for each person, on a computer and on a phone.
 * The people are the « HYDRA Démo » company (backend config/demo, profile `demo`); their password is HYDRA_DEMO_PASSWORD.
 * A page passes when it has a title, no error message, no failed server call, no browser error,
 * nothing wider than the phone, no button hidden under something else, and no table cut on a computer (T204).
 * Each page is photographed in e2e-results/screens/.
 */
const PEOPLE = [
  { who: 'gerant', email: 'gerant.demo@demo.hydra.tn' },
  { who: 'chef-de-projet', email: 'finance.demo@demo.hydra.tn' },
  { who: 'conducteur', email: 'chef.demo@demo.hydra.tn' },   // named « Chef Chantier », with the role of a conducteur
  // T205: the real roles (backend DemoRolesScenario)
  { who: 'chef-equipe', email: 'equipe.demo@demo.hydra.tn' },
  { who: 'chef-de-chantier', email: 'chantier.demo@demo.hydra.tn' },
  { who: 'magasinier', email: 'magasin.demo@demo.hydra.tn' },
  { who: 'mecanicien', email: 'mecanicien.demo@demo.hydra.tn' },
  { who: 'metreur', email: 'metreur.demo@demo.hydra.tn' },
  { who: 'acheteur', email: 'achat.demo@demo.hydra.tn' },
  { who: 'finance', email: 'argent.demo@demo.hydra.tn' },
  { who: 'direction', email: 'direction.demo@demo.hydra.tn' },
  { who: 'comptable', email: 'comptable.demo@demo.hydra.tn' },
];
test.describe.configure({ mode: 'parallel' });   // each person has their own browser
const SIZES = [
  { name: 'ordinateur', width: 1280, height: 900 },
  { name: 'telephone', width: 375, height: 812 },
];
const PASSWORD = process.env['HYDRA_DEMO_PASSWORD'] ?? '';

/**
 * Problems already known, each with the task that fixes it and its reason; any other problem fails.
 * Empty since T34. Add a line only with a task in TASKS.md, and delete it when that task is done.
 */
const KNOWN: { page: RegExp; problem: RegExp; why: string }[] = [];
const known = (url: string, problem: string) => KNOWN.some(k => k.page.test(url.split('?')[0]) && k.problem.test(problem));
const MAX_PAGES = 90;

async function signIn(page: Page, email: string): Promise<void> {
  await page.goto('/login');
  await page.locator('#email').fill(email);
  await page.locator('#password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Se connecter' }).click();
  // A refusal shows a message on the page: fail at once with it, instead of waiting for the time limit.
  const refused = page.locator('hydra-error [role=alert]');
  await expect(async () => {
    expect(await refused.isVisible() ? `${email}: ${await refused.innerText()}` : '').toBe('');
    expect(new URL(page.url()).pathname).not.toMatch(/^\/login/);
  }).toPass({ timeout: 30_000 });
  await page.waitForLoadState('networkidle');
}

/** The places of the side menu, then the tabs (and « Plus ») of each place. */
async function menuPages(page: Page): Promise<string[]> {
  const hrefs = async (css: string) => (await page.locator(css).evaluateAll(
    links => links.map(a => a.getAttribute('href') ?? ''))).filter(h => h.startsWith('/'));
  const found = new Set<string>(['/']);
  for (const place of await hrefs('app-side-nav a.place')) {
    found.add(place);
    await page.goto(place);
    await page.waitForLoadState('networkidle');
    (await hrefs('hydra-tabs a')).forEach(h => found.add(h));
  }
  return [...found].slice(0, MAX_PAGES);
}

/** T204: buttons and links that a finger cannot reach: once scrolled to, something else lies on their middle. */
const hiddenButtons = (page: Page) => page.evaluate(() => {
  const found: string[] = [], seen = (e: Element) => { const r = e.getBoundingClientRect(); return r.width > 4 && r.height > 4 && e.checkVisibility({ visibilityProperty: true }); };   // false inside a closed <details>
  for (const e of Array.from(document.querySelectorAll<HTMLElement>('main button, main a[href]')).filter(seen).slice(0, 150)) {
    e.scrollIntoView({ block: 'center', inline: 'center' });
    const r = e.getClientRects()[0], x = r.left + r.width / 2, y = r.top + r.height / 2, top = document.elementFromPoint(x, y);
    if (top && !e.contains(top) && !top.contains(e)) found.push((e.innerText || e.getAttribute('aria-label') || e.className).trim().replace(/\s+/g, ' ').slice(0, 40));
  }
  window.scrollTo(0, 0);
  return found;
});

/** T204: on a computer the last column of a table is seen without pushing it: that is where the amount left to pay is. */
const cutTables = (page: Page) => page.evaluate(() => Array.from(document.querySelectorAll('main table')).map(t => {
  for (let e = t.parentElement; e && e.tagName !== 'MAIN'; e = e.parentElement) if (/auto|scroll|hidden/.test(getComputedStyle(e).overflowX)) return e.scrollWidth - e.clientWidth;
  return 0;
}).filter(px => px > 1));

const slug = (url: string) => url.replace(/^\//, '').replace(/[^a-z0-9]+/gi, '-').replace(/^-|-$/g, '') || 'accueil';

for (const person of PEOPLE) {
  test(person.who, async ({ page }) => {
    test.skip(!PASSWORD, 'HYDRA_DEMO_PASSWORD is not set');
    const problems: string[] = [];
    let here = '';
    let signedIn = false;
    const note = (url: string, problem: string) => {
      if (signedIn && !known(url, problem)) problems.push(`${here}: ${problem}`);
    };
    let url = '';
    page.on('pageerror', e => note(url, `erreur du navigateur: ${e.message}`));
    page.on('console', m => { if (m.type() === 'error') note(url, `console: ${m.text().slice(0, 200)}`); });
    page.on('response', r => {
      const path = new URL(r.url()).pathname;
      if (path.startsWith('/api/') && (r.status() >= 500 || r.status() === 403)) note(url, `${r.status()} ${path}`);
    });

    await page.setViewportSize(SIZES[0]);
    await signIn(page, person.email);
    signedIn = true;
    const urls = await menuPages(page);
    expect(urls.length, 'the menu has pages').toBeGreaterThan(1);

    for (const size of SIZES) {
      await page.setViewportSize(size);
      for (const [i, next] of urls.entries()) {
        url = next;
        here = `${size.name} ${url}`;
        await page.goto(url);
        await page.waitForLoadState('networkidle');
        if (!(await page.locator('h1').first().isVisible())) note(url, 'pas de titre');
        const alerts = await page.locator('hydra-error [role=alert]').allInnerTexts();
        alerts.forEach(t => note(url, `message d'erreur: ${t.trim().replace(/\s+/g, ' ')}`));
        const wide = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
        if (wide > 1) note(url, `${wide} px dépassent à droite`);
        (await hiddenButtons(page)).forEach(b => note(url, `bouton caché: ${b}`));
        if (size.name === 'ordinateur') (await cutTables(page)).forEach(px => note(url, `tableau coupé: ${px} px`));
        await page.screenshot({
          path: `e2e-results/screens/${person.who}/${size.name}/${String(i + 1).padStart(2, '0')}-${slug(url)}.png`,
          fullPage: true,
        });
      }
    }
    expect(problems, `${urls.length} pages: ${urls.join(' ')}`).toEqual([]);
  });
}
