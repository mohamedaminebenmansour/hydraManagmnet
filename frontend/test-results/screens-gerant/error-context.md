# Instructions

- Following Playwright test failed.
- Explain why, be concise, respect Playwright best practices.
- Provide a snippet of code with the fix, if possible.

# Test info

- Name: screens.spec.ts >> gerant
- Location: e2e/screens.spec.ts:89:3

# Error details

```
Error: 60 pages: / /mes-actions /tableau-de-bord /qui-bloque /processus /projects /a-ecouter /besoins /terrain?status=PENDING /tickets /fiches /engins /couts /heures /essais-chantier /essais /arrets /marches /travaux-en-plus /courriers /a-reclamer /stock/commandes?status=CONFIRMED /stock/receptions /stock/factures?status=DRAFT /sous-traitants /stock/rapprochement /stock/a-valoriser /stock/devis /stock/a-comparer /stock /stock/stocks /stock/sorties /stock/mouvements /stock/chez-qui /stock/articles /stock/emplacements /tresorerie/a-payer /tresorerie/caisses /tresorerie/a-expliquer /tresorerie/bons /tresorerie/ou-va-argent /tresorerie/etat-comptes /tresorerie/prevision /clotures /controle /deux-preuves /a-regarder /tresorerie/comptages /tresorerie/releves /tresorerie/avances /tresorerie/ecarts /tresorerie/finance /tresorerie/retenues /tresorerie/parties /tresorerie /tresorerie/a-payer/on-nous-doit /tresorerie/a-payer/sans-facture /mise-en-route /essai /entreprise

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
- generic [ref=f126e3]:
  - link "Aller au contenu" [ref=f126e4] [cursor=pointer]:
    - /url: "#contenu"
  - generic [ref=f126e5]:
    - generic [ref=f126e6]:
      - banner [ref=f126e7]:
        - button "Aller à…" [ref=f126e9] [cursor=pointer]:
          - generic [aria-hidden] [ref=f126e11]: 
        - 'link "Mes actions : 8 à faire" [ref=f126e13] [cursor=pointer]':
          - /url: mes-actions
          - generic [aria-hidden] [ref=f126e15]: 
          - generic [ref=f126e16]: 8 à faire
        - text: 
        - group [ref=f126e18]:
          - 'generic "Mon compte : Gérant Démo" [ref=f126e19] [cursor=pointer]':
            - generic [aria-hidden] [ref=f126e20]: GD
          - text:    
      - main [ref=f126e21]:
        - alert [ref=f126e22]:
          - generic [aria-hidden] [ref=f126e24]: 
          - generic [ref=f126e25]: "Stockage temporaire : les fichiers seront perdus au prochain déploiement. Configurez un stockage S3 (par exemple Supabase Storage)."
        - navigation "Pages de Réglages" [ref=f126e27]:
          - generic [ref=f126e28]:
            - link "Mise en route" [ref=f126e29] [cursor=pointer]:
              - /url: mise-en-route
            - link "L'essai" [ref=f126e30] [cursor=pointer]:
              - /url: essai
            - link "Entreprise" [ref=f126e31] [cursor=pointer]:
              - /url: entreprise
            - link "Personnes" [ref=f126e32] [cursor=pointer]:
              - /url: users
          - group [ref=f126e33]:
            - generic "Plus" [ref=f126e34] [cursor=pointer]:
              - text: Plus
              - generic [aria-hidden] [ref=f126e36]: 
        - generic [ref=f126e38]:
          - generic [ref=f126e39]:
            - generic [ref=f126e40]:
              - heading " Entreprise" [level=1] [ref=f126e41]:
                - generic [ref=f126e42]: 
                - text: Entreprise
              - paragraph [ref=f126e43]: Les informations imprimées sur vos bons de commande, décomptes et factures.
            - button " Profil complet" [ref=f126e44] [cursor=pointer]:
              - generic [ref=f126e45]: 
              - text: Profil complet
          - generic [ref=f126e46]:
            - generic [ref=f126e47]: Votre logo
            - generic [ref=f126e49]:
              - generic [ref=f126e50]: HYDRA Démo SARL
              - generic [ref=f126e51]: SARL au capital de 50 000,000 TND
              - generic [ref=f126e52]: Zone industrielle, rue de l'exemple
              - generic [ref=f126e53]: 1000 Tunis
            - generic [ref=f126e54]:
              - generic [ref=f126e55]: "MF : 1234567/A/A/M/000"
              - generic [ref=f126e56]: "RNE : 1234567A"
              - generic [ref=f126e57]: +216 70 000 000
              - generic [ref=f126e58]: contact@demo.hydra.tn
            - generic [ref=f126e59]: "RIB : 99 001 0000000123456 46 — Banque Démo"
          - generic [ref=f126e60]:
            - button "Identité" [ref=f126e61] [cursor=pointer]
            - button "Adresse et contact" [ref=f126e62] [cursor=pointer]
            - button "Banque" [ref=f126e63] [cursor=pointer]
            - button "Logo" [ref=f126e64] [cursor=pointer]
            - button "Groupements" [ref=f126e65] [cursor=pointer]
            - button "Taux" [ref=f126e66] [cursor=pointer]
            - button "E-mails et notifications" [ref=f126e67] [cursor=pointer]
            - button "Contrôles" [ref=f126e68] [cursor=pointer]
            - button "Commandes" [ref=f126e69] [cursor=pointer]
            - button "Paiements" [ref=f126e70] [cursor=pointer]
            - button "Dossiers" [ref=f126e71] [cursor=pointer]
            - button "Connexion" [ref=f126e72] [cursor=pointer]
            - button "Mes données" [ref=f126e73] [cursor=pointer]
            - button "Support" [ref=f126e74] [cursor=pointer]
          - generic [ref=f126e75]:
            - generic [ref=f126e76]:
              - generic [ref=f126e77]:
                - generic [ref=f126e78]: Pays
                - generic [ref=f126e79] [cursor=pointer]:
                  - combobox "Tunisie" [ref=f126e80]
                  - button "dropdown trigger" [ref=f126e81]
              - generic [ref=f126e84]:
                - generic [ref=f126e85]: Raison sociale *
                - textbox [ref=f126e86]: HYDRA Démo SARL
              - generic [ref=f126e87]:
                - generic [ref=f126e88]: Nom commercial
                - textbox [ref=f126e89]
              - generic [ref=f126e90]:
                - generic [ref=f126e91]: Forme juridique
                - generic [ref=f126e92] [cursor=pointer]:
                  - combobox "SARL" [ref=f126e93]
                  - button "dropdown trigger" [ref=f126e96]
              - generic [ref=f126e99]:
                - generic [ref=f126e100]: Matricule fiscal
                - textbox "1234567/A/B/M/000" [ref=f126e101]: 1234567AAM000
                - generic [ref=f126e102]: "Format : 1234567/A/B/M/000"
              - generic [ref=f126e103]:
                - generic [ref=f126e104]: RNE
                - textbox [ref=f126e105]: 1234567A
              - generic [ref=f126e106]:
                - generic [ref=f126e107]: Capital (TND)
                - textbox [ref=f126e108]: "50000"
              - generic [ref=f126e109]:
                - generic [ref=f126e110]: Assujetti à la TVA
                - generic [ref=f126e111]:
                  - checkbox "Assujetti" [checked] [ref=f126e112]
                  - text: Assujetti
            - button " Enregistrer" [ref=f126e114] [cursor=pointer]:
              - generic [ref=f126e115]: 
              - generic [ref=f126e116]: Enregistrer
          - button "Historique Qui a changé quoi, et quand" [ref=f126e118] [cursor=pointer]:
            - generic [aria-hidden] [ref=f126e120]: 
            - generic [ref=f126e121]: Historique
            - generic [ref=f126e122]: Qui a changé quoi, et quand
            - generic [aria-hidden] [ref=f126e124]: 
        - button "Un souci sur cette page ?" [ref=f126e125] [cursor=pointer]:
          - generic [aria-hidden] [ref=f126e127]: 
          - text: Un souci sur cette page ?
    - navigation "Menu du téléphone" [ref=f126e129]:
      - link "Accueil" [ref=f126e130] [cursor=pointer]:
        - /url: ""
        - generic [aria-hidden] [ref=f126e132]: 
        - text: Accueil
      - link "Chantiers" [ref=f126e133] [cursor=pointer]:
        - /url: projects
        - generic [aria-hidden] [ref=f126e135]: 
        - text: Chantiers
      - link "Stock" [ref=f126e136] [cursor=pointer]:
        - /url: stock
        - generic [aria-hidden] [ref=f126e138]: 
        - text: Stock
      - link "Argent" [ref=f126e139] [cursor=pointer]:
        - /url: tresorerie/a-payer
        - generic [aria-hidden] [ref=f126e141]: 
        - text: Argent
      - button "Menu" [ref=f126e142] [cursor=pointer]:
        - generic [aria-hidden] [ref=f126e144]: 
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
      |                                                                 ^ Error: 60 pages: / /mes-actions /tableau-de-bord /qui-bloque /processus /projects /a-ecouter /besoins /terrain?status=PENDING /tickets /fiches /engins /couts /heures /essais-chantier /essais /arrets /marches /travaux-en-plus /courriers /a-reclamer /stock/commandes?status=CONFIRMED /stock/receptions /stock/factures?status=DRAFT /sous-traitants /stock/rapprochement /stock/a-valoriser /stock/devis /stock/a-comparer /stock /stock/stocks /stock/sorties /stock/mouvements /stock/chez-qui /stock/articles /stock/emplacements /tresorerie/a-payer /tresorerie/caisses /tresorerie/a-expliquer /tresorerie/bons /tresorerie/ou-va-argent /tresorerie/etat-comptes /tresorerie/prevision /clotures /controle /deux-preuves /a-regarder /tresorerie/comptages /tresorerie/releves /tresorerie/avances /tresorerie/ecarts /tresorerie/finance /tresorerie/retenues /tresorerie/parties /tresorerie /tresorerie/a-payer/on-nous-doit /tresorerie/a-payer/sans-facture /mise-en-route /essai /entreprise
  132 |   });
  133 | }
  134 | 
```