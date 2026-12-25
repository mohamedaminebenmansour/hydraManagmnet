# Chef d'équipe: his role, his team, his screen (T162, D276)

**He knows the truth first, and he did not exist in HYDRA.** Now he has a role, a team that fills his sheet of the day, and four big buttons.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| EQ-1 | Ready role « Chef d'équipe » (`TEAM_LEAD`), on his chantiers only: sheet of the day, entries, papers, problems. No price, no stock, no payment, no contract, no document folder. A box is given like to anybody (« Ma caisse ») | V151 |
| EQ-2 | A team is a name, who leads it, who replaces them, and trades with numbers. Never the name of a worker (OM1). The place of the chef may stay empty | `site_team`, `site_team_line` |
| EQ-3 | Twelve ready trades are offered (OM2). A word enters the list of the company when it is used, and the company changes its list in « Métiers et engins » | `SiteTeams.READY_TRADES` |
| EQ-4 | One sheet per chantier, day **and team**, plus one for the whole chantier. A chantier without teams works as before | `uq_site_day` |
| EQ-5 | Who leads a team gets its sheet, already filled: the people of the team at 8 h, the machines of its last sheet. Never a quantity, a breakdown or fuel | `SiteTeams.of`, `day-form.component` |
| EQ-6 | The form says which other sheets exist that day: « Ne comptez pas ces personnes une deuxième fois » | `Start.written` |
| EQ-7 | The chef and the replacement change the sheet of their team; who checks the entries of the chantier changes them all. Another chef d'équipe reads it, no more | `SiteDayQuery` (`can_change`) |
| EQ-8 | Who checks the entries of the chantier (`FIELD_CHECK`) sets the teams. The chef must be on the chantier with the right to add entries | `SiteTeams.checked` |
| EQ-9 | « Responsables du chantier »: chef de projet and chef de chantier, each with a replacement, each place may stay empty. It is the record of « Règles de validation », not a second list: the person also receives what the circuits send to that role. The gérant or an administrator of the chantier changes it | `project_role_assignee`, `site-places.component` |
| EQ-10 | A team is archived, never deleted: its sheets stay. Every change is in « Historique » | `RecordKind.SITE_TEAM` |

- The code of the role is `TEAM_LEAD`, not a French word: a company may already have made its own role « Chef équipe », and two roles with one code would be confused. The company keeps its own role; nothing is changed for it.
- The ready role called « Chef chantier » now says « Chef de chantier ». Its rights did not change.

## Short plan (as built)
- Data: V151 (role, two tables, `site_day.team_id`).
- Back: `field/SiteTeams`, `SiteTeamController` (`/api/site-teams`); `SiteDayService`, `SiteDayQuery` and `SiteDayStory` know the team; the phone (`mobile/MobileTeam`, `MobileStart`) follows the team the person leads, without a change in the app.
- Front: `features/field/site-teams`, `site-team-panel`, `features/projects/site-places` on the tab « Équipe » of the chantier; `day-form` (photos first, one sentence instead of two choices when there is one chantier); `home-acts.homeTiles`.
- Touches: the day of a team, when nobody is missing: 2 (« La journée », « Enregistrer la fiche »).
- Tests: `SiteTeamTest` (two chefs on two chantiers, two teams on one, replacement, empty place, two people at once, rights, no amount), `AccessMatrixTest`, `site-teams.spec.ts`, `site-places.spec.ts`, `day-page.spec.ts`, `site-day.spec.ts`, `home.spec.ts`.

## Not done
- Since T164 the fourth button is « J'ai besoin de… » (`besoin.md`); « Bon de caisse » is under the four.
- DP-27, the try with the words hidden by two people of a site: only the owner can do it.
