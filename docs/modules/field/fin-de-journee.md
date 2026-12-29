# « Fin de journée »: the site closes its day in two touches (T374, V222)

## Why
At five o'clock nobody writes a report. HYDRA already received the day: it shows it, says what is missing, and the person says « C'est ça ».

## Rules
| Rule | What | Where |
|---|---|---|
| FD1 | The page shows what HYDRA **received** of this day on this chantier: people and machines of the sheets (ours and the subcontractors), works with the words of « Ce soir » (metres « environ »), photos, deliveries, problems, requests. No amount | `MobileEvening.read`, `GET /api/mobile/evening?projectId&day` |
| FD2 | **It never invents.** Nobody said the people: « pas dit », never 0. Nothing is copied from yesterday | `people`, `machines` null |
| FD3 | What is missing is said with a word and a button to do it: people; machines, when one worked here in the last ten days; the works, when there is no work and no photo; photos or voices still on a phone | `missing`: `PEOPLE`, `MACHINES`, `WORK`, `FILES` |
| FD4 | The person may close the day with something missing. Closing keeps who and when, nothing else; it writes no sheet and hides nothing | `site_day_close`, kind `DAY` |
| FD5 | Closing locks nothing: what comes later is received as before, and the page counts it. One closing for a person and a day; each team leader may close | unique `(org_id, project_id, day, closed_by)` |
| FD6 | Without network the phone shows what **it** sent and says so; the closing waits with the other entries. « Ce soir » in the office says « Journée fermée par … à … » | `Evening.Site.closed`, `closedSay` |

**Touches**: 2 when nothing is missing (« Fin de journée », « C'est ça »).

Tests: `MobileEveningTest`, `place-words.spec.ts`. Contract: `day-entries-request.json`, `evening-response.json`.
