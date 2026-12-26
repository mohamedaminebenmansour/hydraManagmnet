# The companies of one server (T204 to T206, ROAD-3)

**Who sells HYDRA opens, stops and looks after several companies on one server.** Everything here is typed on the server by who holds it. **There is no page of super-administrator**: an address that opens any company is the first one somebody would attack.

## Open a company (T204)
```
hydra company new "<company>" "<gérant>" <e-mail>
```
It answers with a password shown once. The gérant signs in, chooses another password, and follows « Mise en route » (`mise-en-route.md`).

| Rule | What HYDRA does |
|---|---|
| CO1 | Only on the server, never by an address |
| CO2 | An e-mail that has an account anywhere on the server is refused with a sentence: one person, one account (several companies for one person: T213) |
| CO3 | All or nothing: the company, its gérant, its Siège, and two lines of its history |
| CO4 | The same command twice, even at the same second, opens one company |
| CO5 | The password is on the screen of who typed the command, in no log, and must be changed at the first sign-in |
| CO6 | A name already used by another company is refused: two « SOC-A » in one list is a mistake waiting |

**As built**: `operator/Companies` (also used by the first start, `BootstrapRunner`), `operator/OperatorCommand` (HYDRA started for one command, `hydra.command`), `deploy/real/hydra` (`company`). No migration.
**Tests**: `operator/CompaniesTest`; the real command in `deploy/real/test/prove-restore.sh`, on GitHub.

## Not done
- No page to register alone on the internet: the first customers are opened by a person who speaks with them.
- The company is not deleted by a command: Y-15 waits for the lawyer.
