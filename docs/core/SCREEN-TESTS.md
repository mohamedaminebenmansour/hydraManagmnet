# Screen tests (Playwright)

A robot opens every page of the menu, as several people, on a computer (1280 × 900) and on a phone (375 × 812),
against the **real server** and a real PostgreSQL with the invented « HYDRA Démo » company (`docs/DEMO.md`),
with its invented money (`HYDRA_DEMO_MONEY=true`, T33): the money pages are photographed full.
GitHub runs it on every pull request that can change a page (`docs/core/CHECKS.md`): job `screens` in `.github/workflows/ci.yml`.

## What a page must do to pass
- show a title (`h1`);
- show no error message (`hydra-error`);
- make no server call that fails (500 and more) or is refused (403): a page in a person's menu must work for that person;
- write no error in the browser console;
- not be wider than the phone;
- have no button hidden under something else once scrolled to, on both sizes (T204);
- show the last column of each table on a computer without pushing it (T204).

All problems of all pages are listed together at the end, with the page and the size.

`KNOWN` at the top of `screens.spec.ts` lists problems already known, each with the task that fixes it. It is empty since T34: any problem fails the pull request. Add a line only together with a task in `TASKS.md`.
When one is fixed, delete its line.

## The pictures
Each page is photographed in `frontend/e2e-results/screens/<person>/<ordinateur|telephone>/`.
On GitHub: open the run of the pull request, then « Artifacts », `ecrans` (kept 14 days), with the server log.

## Files
- `frontend/e2e/screens.spec.ts`: the people, the sizes, the checks. The pages are **read from the menu**: a new page
  in a manifest is tested without changing this file.
- `frontend/playwright.config.ts`: settings.
- The people: `backend/.../config/demo/DemoScenarioRunner.java` (profile `demo`). Their password is made for each run.

## Add a person
Add a line to `PEOPLE` with an e-mail of the demo cast. Choose people with different menus.
Since T205 the robot plays the real roles too (`DemoRolesScenario`, with `HYDRA_DEMO_MONEY=true`): chef d'équipe, chef de chantier, magasinier, mécanicien, métreur, acheteur, finance, direction, comptable externe. `chef.demo` is a conducteur and `finance.demo` a chef de projet.

## Run it on a PC (Docker Desktop)
1. A database: `docker run -d --name hydra-screens-pg -e POSTGRES_PASSWORD=hydra -e POSTGRES_DB=hydra_screens -p 55432:5432 postgres:16`
2. Build the server. On the owner's PC the antivirus checks web traffic and Java does not trust it, so Maven builds inside Docker:
   `docker run --rm -v "<path to backend>:/src" -v hydra-m2:/root/.m2 -w /src maven:3.9-eclipse-temurin-21 mvn -q -B -DskipTests package`
3. Start it: `java -jar target/hydra-0.0.1-SNAPSHOT.jar` with `DB_URL=jdbc:postgresql://127.0.0.1:55432/hydra_screens`,
   `DB_USER=postgres`, `DB_PASSWORD=hydra`, `OWNER_EMAIL`, `OWNER_PASSWORD`, `HYDRA_DEMO_PASSWORD`,
   `SPRING_PROFILES_ACTIVE=demo`, `HYDRA_DEMO_MONEY=true`, `HYDRA_COOKIE_SECURE=false`, `HYDRA_ALLOWED_ORIGINS=http://localhost:3000`.
   Without the last one the server refuses the sign-in (« Invalid CORS request »).
4. The front: `cd frontend`, `npm run build`, `node serve-dist.mjs` (port 3000).
5. The robot: `HYDRA_DEMO_PASSWORD=<same>` and `PW_CHANNEL=msedge` (the Edge already installed, nothing to download), then `npx playwright test`.

Passwords are made for the run and kept out of the repository and the chat.

## The robot that types (T340)
`frontend/e2e/stories/340-every-form.mjs` opens every form of the menu as the gérant of an invented company, fills each empty box, saves, and says for each form:
`SAVED`; `ASKED` (not saved, the screen says what is missing); `FAULT` (an error, a refusal nobody sees, a button that does nothing and says nothing). It ends with 1 on a `FAULT`.
Played by hand before a release, on an empty database (settings of the stories: top of `lib.mjs`); `ONLY=/users,/tickets` plays some pages. A new form of the menu is played without changing the file.
Since T359 it also plays, on every tab, what opens from a contract, a market and an order (`ONLY=records`, or `ONLY=records/marches`), and each import of an Excel file with a good file and a damaged one (`ONLY=imports`).
`GONE` means that a form saved before took the button away. The whole menu takes about ten minutes: parts can run side by side, each one makes its own company.
Not played: the import « Contrôle » to its end (it needs the private file of names), the questions asked for one line of a table, and an order already delivered or invoiced.

## The robot that plays the chain (T367)
`frontend/e2e/stories/367-the-chain.mjs`: the photo of the chef de chantier, the check, the attachement, the payment, the décompte. In between, what really happens: 40 m said twice, a hole of 20 m, a correction after the signature, money given back.

`frontend/e2e/stories/371-site-mode.mjs` (T369 to T375): what the phone of the chantier sends (rock, « Il me faut », « J'ai pris », « C'est arrivé », « Fin de journée ») and what the office then sees, at 390 and 1440 px. Played by hand.
The right figures are calculated in the file, never read in HYDRA. Then it reads eleven places (the line, the contract, the proofs, « Quantités », the article, the market, the chantier, the payment, the paper to sign, and six pages as a person sees them): one different quantity or amount and it ends with 1.
**It runs on GitHub in the job `screens`**, so before each merge and each release; by hand it takes less than a minute (settings: top of `lib.mjs`, `SHOTS=no` without pictures). A new page that shows a quantity or an amount of the chain gets one line in part 6.

## Not covered yet
- Clicks inside a page on GitHub: only the opening of each page is checked there, and the chain of the metres.
- The GitHub pictures do not include the Playwright trace: it records typed values.
- On GitHub the server of this job runs as `postgres`. With the limited user `hydra_app`, as on a real server: « All the stories » below.

## All the stories, as on a real server (T423)
`frontend/e2e/stories/run-all.sh` starts HYDRA with `stack.sh`: one user of PostgreSQL owns the tables and runs the migrations, and the server itself signs in as `hydra_app`, with row security. The tests run as the owner of the tables and hide a missing right (T419): this does not.
It plays the stories in lanes, side by side, writes one line for each (`green`, `RED`, or `not played` with the reason) in `$OUT/result.txt`, and ends with 1 when one is red. `run-all.sh one` plays one lane; `stack.sh start 1` leaves a server for one story by hand.
On a busy computer a story can be red only because it is slow: play it alone before you look for a fault.
