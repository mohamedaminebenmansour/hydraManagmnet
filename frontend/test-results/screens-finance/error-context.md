# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: screens.spec.ts >> finance
- Location: e2e/screens.spec.ts:89:3

# Error details

```
Error: 42 pages: / /mes-actions /tableau-de-bord /processus /projects /a-ecouter /besoins /terrain?status=PENDING /tickets /fiches /engins /couts /heures /marches /courriers /a-reclamer /stock/commandes /stock/factures?status=DRAFT /sous-traitants /stock/rapprochement /stock/a-valoriser /stock/devis /stock/a-comparer /tresorerie/a-payer /tresorerie/caisses /tresorerie/a-expliquer /tresorerie/bons /tresorerie/ou-va-argent /tresorerie/etat-comptes /tresorerie/prevision /controle /deux-preuves /tresorerie/comptages /tresorerie/releves /tresorerie/avances /tresorerie/ecarts /tresorerie/finance /tresorerie/retenues /tresorerie/parties /tresorerie /tresorerie/a-payer/on-nous-doit /tresorerie/a-payer/sans-facture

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
- generic [ref=f88e3]:
  - link "Aller au contenu" [ref=f88e4] [cursor=pointer]:
    - /url: "#contenu"
  - generic [ref=f88e5]:
    - generic [ref=f88e6]:
      - banner [ref=f88e7]:
        - button "Aller à…" [ref=f88e9] [cursor=pointer]:
          - generic [aria-hidden] [ref=f88e11]: 
        - 'link "Mes actions : 5 à faire" [ref=f88e13] [cursor=pointer]':
          - /url: mes-actions
          - generic [aria-hidden] [ref=f88e15]: 
          - generic [ref=f88e16]: 5 à faire
        - text: 
        - group [ref=f88e18]:
          - 'generic "Mon compte : Finance Démo" [ref=f88e19] [cursor=pointer]':
            - generic [aria-hidden] [ref=f88e20]: FD
          - text:    
      - main [ref=f88e21]:
        - navigation "Pages de Argent" [ref=f88e23]:
          - generic [ref=f88e24]:
            - link "À payer" [ref=f88e25] [cursor=pointer]:
              - /url: tresorerie/a-payer
            - link "Caisses" [ref=f88e26] [cursor=pointer]:
              - /url: tresorerie/caisses
            - link "Banque" [ref=f88e27] [cursor=pointer]:
              - /url: tresorerie/a-expliquer
            - link "Bons pour paiement" [ref=f88e28] [cursor=pointer]:
              - /url: tresorerie/bons
            - link "Où va l'argent" [ref=f88e29] [cursor=pointer]:
              - /url: tresorerie/ou-va-argent
          - group [ref=f88e30]:
            - generic "Plus" [ref=f88e31] [cursor=pointer]:
              - text: Plus
              - generic [aria-hidden] [ref=f88e33]: 
        - generic "Payé sans facture" [ref=f88e35]:
          - generic [ref=f88e37]:
            - heading "Payé sans facture" [level=1] [ref=f88e38]
            - paragraph [ref=f88e39]: Paiements à des fournisseurs dont la facture manque encore. Touchez une ligne pour lier la facture reçue.
          - generic [ref=f88e40]:
            - navigation "À payer" [ref=f88e43]:
              - generic [ref=f88e44]:
                - link "On doit" [ref=f88e45] [cursor=pointer]:
                  - /url: tresorerie/a-payer
                - link "On nous doit" [ref=f88e46] [cursor=pointer]:
                  - /url: tresorerie/a-payer/on-nous-doit
                - link "Payé sans facture" [ref=f88e47] [cursor=pointer]:
                  - /url: tresorerie/a-payer/sans-facture
            - search [ref=f88e49]:
              - generic [ref=f88e50]:
                - generic [ref=f88e51]:
                  - generic [aria-hidden] [ref=f88e53]: 
                  - searchbox "Rechercher" [ref=f88e54]
                - button "Filtres" [ref=f88e55] [cursor=pointer]:
                  - generic [aria-hidden] [ref=f88e57]: 
                  - text: Filtres
                - generic [ref=f88e58]:
                  - generic [ref=f88e59]:
                    - strong [ref=f88e60]: "1"
                    - text: ligne
                  - text: 
            - paragraph [ref=f88e61]:
              - text: "Sans facture, lignes filtrées :"
              - strong [ref=f88e62]: 450,000 TND
            - generic [ref=f88e63]:
              - table [ref=f88e65]:
                - rowgroup [ref=f88e66]:
                  - row [ref=f88e67] [cursor=pointer]:
                    - cell "19/12/2026" [ref=f88e68]
                    - cell "Station Carburant Démo" [ref=f88e69]
                    - cell "Démo — Périmètre irrigué" [ref=f88e71]
                    - text: Payé depuis Montant payé
                    - cell "Sans facture 450,000" [ref=f88e73]
                    - text: Motif
                    - cell [ref=f88e74]:
                      - generic [ref=f88e75]:
                        - generic [aria-hidden] [ref=f88e76]: 
                        - text: Payé
                    - cell [ref=f88e77]:
                      - button "Tout voir" [ref=f88e78]
              - navigation "Pages" [ref=f88e79]:
                - generic [ref=f88e80]: Lignes 1–1 sur 1
                - button "Précédent" [disabled] [ref=f88e81]:
                  - generic [aria-hidden] [ref=f88e82]: 
                - generic [ref=f88e84]: Page 1 / 1
                - button "Suivant" [disabled] [ref=f88e85]:
                  - generic [aria-hidden] [ref=f88e86]: 
        - button "Un souci sur cette page ?" [ref=f88e88] [cursor=pointer]:
          - generic [aria-hidden] [ref=f88e90]: 
          - text: Un souci sur cette page ?
    - navigation "Menu du téléphone" [ref=f88e92]:
      - link "Accueil" [ref=f88e93] [cursor=pointer]:
        - /url: ""
        - generic [aria-hidden] [ref=f88e95]: 
        - text: Accueil
      - link "Chantiers" [ref=f88e96] [cursor=pointer]:
        - /url: projects
        - generic [aria-hidden] [ref=f88e98]: 
        - text: Chantiers
      - link "Achats" [ref=f88e99] [cursor=pointer]:
        - /url: stock/commandes
        - generic [aria-hidden] [ref=f88e101]: 
        - text: Achats
      - link "Argent" [ref=f88e102] [cursor=pointer]:
        - /url: tresorerie/a-payer
        - generic [aria-hidden] [ref=f88e104]: 
        - text: Argent
      - button "Menu" [ref=f88e105] [cursor=pointer]:
        - generic [aria-hidden] [ref=f88e107]: 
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
      |                                                                 ^ Error: 42 pages: / /mes-actions /tableau-de-bord /processus /projects /a-ecouter /besoins /terrain?status=PENDING /tickets /fiches /engins /couts /heures /marches /courriers /a-reclamer /stock/commandes /stock/factures?status=DRAFT /sous-traitants /stock/rapprochement /stock/a-valoriser /stock/devis /stock/a-comparer /tresorerie/a-payer /tresorerie/caisses /tresorerie/a-expliquer /tresorerie/bons /tresorerie/ou-va-argent /tresorerie/etat-comptes /tresorerie/prevision /controle /deux-preuves /tresorerie/comptages /tresorerie/releves /tresorerie/avances /tresorerie/ecarts /tresorerie/finance /tresorerie/retenues /tresorerie/parties /tresorerie /tresorerie/a-payer/on-nous-doit /tresorerie/a-payer/sans-facture
  132 |   });
  133 | }
  134 | 
```