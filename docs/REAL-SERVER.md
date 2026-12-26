# The real server: install, save, restore, alert (T54)

One server in Tunisia (D185), separate from the test environment (`docs/DEPLOY-PLAN.md`). Files: `deploy/real/`.
Everything goes through **one command, `hydra`**. Real data waits for the gate of `docs/product/planning-2026-12-22/2-TO-ONE-REAL-SITE.md`.

> **D187** (22/12/2026) — The real environment is one server with three containers: PostgreSQL 16, the application, and Caddy
> (screens and HTTPS). Only Caddy is open to the outside. The application uses the limited role `hydra_app`. A new version is
> installed **by hand**, only from `main`, and always after a backup.
>
> **D188** (22/12/2026) — Database **and** files are saved together, encrypted on the server, to a second building in Tunisia,
> every night and every noon (at most about 13 hours of work can be lost). Tool: restic, free and open. The server never
> deletes a backup. Every 3 months the last backup is rebuilt beside the real one and compared, table by table and file by file.
>
> **D189** (22/12/2026) — The alert works by silence: every 5 minutes the server says « all is well » to an outside service.
> When it stops saying it, for any reason (server off, network cut, HYDRA stopped), the service writes to the owner.
> No company data leaves the server, only « well » or one of three fixed sentences.

## 1. What is proved, and what waits

Proved with invented data by `deploy/real/test/prove-restore.sh`, which GitHub runs again when `deploy/` or a migration changes:

- an empty server receives everything back: every table has the same rows and contents, every file is identical, HYDRA starts, a stored photo and a stored voice open;
- a damaged photo, or a damaged voice, is seen by the proof; a restore refuses to write over data;
- the backup cannot be read without its password;
- the alert: well, no recent backup, HYDRA stopped;
- the memory setting is really read by Java.

Played again on 26/12/2026 with everything up to V180 (T202): ALL PROVED. The computer of that day could not build the two images as GitHub does (its network refuses it); they were made from the same program, built outside Docker. GitHub builds them itself on the pull request.

Waiting for the server:

- [ ] Order the server **and** the backup space in another building (O11).
- [ ] The address: a subdomain that points to the server.
- [ ] The HTTPS certificate: asked by itself at the first start, needs the address.
- [ ] The first real backup to the second building, then `hydra proof --keep` and one photo opened by a person.
- [ ] The account of the alert service (§5), and one test: stop HYDRA, receive the e-mail.
- [ ] The timers running by themselves: checked for their dates only, there was no server to run them on.
- [ ] A load test before many users, and the speed of a restore with 100 GB of papers.

## 2. What to ask the provider

Ubuntu 24.04 or Debian 13, administrator access, Docker allowed, data disk separate and expandable (sizes: planning document 3). For the second
building, one of these: a small server where we install the backup receiver (best, §4), or an SFTP space.
Only ports 80 and 443 open to everybody; SSH with a key, never a password.

## 3. Install (about one hour, once)

1. As administrator: `apt install docker.io docker-compose-v2 docker-buildx restic curl git openssl`, and automatic security updates (`unattended-upgrades`).
2. Copy the program with a **read-only** deploy key of the repository: `git clone <repository> /opt/hydra`.
3. `/opt/hydra/deploy/real/hydra setup`: makes every password, new, in `/etc/hydra/hydra.env` (readable by the administrator only).
4. Fill in the lines `TO-FILL` of that file. Passwords and addresses are never copied into a chat, an e-mail or the repository.
5. **Write `RESTIC_PASSWORD` on paper and keep it away from the server. Without it, no backup can ever be read.** Keep the address of the backup with it.
6. `hydra setup` again: folders, backup space, timers.
7. `hydra update <commit>` with the commit chosen on GitHub (checks green).
8. Sign in with `OWNER_EMAIL` and `OWNER_PASSWORD`, and change this password in HYDRA.
9. `hydra backup`, `hydra proof`, `hydra watch`, `hydra status`.

There is no demo switch in `compose.yml`, on purpose.

## 4. The second building

Best: a small server with [rest-server](https://github.com/restic/rest-server) started with `--append-only`, `--private-repos` and HTTPS.
The HYDRA server can then add backups and never change or delete one, even if somebody takes control of it.
With an SFTP space, ask the provider for copies that cannot be deleted for 30 days.

Only what is new travels, so two backups a day cost little space: about the size of the new papers (110 GB a year, planning document 3).
Cleaning old backups, if ever needed, is done by hand **from the second building**, never from the HYDRA server.

## 5. The alert

Recommended: [healthchecks.io](https://healthchecks.io/pricing), one check, period 5 minutes, grace 10 minutes, e-mail to the owner and one more person.
The free plan has 20 checks; its page does not say whether a company may use it, so ask, or take a paid plan. Another service works if it
accepts a call to an address, and to the same address followed by `/fail` with a sentence. Put the address in `HYDRA_HEARTBEAT_URL`.

`hydra watch` checks: HYDRA and its database answer at the public address, a backup less than 15 hours old, the disk under 85 %.

## 6. Every day, every week

| When | What | Who |
|---|---|---|
| 01:30 and 12:30 | Backup | by itself |
| Every 5 minutes | Alert | by itself |
| 5 January, April, July, October, 03:30 | Proof of the last backup. If it fails: `journalctl -u hydra-proof` | by itself; read `hydra status` after |
| About once a week, in the evening | `hydra update <commit>` | a person |

A proof needs free disk space: twice the size of the backup.

## 7. When something goes wrong

- **A new version does not start:** `hydra update <old commit>` (the command shows it). If the old version refuses the changed
  database: move `/srv/hydra/db` and `/srv/hydra/files` aside, `hydra restore <id>` with the backup made just before the update.
- **The server is lost:** new server, steps 1 to 4 of §3 with the **old** `RESTIC_REPOSITORY`, `RESTIC_PASSWORD` and `HYDRA_SECRET_KEY`, `hydra setup`,
  `git checkout <commit>` in `/opt/hydra` (the version is written on each backup: `restic snapshots`), then `hydra restore`. Point the address to the new server.
- **The gérant lost the phone and the paper codes** (T121): `hydra second-step-off <e-mail>`, then set up the new phone in « Mon compte ». For the others, the gérant does it in « Entreprise », « Connexion ».
- **One more company** (T204): `hydra company new "<company>" "<gérant>" <e-mail>` shows the password of the gérant once (`docs/modules/platform/entreprises-clientes.md`). It needs about 700 MB of free memory for half a minute. Its trial, its subscription, its end: `hydra company plan <e-mail> trial|active|stopped [yyyy-mm-dd]` (T205).
- **Notices on the phones** (T184): `HYDRA_PUSH_KEY` signs them. A server installed before has no such line: add it with the answer of `openssl rand -hex 24`, before the next `hydra update`. Lost or changed: each device says yes again by itself at its next visit.
- **`HYDRA_SECRET_KEY` is lost** (keep a copy with `RESTIC_PASSWORD`): the codes of the phones are refused with an error. Put a new key, run the command above for the gérant, who then resets the others. The paper codes are lost too.
- **One document was deleted by mistake:** `hydra proof --keep` opens the last backup beside the real one, on the server only
  (`ssh -L 8088:localhost:8088 <server>`, then `http://localhost:8088`). Take the document, then `hydra proof-end`.

## 8. If you change something

- A new column that names a stored file: add it to `rebuild` in `deploy/real/hydra`, or the proof will not look at that file.
- Page headers: `frontend/vercel.json` and `deploy/real/web/Caddyfile` together.
- A new setting of the application: `compose.yml` and `hydra.env.example`.
- By hand, with Docker: `sudo deploy/real/test/prove-restore.sh`.
