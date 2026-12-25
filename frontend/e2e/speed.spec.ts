import { expect, Page, test } from '@playwright/test';

/**
 * T187 (docs/modules/platform/vitesse.md): the sign-in and the home page on a cheap phone: slow 4G (1,6 Mbit/s, 150 ms), a processor 4 times slower than
 * this computer, nothing kept from a visit before. A limit here goes down when the page gets faster, never up.
 */
const EMAIL = process.env['HYDRA_SPEED_EMAIL'] ?? 'chef.demo@demo.hydra.tn';
const PASSWORD = process.env['HYDRA_DEMO_PASSWORD'] ?? '';
const LIMIT = { signIn: 3_000, home: 3_000 };

async function cheapPhone(page: Page): Promise<void> {
  const cdp = await page.context().newCDPSession(page);
  await cdp.send('Network.enable');
  await cdp.send('Network.setCacheDisabled', { cacheDisabled: true });
  await cdp.send('Network.emulateNetworkConditions', { offline: false, latency: 150, downloadThroughput: 1.6e6 / 8, uploadThroughput: 750e3 / 8 });
  await cdp.send('Emulation.setCPUThrottlingRate', { rate: 4 });
}

test.use({ viewport: { width: 390, height: 844 } });

test('the sign-in and the home page open in 3 seconds on a cheap phone', async ({ page, browser }) => {
  await page.goto('/login');
  await page.locator('#email').fill(EMAIL);
  await page.locator('#password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await expect(page).not.toHaveURL(/login/);
  const session = await page.context().storageState();

  const times = async (path: string, ready: string, state?: typeof session) => {
    const all: number[] = [];
    for (let i = 0; i < 3; i++) {
      const context = await browser.newContext({ viewport: { width: 390, height: 844 }, storageState: state, serviceWorkers: 'block' });
      const phone = await context.newPage();
      await cheapPhone(phone);
      const start = Date.now();
      await phone.goto(path, { waitUntil: 'commit' });
      await phone.locator(ready).first().waitFor();
      all.push(Date.now() - start);
      await context.close();
    }
    return all.sort((a, b) => a - b)[1];
  };
  const signIn = await times('/login', '#email'), home = await times('/', 'main a[href], main button', session);
  console.log(`sign-in ${signIn} ms, home ${home} ms`);
  expect.soft(signIn).toBeLessThan(LIMIT.signIn);
  expect.soft(home).toBeLessThan(LIMIT.home);
});
