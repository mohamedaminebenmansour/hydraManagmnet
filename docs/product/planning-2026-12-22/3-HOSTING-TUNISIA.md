# 3 — Hosting in Tunisia (D185)

Date: 22/12/2026. Research on public pages; **no provider was contacted and nothing is ordered**.

> **D185** (22/12/2026, choice made at the owner's request) — The real environment is hosted **in Tunisia**, backups included.
> First choice: a private cloud server at **Next Step IT**. Second quote: **Focus Technology Solutions**. Fallback: a
> dedicated server at **OXAHOST**, with backups held in another Tunisian building. HYDRA stays on **PostgreSQL**.
> The order waits for written answers to the questions below. For the **real** environment only, this replaces the Frankfurt
> server of `docs/DEPLOY-PLAN.md`; the test environment does not change.

## Why not the company's existing web hosting

SOC-A already has a shared web hosting plan (cPanel). HYDRA cannot run on it: 1 GB of memory, MySQL/MariaDB only, no Java
or Docker. It stays useful for the website and e-mail, and a subdomain can point to the HYDRA server. It is not a place for
HYDRA's documents or backups.

**Why not a MySQL adapter.** HYDRA uses PostgreSQL itself to protect money: 36 row-security policies and 35 triggers, some of
which freeze posted payments. 99 migrations and about 120 Java files use PostgreSQL syntax. MySQL has
[no built-in row security and no partial indexes](https://www.bytebase.com/blog/features-i-wish-mysql-had-but-postgres-already-has/).
Those protections would have to be rewritten and proved again, then every change tested on two databases.

## Size: memory and document space are separate

Estimates, to be checked with a load test.

| | Start: SOC-A, up to 50 users, 4 or 5 sites | Later: about 5 companies, 200 users | Why |
|---|---|---|---|
| Memory | 32 GB | 64 GB or more, on two servers | HYDRA, PostgreSQL, busy hours |
| Processors | 8 | 16 in total | Many people saving, exporting and importing together |
| System and database disk | 200 GB, fast SSD | 500 GB, fast SSD | Entries are small; history, indexes and updates need room |
| Document disk | 1 TB, expandable | 4 TB, expandable | About 110 GB a year per company |
| Backup space, second site | 2 TB | 8 TB | Current copy plus older versions |

**How the 110 GB is counted.** 5 sites × 40 progress photos a day × 300 KB = 18 GB a year. 100 scans a day × 3 MB = 90 GB.
Both over 300 working days. Users and sites come from the owner; photos and scans per day are assumptions. The browser already
reduces photos to about 300 KB, so scanned papers decide the size. 1 TB lasts about nine years, or five with twice the scans.

**A bigger server is not enough for 200 users.** The connection pool is limited to five database connections and HYDRA is meant
to run as a single copy. Raise the pool and test 200 simulated users before that growth.

## Providers that fit

| | Next Step IT | Focus Technology Solutions | OXAHOST dedicated |
|---|---|---|---|
| In Tunisia | [Yes](https://nextstep-it.com/fr/n-cloud) | [Yes, two data centres](https://focus-corporation.com/cloud-solutions/) | [Yes, Tunis](https://www.oxahost.tn/serveurs/serveurs-dedies) |
| State cloud label (N-Cloud) | [Yes, issued 04/04/2026](https://www.ancs.tn/sites/default/files/2026-09/liste-label-cloud-ANCS-fr-170926.pdf) | [Yes, issued 12/04/2026](https://www.ancs.tn/sites/default/files/2026-09/liste-label-cloud-ANCS-fr-170926.pdf) | Not on the list |
| Published size | None; ask | Made to measure; ask | Storage M: 8 cores, 64 GB, 2 × 200 GB SSD, 4 × 4 TB |
| Administrator access, Docker | Ask | Ask | Full root access; Docker can be installed |
| Backup at a second site | Offered; ask where | Backup and recovery offered; ask where | Not included |
| Availability | 99.98 % stated; ask for the contract | Ask | 99.9 %, with credit |
| Help day and night | Yes, managed service | Ask | Yes |
| Price | Ask | Ask | 816 DT a month before tax, plus 816 DT setup |

- **Next Step IT first**: the most complete published service, with managed servers and protected backups. The project has no full-time server administrator.
- **Focus second**: the closest equal, with a 30-day test space.
- **OXAHOST as fallback**: public sizes and location, plenty of disk. The project would manage the server itself, and the processors are an older generation. Its Acronis backup option goes to Europe: do not use it for this data.

## The other names

| Provider | Found | Verdict |
|---|---|---|
| [Ooredoo](https://www.ooredoo.tn/Business/en/content/303-virtual-machine) | Standard machines up to 4 processors, 8 GB, 200 GB; larger by quote. Location and backup not stated | Standard sizes too small |
| [Orange](https://www.orange.tn/entreprises/cloud-vps) | Up to 8 processors, 16 GB, 500 GB; private data centre by quote. Location and backup not stated on the page | Possible later quote |
| Tunisie Telecom | Servers and colocation, label renewal pending. Current offer pages could not be opened | Possible later quote |
| [Dataxion](https://dataxion.com/cloudaxion/) | Virtual machines in Tunis, backup services. Label for colocation only, renewal pending | Candidate for the second backup copy |
| [GlobalNet](https://www.gnet.tn/business/vps/) | Virtual servers in its own data centre; no sizes or commitment published | Not enough information |
| RFC | Label renewal pending | Offer not checked |
| 3S, EO Data Center | [Government cloud label in July 2024](https://kapitalis.com/tunisie/2024/07/13/tunisie-3s-et-eo-data-center-recoivent-le-label-g-cloud/), absent from the September 2026 list | Ask only if the first three fail |
| TOPNET | Cloud pages could not be opened | Not judged |
| Novahoster | [Servers in Germany](https://www.novahoster.tn/serveur-vps-tunisie/) | Excluded |

## Rules

- **Personal data (law 2004-63).** A [prior declaration to the INPDP](https://www.dlapiperdataprotection.com/?t=law&c=TN) is needed even when everything stays in Tunisia. Sending data abroad, a backup included, also needs its authorisation. A lawyer confirms who files.
- **N-Cloud label.** It requires [main and backup data centres in Tunisia and support day and night](https://www.ancs.tn/sites/default/files/2024-04/Arrete2023_cloud_fr.pdf). Nothing found makes it compulsory for a private company; it is a proof of quality.
- **Label dates.** Labels last one year. The renewal file is due by 03/01/2027 for Next Step IT and 11/01/2027 for Focus: ask both for proof.

## How it would be installed

1. One server for HYDRA, PostgreSQL and the documents, with documents on their own expandable disk. HYDRA stores files on a disk or on S3-type storage (`hydra.storage.type`), so no special document service is needed.
2. An encrypted copy of database and documents every night, sent to a second building in Tunisia.
3. One restore on an empty server before real data, then one every three months.
4. The public website stays apart from HYDRA.
5. Before several companies join: the database on its own server, and the 200-user test.

## Message to send to Next Step IT and Focus

> Bonjour,
>
> Nous cherchons un hébergement en Tunisie pour une application de gestion d'entreprise (Java, PostgreSQL, Docker). Elle servira
> jusqu'à 50 utilisateurs sur 4 ou 5 chantiers, avec beaucoup de photos et de documents numérisés, puis environ 200 utilisateurs
> à terme. Besoin de départ : 8 vCPU, 32 Go de mémoire, 200 Go SSD pour le système et la base, 1 To extensible pour les
> documents, 2 To de sauvegarde sur un second site.
>
> 1. Dans quelle ville se trouvent le site principal et le site de sauvegarde ? Les données et toutes les copies restent-elles en Tunisie ?
> 2. Avons-nous un accès administrateur (root) sur Ubuntu ou Debian, avec Docker autorisé ?
> 3. Pouvez-vous administrer le serveur et PostgreSQL ? Que comprend ce service ?
> 4. Les disques sont-ils redondants ? Peut-on ajouter de la mémoire et passer à 4 To de documents sans réinstaller ?
> 5. À quelle fréquence les sauvegardes sont-elles faites, combien de temps sont-elles gardées, et peut-on tester une restauration ?
> 6. Quels sont la disponibilité garantie, le délai de rétablissement et les pénalités prévues au contrat ?
> 7. Votre label N-Cloud est-il en cours de renouvellement ? Pouvez-vous fournir l'attestation ?
> 8. Quels sont le prix mensuel, les frais d'installation et la durée d'engagement ? Un essai de 30 jours est-il possible ?
> 9. Sur le second site, pouvons-nous avoir un petit serveur (ou un espace SFTP) avec des copies non supprimables pendant 30 jours ?
> 10. En fin de contrat, comment récupérons-nous toutes nos données ?
>
> Cordialement

## How to decide

- Next Step IT if it confirms questions 1, 2, 4 and 5 in writing.
- Focus if it confirms them and Next Step IT does not.
- If neither has confirmed by about 5 January: OXAHOST Storage M. First arrange a backup in a different building. OXAHOST does not name its data centre, so check that the backup company does not use the same one.

## Limits

Facts come from the providers' own pages and the ANCS list of 17/09/2026. Two overviews helped find names, and both are written
by companies that sell hosting: [xab.tn](https://xab.tn/guides/vps-tunisie-dinars/) and
[novahoster.tn](https://www.novahoster.tn/blog/datacenters-tunisie-hebergement-site-web/).
