# Spec — Tests noted on the site (T123)

> Decision **D252**, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 24/12/2026 (« always the best recommendation », « configurable per company »).
> The test reports themselves, and what each article needs, stay in T96 (`QualityTests`, « Essais de qualité »).

## 1. Purpose
The pressure test is done at 16 h, the paper stays in the car, and at the end of the month the quantity cannot be billed. The person on the site notes it at once with a photo of the instrument; another person checks; it becomes the report that billing asks for.
Roles: chef de chantier, conducteur, ingénieur, métreur, QA and chef de projet note; who already writes the reports checks. Click budget (DS-03): 2 to open the form from the sheet of the day, about 6 to save.

## 2. Rules
- **EC1 — Photo first.** The instrument, the sample or the signed paper; 5 at most when it is noted, 20 in all. The signed paper can be joined later, also when the report exists. A company may make the photo optional.
- **EC2 — HYDRA gives no limit.** The company copies those of its contract. When one exists, « Conforme » with a value outside it is refused, unless the person confirms and the note says why. The value stays shown « hors limite ».
- **EC3 — The result may come later.** Concrete crushed at 28 days: the test waits, HYDRA gives the day the laboratory should answer and says it on the home page when that day has passed. Until then it proves nothing.
- **EC4 — The same test is asked again.** Same article, test and day, with the same place written another way, the same quantity between the same numbers, or no place: HYDRA names who noted it. The same record sent twice by the network is one.
- **EC5 — It counts only once checked.** Another person accepts it: it becomes a test report (`quality_test`) with its first photo, and covers its quantity from then on. A test that is not conform becomes a report too, and covers nothing.
- **EC6 — Given back with a reason.** The author reads why on the home page, corrects the same record, adds a better photo in the same form, and it is checked again.
- **EC7 — Who checks is not checked.** Noted by a person who may write the reports, it is a report at once. A company may also ask for no second person.
- **EC8 — Nothing is erased.** Cancelled with a reason, by the author or who checks. When the report is cancelled in « Essais de qualité », the test shows it. Two people on the same test: the second reads that it has changed.
- **EC9 — The age is calculated** (T349, D355). For a test with days before its result, « Échantillon pris le » and « Essayé au laboratoire le » give the age. « Conforme » on a sample tested before those days asks the same confirmation and note as EC2. The day of the laboratory is optional;
  without it the page says that the age is not known. The report keeps the day and the age.

## 3. What a company can change
| Setting | First day | Where |
|---|---|---|
| Photo required | yes | « Règles » of the page (right « Paramètres de l'entreprise ») |
| Another person checks | yes | the same |
| Measures of each test, their unit, minimum and maximum | names and units only, no limit | the same |
| Days before the result | 28 for « Béton 28 jours », else 0 | the same |
| The kinds of test | the list of T96 | Entreprise, « Contrôles » |
| Who may note one | `TEST_NOTE` | Rôles |

## 4. Where
| What | Where |
|---|---|
| Back | `quality/site/`: `SiteTestLogic` (pure), `SiteTestQuery`, `SiteTestService`, `SiteTestSettings`, `SiteTestHome`, `SiteTestController` `/api/site-tests`; `QualityTests.insert` writes the report |
| Front | `features/market/site-test/`: page `/essais-chantier` (`?essai=`, `?nouveau=<chantier>&jour=`), button on the page of a day |
| Column (V202) | `site_test.lab_on`; the age is never stored (`SiteTestLogic.age`, `tooYoung`) |
| Tables (V135) | `site_test_setting`, `site_test_rule`, `site_test_measure`, `site_test`, `site_test_value`, `site_test_file` |
| Rights | read and note `TEST_NOTE` on the chantier; check `QUALITY_WRITE`, `FIELD_CHECK` or `MARKET_WRITE` |
| Tests | `quality/site/*Test`, `site-test.spec.ts` |

## 5. Not done
Without network the form cannot be sent. HYDRA does not read the number on the photo (D160): the person who checks compares.
