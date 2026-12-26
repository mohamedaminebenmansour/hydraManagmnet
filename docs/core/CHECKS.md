# Checks on GitHub (T53)

One file: `.github/workflows/ci.yml`. One choice: `tools/checks/checks.py` (tested by `test_checks.py`).

| When | `impact-map` | `backend`, `frontend` | `screens` |
|---|---|---|---|
| Pull request, documents only (`*.md`, `docs/`) | yes | skipped | skipped |
| Pull request, only tests, `tools/` or `deploy/` | yes | yes | skipped |
| Pull request, anything else | yes | yes | yes |
| After each merge, on `main` | yes | yes | no: opened in the pull request |
| By hand: `gh workflow run ci.yml --ref <branch>` | yes | yes | yes |

- **A push without a pull request runs nothing.** Open the pull request, or start the checks by hand.
- A second file, `real-server.yml` (T54): installs the real server with invented data and gives it back from its backup. Only when `deploy/`, the backend `Dockerfile` or a migration changes.
- The server tests play in two parts at the same time (`backend-part`, T203): `tools/checks/halves.py` gives each class to one part, once, by a print of its name. `backend` is the name GitHub requires: green when both parts are. More parts later: one number in `ci.yml`, twice.
- `backend` and `frontend` are required to merge. « Skipped » counts as accepted.
- A new push stops the checks of the push before it: read the result of the last one.
- In doubt, everything runs: an unknown file, an empty comparison, or a failure of `impact-map`.
- **`main` is red?** Two pull requests, each green alone, are wrong together (it happened on 22/12/2026, #154 and #156).
  Correct it first, on a small branch from `main`: every open pull request is red until then.
- The same tests on a PC: `docs/core/TESTS-ON-A-PC.md`. A class that runs zero tests is a failure here, but stays green on a PC.
- A new test that reads a document: change `is_document` in `checks.py` in the same pull request.
