# The owner's vision, reviewed

Written on 22/12/2026 so that another account can follow without the conversation. Documents only.
The vision was written by the owner some months ago. The opinions are Claude's, **not approved** unless a line says so.
The order of work is in [9-ROADMAP-BASE-MONEY-MAP.md](9-ROADMAP-BASE-MONEY-MAP.md). All amounts here are **invented**.

## 1. The vision in five sentences

1. The people on site use only a phone: photo, step, metres, with or without internet.
2. A map keeps the memory of the site. Each place (a section of pipe, a chamber, a valve) keeps its whole life: work, stock, teams, machines, problems.
3. Everything is linked to the **article** of the bordereau, so past costs give better estimates later.
4. Every person gets something back for the data they give. The subcontractor sees the state of their own work and money.
5. The owner **sees a danger before it happens**, in a country where public clients pay late.

HYDRA (this repository) is the office half. `hydra_v0` (Flutter) is a prototype of the site half. They are not connected.

## 2. The verdict

The vision is good, and too wide to build at once. Its value is one chain, finished from end to end:

**photo on site → step and metres → article → attachement → décompte → expected date of payment**

Each half has a piece of this chain today, and no piece reaches the other half. A new module that does not make this chain longer or safer waits.

## 3. The article is not enough: article + place

- The **article** says how much the work is worth. The **place** says where it was done. A photo needs both.
- The same article is laid in many places, and one place receives several articles (trench, bed, pipe, backfill).
- With the article only, the map has nothing to draw. With the place only, the map cannot produce an attachement.
- Three quantities are never mixed (`docs/product/PROGRESS-AND-METRE.md` §5): estimated by GPS, declared by the team, accepted by a person. Only the accepted one becomes money.
- A phone's GPS is wrong by about 5 to 10 metres. It finds the place. It never measures the length or the depth.

## 4. Why the date of payment matters more than the margin

Invented site: 2.4 M TND, 12 months, 12 % margin, 10 % advance, 10 % retention given back at month 28.

| Case | Lowest point of the account | Reading |
|---|---|---|
| One site, costs paid 2 months before the client pays | −266,000 | Hard, possible |
| The same site, 5 months | −957,000 | 3.6 times deeper, with the same profit |
| Three such sites, one started every 4 months | −1,863,000 in month 13 | The company is « profitable » by 864,000 and has no money |
| Three such sites, one started every 9 months | −926,000 | Same work, half the hole |

- The decree 2014-1039 (art. 101 to 103) gives 8 + 30 + 15 days. The press reports about six months in practice. HYDRA must use **the real delay of each client**, not the legal one.
- A new decree is announced for 2027, so every delay and rate is a setting with a start date.
- Paying subcontractors faster, on internal validation, motivates them and makes the hole **deeper**. HYDRA must show the new lowest point before this is approved.

## 5. Dangers to show, at most three at a time

| # | Danger | Today in HYDRA |
|---|---|---|
| 1 | The account will be empty on a given week | Partly: « Prévision », without the client décomptes (T65) |
| 2 | Work is done and not yet asked for (no attachement or décompte) | Missing |
| 3 | A client pays later than usual | Partly |
| 4 | One site pays for another | Partly |
| 5 | A cheque or a payment is not covered | Partly |
| 6 | A lot costs more than the work done on it | Missing (T63) |
| 7 | One site too many is started | Missing |

Each danger says: the amount, the date, the reason, and one action. It is arithmetic on accepted figures, with the name of the rule (D160: no AI).

## 6. Who validates

- HYDRA checks and a person decides. No automatic validation at first.
- Team leader first. The owner may validate at any moment, with the same proof, and the team leader is told. *(proposed)*
- A subcontractor sees only their own cards. *(proposed)*
- An urgent order goes above the plan of the week, with the name of who gave it. *(proposed)*

## 7. The eleven modules of the vision

| Module | Verdict | When |
|---|---|---|
| Proof from site (photo, step, place) | Keep: start of the chain | Map stage |
| Internal validation | Keep, with the rule of §6 | Map stage |
| Stock and material requests | Keep, most of it exists in HYDRA | After the first chain works |
| Report of 17:00 | Keep: the same data, read by the owner | With the daily e-mail (T81), then the map |
| Weekly plan | Keep simple: contract, next 3 weeks, this week | After the chain works |
| Difference of material and fuel | Keep as a **question**, never as an accusation | After 3 months of data (T41) |
| File for the control office | Keep | After attachements come from the map |
| Score of subcontractors | Drop for now | One mark hides the reasons. Show facts: late, refused, redone |
| Alarm for theft | Drop for now | A wrong alarm breaks the trust that brings the data |
| Map of mistakes | Later | It needs a year of data |
| Matching companies for a groupement | Later | It needs many companies using HYDRA |

## 8. Corrections to the old document

| It said | Better |
|---|---|
| The photo must be within 5 metres | GPS cannot promise this. Use 30 m from the line, and let the person move the point with a reason |
| Offline: the last one who saves wins | Entries are added, never overwritten (`terrain-mobile.md` §5) |
| A limit of ten entries without internet | No limit in number. Show what is not sent yet |
| Alarm at 15 % for every material | One tolerance for each family of material |
| Voice becomes text | D160: the recording is kept, nothing is transcribed |
| Scroll without end, like social networks | Show what waits for this person, then stop |
| Positions and photos of people | Personal data: lawyer and INPDP first (O12) |

## 9. What nobody knows yet

1. The real delay of the last five payments of a client.
2. Whether a team leader fills « step + metres » for two weeks without being pushed.
3. Who measures the final attachement: the topographer, the métreur, or the client's engineer.
4. In which format the plans arrive: KML, DXF or paper (`docs/plan-metier/52` P-08).
