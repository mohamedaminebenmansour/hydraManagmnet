# The server tests on a PC (T197)

GitHub runs every test. On a PC, two things gave a false answer: a Windows copy of the reference files, and classes that ran **zero** tests while the build stayed green.

## What is needed
JDK 21, and PostgreSQL 16 on `127.0.0.1:5432` with a database `hydra_test` used by nothing else: the tests write in it. User `postgres`, password `hydra` (`backend/src/test/resources/application.properties`).

## Why twenty classes run zero tests
Those classes start HYDRA as `hydra_app`, the role of the real server, because the owner of the tables does not see the wall between companies. They need its password in `HYDRA_APP_TEST_PASSWORD`. Without it, or with a wrong one, they pass over themselves: cash, period, purchase, history, roles. **Nothing is red.**

## As GitHub does it
One time, make the role. Its password is for the tests of this PC only; choose one, never write it in the repository.

```sql
-- psql -h 127.0.0.1 -U postgres -d hydra_test
create role hydra_app login password '<your test password>' nosuperuser nobypassrls nocreatedb nocreaterole noinherit;
```
« role already exists »: the PC also runs HYDRA, or the tests ran once without it. Use the password it has. If nobody uses this role on the PC: `alter role hydra_app login password '<your test password>';`

Then, in the same window as the tests:

| | PowerShell | bash |
|---|---|---|
| The variables | `$env:DB_URL='jdbc:postgresql://127.0.0.1:5432/hydra_test'; $env:DB_USER='postgres'; $env:DB_PASSWORD='hydra'; $env:OWNER_EMAIL='owner@test.local'; $env:OWNER_PASSWORD='ci-only-not-secret'; $env:HYDRA_APP_TEST_PASSWORD='<your test password>'` | `export DB_URL=jdbc:postgresql://127.0.0.1:5432/hydra_test DB_USER=postgres DB_PASSWORD=hydra OWNER_EMAIL=owner@test.local OWNER_PASSWORD=ci-only-not-secret HYDRA_APP_TEST_PASSWORD='<your test password>'` |
| The tests | `cd backend; .\mvnw.cmd -B test` | `cd backend && ./mvnw -B test` |
| **Which class ran zero** | `Select-String -Path target\surefire-reports\TEST-*.xml -Pattern '<testsuite [^>]*\stests="0"' -List \| Select-Object Path` | `grep -lE '<testsuite [^>]*[[:space:]]tests="0"' target/surefire-reports/TEST-*.xml` |

The last command must answer **nothing**: it is the check of GitHub (« No test class ran zero tests »). One name there: the password is missing or wrong, and « BUILD SUCCESS » proves nothing for that class.
A report always gives the number of tests really run, and says if a class ran zero.

## Line endings on Windows
`WrongPersonTest` compares `wrong-person/*.txt` with what it writes. Git gave these files with the endings of Windows (CRLF), so it failed although no right had changed. Now `.gitattributes` keeps them in LF, and the test compares the words without the endings.
A copy made before: `git rm --cached -r -q backend/src/test/resources/wrong-person; git reset -q backend/src/test/resources/wrong-person; git checkout -- backend/src/test/resources/wrong-person`. Without it the test passes too.
