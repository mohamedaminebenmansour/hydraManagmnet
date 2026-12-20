# Screen tests (Playwright)

A robot opens every page of the menu, as several people, on a computer (1280 × 900) and on a phone (375 × 812),
against the **real server** and a real PostgreSQL with the invented « HYDRA Démo » company (`docs/DEMO.md`).
GitHub runs it on every pull request: job `screens` in `.github/workflows/ci.yml`.

## What a page must do to pass
- show a title (`h1`);
- show no error message (`hydra-error`);
- make no server call that fails (500 and more) or is refused (403): a page in a person's menu must work for that person;
- write no error in the browser console;
- not be wider than the phone.

All problems of all pages are listed together at the end, with the page and the size.

## The pictures
Each page is photographed in `frontend/e2e-results/screens/<person>/<ordinateur|telephone>/`.
On GitHub: open the run of the pull request, then « Artifacts », `ecrans` (kept 14 days). It also holds
the HTML report and the server log.

## Files
- `frontend/e2e/screens.spec.ts`: the people, the sizes, the checks. The pages are **read from the menu**: a new page
  in a manifest is tested without changing this file.
- `frontend/playwright.config.ts`: settings.
- The people: `backend/.../config/demo/DemoScenarioRunner.java` (profile `demo`). Their password is made for each run.

## Add a person
Add a line to `PEOPLE` with an e-mail of the demo cast. Choose people with different menus.

## Run it on a PC
Needs the server running with the profile `demo` and `HYDRA_DEMO_PASSWORD`, and the front on port 3000.
```
cd frontend
$env:HYDRA_DEMO_PASSWORD = "<the demo password of your server>"; $env:PW_CHANNEL = "msedge"; npx playwright test
```
`PW_CHANNEL=msedge` uses the Edge already installed: nothing to download.

## Not covered yet
- Money data: the demo company has no bank, cash box or payment, so the money pages are tested empty.
- Clicks inside a page (forms, buttons): only the opening of each page is checked.
- The server runs as `postgres`, not as `hydra_app`: row security is tested by the backend tests, not here.
