# « Réunion de chantier »: one page, and each decision has somebody and a date (T229, D315)

Weekly meetings end in a notebook. A week later nobody knows who had to do what. This page is read in the order people speak, printed, and signed.

| Rule | |
|---|---|
| **RC-1** One meeting a day per chantier | The first word written makes it. Nobody creates a meeting before |
| **RC-2** The order | 1. decided before and not done; 2. the week and what can stop it (`semaine.md`); 3. open reserves and problems, for who reads them; 4. decided now; then who was there, notes |
| **RC-3** A decision has one person | Somebody of the chantier: it becomes a task of « Signalements », with its date, so it is in the person's own list. Somebody outside (client, design office): a name, closed here by « C'est fait » |
| **RC-4** The state is read | From the task. Never kept twice, never changed here |
| **RC-5** It comes back | What is not done is at the top of the next meeting, with its date and « En retard » |
| **RC-6** Rights | Read: `SITE_DAY_READ`. Write: `FIELD_CHECK` on the chantier; a task also asks `TICKET_WRITE`. No new right. Two people who write the notes: the second one is told |

**Tables** (V185): `site_meeting`, `site_meeting_decision`. **Code**: back `field/meeting/` (`MeetingBoard` reads, `Meetings` writes), `/api/site-meetings`; front `features/field/meeting/`, page `/reunion`, also from « La semaine ». Tests: `MeetingTest`, `meeting.spec.ts`.
**Click budget**: a decision, 4 touches and its words; « C'est fait », 1. **Not here**: signature on a screen, sending the paper by e-mail, sound recorded.
