# Adoption — why people will (or won't) use HYDRA

The product fails if people go back to WhatsApp and Excel. Design for adoption first,
features second. Everything here is a hypothesis to check on a real site (§6).

## 1. What people use today and why it hurts

| Tool | Why they love it | What goes wrong |
|------|------------------|-----------------|
| **WhatsApp** (groups per chantier) | Free, everyone has it, photo + voice in 2 taps, works on bad network | Messages drown in the group; no status (done? approved?); photos lost when a phone changes; no link to a chantier, article or amount; voice notes impossible to search; personal and work mixed; nobody can prove *who agreed to what*; ex-employees keep the history; auto-download fills the phone |
| **Gmail / e-mail** | "Official", attachments, used with the client | Long threads, wrong version of the file, CC wars, people on site don't read mail, attachments scattered across inboxes, no due date |
| **Excel** | Flexible, they know it, formulas | Many versions (`attachement_v3_final2.xlsx`), formula broken silently, no history of who changed what, one person holds the truth |
| **Paper** (bons, cahier de chantier, pointage) | Fast, no battery | Lost, rain, illegible, typed twice in the office, impossible to search |
| **Phone calls** | Fastest | No trace at all — the source of most disputes |

**Design consequence:** HYDRA must be **as fast as WhatsApp** for capture, **as trusted as
e-mail** for proof, and **as flexible as Excel** for the office. If any capture takes longer
than sending a WhatsApp voice note, it will not be used.

## 2. The five adoption levers

### Lever 1 — « Show me my money » (the hook)
People in Tunisian SMEs and sous-traitants care about **money and finishing fast**, not about
management. So every role's first screen shows *their* money or *their* time:
- Sous-traitant: « Ce qu'on me doit » — amount earned this month, paid, still owed, next payment.
- Ouvrier: « Mes jours » — days worked, amount earned, advances taken.
- Chef de chantier: « Ma caisse » — float left, receipts missing.
- Gérant: « Trésorerie » — cash today, what comes in, what goes out this week.
Management data (presence, progress, stock) is entered **because it moves the money figure**.
« Pointe tes ouvriers → leur paie est calculée. Déclare ton avancement → ta situation est prête. »

### Lever 2 — « HYDRA protects you » (the shield)
Every capture is **proof**: photo + date + time + GPS + who + (voice). It can't be edited after
sending, only answered. When a dispute comes (« le béton n'a pas été coulé », « le matériel n'a
jamais été livré », « le retard c'est vous »), the person opens the timeline and shows it.
Say it on screen: 🛡 « Preuve enregistrée — 14:32, chantier Bir Ali, GPS ✔ ».

### Lever 3 — Zero typing on site
Photo, voice, checkbox, number pad, picture tiles. No keyboard needed for any site task.
Everything the phone knows is filled automatically (date, GPS → chantier, user, last values).

### Lever 4 — Live next to WhatsApp, not against it
- « Partager sur WhatsApp » on any record: sends a short message + a link (no data leaves
  without login; the link opens the record for people who have access).
- Notifications that matter can go by WhatsApp/SMS later (provider to choose), so people
  don't have to "check another app".
- Never ask a team to leave its WhatsApp group on day 1. Make HYDRA the place where the
  *proof and the money* live; WhatsApp stays for talk.

### Lever 5 — Value on day 1, for the person who enters the data
Whoever types the data must get something back **the same day**: a calculated paie, a
situation PDF, a receipt, a « Validé ✔ ». Data entered for "the office" only is never entered.

## 3. Rules for every feature (check before coding)
1. Who enters this data, and what do *they* gain the same day?
2. Is capture faster than a WhatsApp voice note (≤ 3 taps, ≤ 15 s)?
3. Does it work offline and say so?
4. Is it proof (timestamp, GPS, author, not editable after sending)?
5. Can the office get it without typing it again?
6. How many clicks from the home page to the goal? (target: daily task = 1, weekly = 2)

## 4. Onboarding (first week)
- Account in 1 minute: phone number + code (later), photo, role picked from pictures.
- First screen explains with 3 pictures, no text: 📷 → ✔ → 💰.
- One « Essai » chantier with sample data so nothing real is broken while learning.
- The chef de chantier can enrol his team from his phone (name + photo + daily rate).
- 3-minute voice/video tutorials in Tunisian dialect inside the app, one per button.

## 5. Measuring adoption (in the gérant's screen)
Per chantier and per person: reports per day, % of days with a journal, % of BL received
in the app, time between capture and validation, share of payments with a proof.
A falling number = someone went back to WhatsApp → ask why.

## 6. To validate on a real site (before building each piece)
- Do sous-traitants accept that their worker pay is calculated in HYDRA? Who sees it?
- Phone types (Android low-end?), data plans, network on typical sites.
- Is GPS accurate enough in rural sites? Battery cost.
- Who already pays by mobile wallet / D17 / bank transfer vs cash?
- Literacy level: which words are understood, French or Arabic?
