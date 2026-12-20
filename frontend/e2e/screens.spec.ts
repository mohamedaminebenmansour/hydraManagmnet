import { expect, Page, test } from '@playwright/test';

/**
 * Every page of the menu, for each person, on a computer and on a phone.
 * The people are the « HYDRA Démo » company (backend config/demo, profile `demo`); their password is HYDRA_DEMO_PASSWORD.
 * A page passes when it has a title, no error message, no failed server call, no browser error,
 * and nothing wider than the phone. Each page is photographed in e2e-results/screens/.
 */
const PEOPLE = [
  { who: 'gerant', email: 'gerant.demo@demo.hydra.tn' },
  { who: 'chef-de-projet', email: 'finance.demo@demo.hydra.tn' },
  { who: 'chef-de-chantier', email: 'chef.demo@demo.hydra.tn' },
];
const SIZES = [
  { name: 'ordinateur', width: 1280, height: 900 },
  { name: 'telephone', width: 375, height: 812 },
];
const PASSWORD = process.env['HYDRA_DEMO_PASSWORD'] ?? '';

/**
 * Problems already known, fixed by task T34 (TASKS.md). Each one is skipped here, with its reason; any other problem fails.
 * When T34 fixes one, delete its line: a known problem must not hide a new one.
 */
const KNOWN: { page: RegExp; problem: RegExp; why: string }[] = [
  { page: /^\/processus$/, problem: /templates\/admin|403 \(Forbidden\)|Impossible de charger les processus/,
    why: 'the page reads the admin list of models (/api/processes/templates/admin) also for people who may not manage them' },
  { page: /^\/(projects|tickets|controle|evenements)$/, problem: /^pas de titre$/,
    why: 'older pages: their title is not a heading h1 yet (hydra-page)' },
  { page: /^\/(entreprise|audit)$/, problem: /px dépassent à droite$/,
    why: 'a few pixels too wide on a phone' },
];
const known = (url: string, problem: string) => KNOWN.some(k => k.page.test(url.split('?')[0]) && k.problem.test(problem));
const MAX_PAGES = 60;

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
        await page.screenshot({
          path: `e2e-results/screens/${person.who}/${size.name}/${String(i + 1).padStart(2, '0')}-${slug(url)}.png`,
          fullPage: true,
        });
      }
    }
    expect(problems, `${urls.length} pages: ${urls.join(' ')}`).toEqual([]);
  });
}
