# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: screens.spec.ts >> comptable
- Location: e2e/screens.spec.ts:89:3

# Error details

```
Error: 32 pages: / /mes-actions /tableau-de-bord /processus /projects /tickets /couts /marches /a-reclamer /stock/commandes /stock/factures /sous-traitants /stock/rapprochement /stock/a-valoriser /stock/devis /stock/a-comparer /tresorerie/caisses /tresorerie/bons /tresorerie/ou-va-argent /tresorerie/etat-comptes /tresorerie/prevision /controle /deux-preuves /a-regarder /tresorerie/comptages /tresorerie/releves /tresorerie/avances /tresorerie/ecarts /tresorerie/finance /tresorerie/retenues /tresorerie/parties /tresorerie

expect(received).toEqual(expected) // deep equality

- Expected  - 1
+ Received  + 3

- Array []
+ Array [
+   "telephone /controle: bouton caché: Un souci sur cette page ?",
+ ]
```

# Page snapshot

```yaml
- generic [ref=f68e3]:
  - link "Aller au contenu" [ref=f68e4] [cursor=pointer]:
    - /url: "#contenu"
  - generic [ref=f68e5]:
    - generic [ref=f68e6]:
      - banner [ref=f68e7]:
        - button "Aller à…" [ref=f68e9] [cursor=pointer]:
          - generic [aria-hidden] [ref=f68e11]: 
        - 'link "Mes actions : aucune en attente" [ref=f68e13] [cursor=pointer]':
          - /url: mes-actions
          - generic [aria-hidden] [ref=f68e15]: 
          - generic [ref=f68e16]: Mes actions
        - group [ref=f68e18]:
          - 'generic "Mon compte : Comptable externe Démo" [ref=f68e19] [cursor=pointer]':
            - generic [aria-hidden] [ref=f68e20]: CD
          - text:     
      - main [ref=f68e21]:
        - navigation "Pages de Argent" [ref=f68e23]:
          - generic [ref=f68e24]:
            - link "Caisses" [ref=f68e25] [cursor=pointer]:
              - /url: tresorerie/caisses
            - link "Bons pour paiement" [ref=f68e26] [cursor=pointer]:
              - /url: tresorerie/bons
            - link "Où va l'argent" [ref=f68e27] [cursor=pointer]:
              - /url: tresorerie/ou-va-argent
          - group [ref=f68e28]:
            - generic "Plus" [ref=f68e29] [cursor=pointer]:
              - text: Plus
              - generic [aria-hidden] [ref=f68e31]: 
        - generic [ref=f68e33]:
          - generic [ref=f68e34]:
            - heading "Vue d'ensemble" [level=1] [ref=f68e35]
            - paragraph [ref=f68e36]: Caisses, paiements et tiers, en un coup d'œil.
          - generic [ref=f68e37]:
            - generic [ref=f68e38]:
              - generic [ref=f68e39]: "4"
              - generic [ref=f68e40]:
                - generic [ref=f68e41]: 
                - text: Caisses et comptes
            - generic [ref=f68e42]:
              - generic [ref=f68e43]: 145 500,500 TND
              - generic [ref=f68e44]:
                - generic [ref=f68e45]: 
                - text: Total
            - generic [ref=f68e46]:
              - generic [ref=f68e47]: "5"
              - generic [ref=f68e48]:
                - generic [ref=f68e49]: 
                - text: Tiers
          - generic [ref=f68e50]:
            - link " Où va l'argent Du total jusqu'au paiement, par chantier, tiers, compte ou mois " [ref=f68e51] [cursor=pointer]:
              - /url: tresorerie/ou-va-argent
              - generic [ref=f68e52]:
                - generic [ref=f68e53]: 
                - generic [ref=f68e55]:
                  - generic [ref=f68e56]: Où va l'argent
                  - generic [ref=f68e57]: Du total jusqu'au paiement, par chantier, tiers, compte ou mois
                - generic [ref=f68e58]: 
            - link " État des comptes Ce qui ne va pas, et la dernière preuve de chaque compte " [ref=f68e59] [cursor=pointer]:
              - /url: tresorerie/etat-comptes
              - generic [ref=f68e60]:
                - generic [ref=f68e61]: 
                - generic [ref=f68e63]:
                  - generic [ref=f68e64]: État des comptes
                  - generic [ref=f68e65]: Ce qui ne va pas, et la dernière preuve de chaque compte
                - generic [ref=f68e66]: 
            - link " Caisses Caisse centrale + caisses chantier avec soldes " [ref=f68e67] [cursor=pointer]:
              - /url: tresorerie/caisses
              - generic [ref=f68e68]:
                - generic [ref=f68e69]: 
                - generic [ref=f68e71]:
                  - generic [ref=f68e72]: Caisses
                  - generic [ref=f68e73]: Caisse centrale + caisses chantier avec soldes
                - generic [ref=f68e74]: 
            - link " Tiers Sous-traitants, fournisseurs et leurs paiements " [ref=f68e75] [cursor=pointer]:
              - /url: tresorerie/parties
              - generic [ref=f68e76]:
                - generic [ref=f68e77]: 
                - generic [ref=f68e79]:
                  - generic [ref=f68e80]: Tiers
                  - generic [ref=f68e81]: Sous-traitants, fournisseurs et leurs paiements
                - generic [ref=f68e82]: 
          - generic [ref=f68e83]:
            - generic [ref=f68e84]:
              - heading " Mes caisses" [level=2] [ref=f68e85]:
                - generic [ref=f68e86]: 
                - text: Mes caisses
              - link "Voir tout " [ref=f68e87] [cursor=pointer]:
                - /url: tresorerie/caisses
                - text: Voir tout
                - generic [ref=f68e88]: 
            - generic [ref=f68e89]:
              - link " Caisse centrale 0,000 TND" [ref=f68e90] [cursor=pointer]:
                - /url: tresorerie/caisses/bb5f40e9-eb16-4b33-ab12-cc561c8a7919
                - generic [ref=f68e91]: 
                - generic [ref=f68e92]:
                  - generic [ref=f68e93]: Caisse centrale
                  - generic [ref=f68e94]: 0,000 TND
              - link " Compte courant Banque Démo 130 950,500 TND" [ref=f68e95] [cursor=pointer]:
                - /url: tresorerie/caisses/cb5d7a08-9bfb-4975-8a99-8fcccfd0ab62
                - generic [ref=f68e96]: 
                - generic [ref=f68e97]:
                  - generic [ref=f68e98]: Compte courant Banque Démo
                  - generic [ref=f68e99]: 130 950,500 TND
              - link " Compte travaux Banque Exemple 12 000,000 TND" [ref=f68e100] [cursor=pointer]:
                - /url: tresorerie/caisses/1f1fccbb-21eb-49af-8e1c-354a25a78e37
                - generic [ref=f68e101]: 
                - generic [ref=f68e102]:
                  - generic [ref=f68e103]: Compte travaux Banque Exemple
                  - generic [ref=f68e104]: 12 000,000 TND
        - button "Un souci sur cette page ?" [ref=f68e105] [cursor=pointer]:
          - generic [aria-hidden] [ref=f68e107]: 
          - text: Un souci sur cette page ?
    - navigation "Menu du téléphone" [ref=f68e109]:
      - link "Accueil" [ref=f68e110] [cursor=pointer]:
        - /url: ""
        - generic [aria-hidden] [ref=f68e112]: 
        - text: Accueil
      - link "Chantiers" [ref=f68e113] [cursor=pointer]:
        - /url: projects
        - generic [aria-hidden] [ref=f68e115]: 
        - text: Chantiers
      - link "Achats" [ref=f68e116] [cursor=pointer]:
        - /url: stock/commandes
        - generic [aria-hidden] [ref=f68e118]: 
        - text: Achats
      - link "Argent" [ref=f68e119] [cursor=pointer]:
        - /url: tresorerie/caisses
        - generic [aria-hidden] [ref=f68e121]: 
        - text: Argent
      - button "Menu" [ref=f68e122] [cursor=pointer]:
        - generic [aria-hidden] [ref=f68e124]: 
        - text: Menu
```

# Test source

```ts
  31  | 
  32  | /**
  33  |  * Problems already known, each with the task that fixes it and its reason; any other problem fails.
  34  |  * Empty since T34. Add a line only with a task in TASKS.md, and delete it when that task is done.
  35  |  */
  36  | const KNOWN: { page: RegExp; problem: RegExp; why: string }[] = [];
  37  | const known = (url: string, problem: string) => KNOWN.some(k => k.page.test(url.split('?')[0]) && k.problem.test(problem));
  38  | const MAX_PAGES = 60;
  39  | 
  40  | async function signIn(page: Page, email: string): Promise<void> {
  41  |   await page.goto('/login');
  42  |   await page.locator('#email').fill(email);
  43  |   await page.locator('#password').fill(PASSWORD);
  44  |   await page.getByRole('button', { name: 'Se connecter' }).click();
  45  |   // A refusal shows a message on the page: fail at once with it, instead of waiting for the time limit.
  46  |   const refused = page.locator('hydra-error [role=alert]');
  47  |   await expect(async () => {
  48  |     expect(await refused.isVisible() ? `${email}: ${await refused.innerText()}` : '').toBe('');
  49  |     expect(new URL(page.url()).pathname).not.toMatch(/^\/login/);
  50  |   }).toPass({ timeout: 30_000 });
  51  |   await page.waitForLoadState('networkidle');
  52  | }
  53  | 
  54  | /** The places of the side menu, then the tabs (and « Plus ») of each place. */
  55  | async function menuPages(page: Page): Promise<string[]> {
  56  |   const hrefs = async (css: string) => (await page.locator(css).evaluateAll(
  57  |     links => links.map(a => a.getAttribute('href') ?? ''))).filter(h => h.startsWith('/'));
  58  |   const found = new Set<string>(['/']);
  59  |   for (const place of await hrefs('app-side-nav a.place')) {
  60  |     found.add(place);
  61  |     await page.goto(place);
  62  |     await page.waitForLoadState('networkidle');
  63  |     (await hrefs('hydra-tabs a')).forEach(h => found.add(h));
  64  |   }
  65  |   return [...found].slice(0, MAX_PAGES);
  66  | }
  67  | 
  68  | /** T204: buttons and links that a finger cannot reach: once scrolled to, something else lies on their middle. */
  69  | const hiddenButtons = (page: Page) => page.evaluate(() => {
  70  |   const found: string[] = [], seen = (e: Element) => { const r = e.getBoundingClientRect(); return r.width > 4 && r.height > 4 && e.checkVisibility({ visibilityProperty: true }); };   // false inside a closed <details>
  71  |   for (const e of Array.from(document.querySelectorAll<HTMLElement>('main button, main a[href]')).filter(seen).slice(0, 150)) {
  72  |     e.scrollIntoView({ block: 'center', inline: 'center' });
  73  |     const r = e.getClientRects()[0], x = r.left + r.width / 2, y = r.top + r.height / 2, top = document.elementFromPoint(x, y);
  74  |     if (top && !e.contains(top) && !top.contains(e)) found.push((e.innerText || e.getAttribute('aria-label') || e.className).trim().replace(/\s+/g, ' ').slice(0, 40));
  75  |   }
  76  |   window.scrollTo(0, 0);
  77  |   return found;
  78  | });
  79  | 
  80  | /** T204: on a computer the last column of a table is seen without pushing it: that is where the amount left to pay is. */
  81  | const cutTables = (page: Page) => page.evaluate(() => Array.from(document.querySelectorAll('main table')).map(t => {
  82  |   for (let e = t.parentElement; e && e.tagName !== 'MAIN'; e = e.parentElement) if (/auto|scroll|hidden/.test(getComputedStyle(e).overflowX)) return e.scrollWidth - e.clientWidth;
  83  |   return 0;
  84  | }).filter(px => px > 1));
  85  | 
  86  | const slug = (url: string) => url.replace(/^\//, '').replace(/[^a-z0-9]+/gi, '-').replace(/^-|-$/g, '') || 'accueil';
  87  | 
  88  | for (const person of PEOPLE) {
  89  |   test(person.who, async ({ page }) => {
  90  |     test.skip(!PASSWORD, 'HYDRA_DEMO_PASSWORD is not set');
  91  |     const problems: string[] = [];
  92  |     let here = '';
  93  |     let signedIn = false;
  94  |     const note = (url: string, problem: string) => {
  95  |       if (signedIn && !known(url, problem)) problems.push(`${here}: ${problem}`);
  96  |     };
  97  |     let url = '';
  98  |     page.on('pageerror', e => note(url, `erreur du navigateur: ${e.message}`));
  99  |     page.on('console', m => { if (m.type() === 'error') note(url, `console: ${m.text().slice(0, 200)}`); });
  100 |     page.on('response', r => {
  101 |       const path = new URL(r.url()).pathname;
  102 |       if (path.startsWith('/api/') && (r.status() >= 500 || r.status() === 403)) note(url, `${r.status()} ${path}`);
  103 |     });
  104 | 
  105 |     await page.setViewportSize(SIZES[0]);
  106 |     await signIn(page, person.email);
  107 |     signedIn = true;
  108 |     const urls = await menuPages(page);
  109 |     expect(urls.length, 'the menu has pages').toBeGreaterThan(1);
  110 | 
  111 |     for (const size of SIZES) {
  112 |       await page.setViewportSize(size);
  113 |       for (const [i, next] of urls.entries()) {
  114 |         url = next;
  115 |         here = `${size.name} ${url}`;
  116 |         await page.goto(url);
  117 |         await page.waitForLoadState('networkidle');
  118 |         if (!(await page.locator('h1').first().isVisible())) note(url, 'pas de titre');
  119 |         const alerts = await page.locator('hydra-error [role=alert]').allInnerTexts();
  120 |         alerts.forEach(t => note(url, `message d'erreur: ${t.trim().replace(/\s+/g, ' ')}`));
  121 |         const wide = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  122 |         if (wide > 1) note(url, `${wide} px dépassent à droite`);
  123 |         (await hiddenButtons(page)).forEach(b => note(url, `bouton caché: ${b}`));
  124 |         if (size.name === 'ordinateur') (await cutTables(page)).forEach(px => note(url, `tableau coupé: ${px} px`));
  125 |         await page.screenshot({
  126 |           path: `e2e-results/screens/${person.who}/${size.name}/${String(i + 1).padStart(2, '0')}-${slug(url)}.png`,
  127 |           fullPage: true,
  128 |         });
  129 |       }
  130 |     }
> 131 |     expect(problems, `${urls.length} pages: ${urls.join(' ')}`).toEqual([]);
      |                                                                 ^ Error: 32 pages: / /mes-actions /tableau-de-bord /processus /projects /tickets /couts /marches /a-reclamer /stock/commandes /stock/factures /sous-traitants /stock/rapprochement /stock/a-valoriser /stock/devis /stock/a-comparer /tresorerie/caisses /tresorerie/bons /tresorerie/ou-va-argent /tresorerie/etat-comptes /tresorerie/prevision /controle /deux-preuves /a-regarder /tresorerie/comptages /tresorerie/releves /tresorerie/avances /tresorerie/ecarts /tresorerie/finance /tresorerie/retenues /tresorerie/parties /tresorerie
  132 |   });
  133 | }
  134 | 
```