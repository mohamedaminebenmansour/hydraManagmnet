# The test by three people (T231, kit T418)

Three real people who have never seen HYDRA, five tasks each, alone, with a watch. We test HYDRA, not them. This file is the kit: the sheet of the one who leads, three pages to print, one table to fill in.
The Arabic is a draft: **a person who reads Arabic and works on a site must read it before it is printed.**

## For the one who leads (not to be shown)

**The day before**
1. A test server with https, never the real one (`docs/DEMO.md`, « The company of the test »). Set the password, and the number of the round to `1`.
2. The phone app on a real Android phone: `hydra_v0/docs/TEST-VERSION.md`. Battery full, camera and position allowed.
3. Print the three pages and the table.

**Before each person**: write the next number in `HYDRA_DEMO_TEST`, start the server again, wait for « round N is ready » in its log. On the phone, leave the account of the person before. Each person finds the same first morning.

| Person | What you prepare | Where he sits |
|---|---|---|
| Chef de chantier | The phone, signed in as `chef.essai@demo.hydra.tn`, on the page « Bonjour Chef » | Outside if possible. Any hole or wall is a good photo: **no faces** |
| Bureau | A computer, signed in as `bureau.essai@demo.hydra.tn`, on « Accueil » | At a table |
| Sous-traitant | The phone, signed out. On your computer, as `gerant.essai@demo.hydra.tn`: « Sous-traitants », « Accès au téléphone », « Nouveau code ». It is good once, for 15 minutes: make it when he sits down | Anywhere |

**During the test**
- Say only: « Lisez la page, faites les tâches dans l'ordre, dites tout haut ce que vous cherchez. » Then be silent. Do not show, do not point, do not say « presque ».
- Start the watch when he has read the task, stop it when he says « c'est fait ».
- After **3 minutes** on one task, or if he asks twice: write where he stopped, show him the way, go to the next one. That task is « avec aide ».
- Write his words, not yours. Write a code (C1, B1, S1), never his real name.
- At the end, one question: « Qu'est-ce qui vous a gêné le plus ? »

**What is right**

| Task | Right when | Touches at least |
|---|---|---|
| Chef 1 | « Mes envois » shows « Travail · Conduite principale, Tranchée » with a photo, and the office reads « de P6 à P7 » | 7 |
| Chef 2 | « Équipe · 6 personnes » is sent | 3 |
| Chef 3 | « Eau dans la tranchée » is sent, and the switch « Le travail est arrêté » was on | 5 |
| Chef 4 | « Ciment sac 50 kg · 30 U » is sent | 6 |
| Chef 5 | From « Corriger », not as a new one: « Travail · Conduite principale, Pose » is « Au bureau », and the office reads « de P2 à P2 + 30 m » | 7 |
| Bureau 1 | « Morceau accepté », 54 M3, done by Terrassement Essai | 4 |
| Bureau 2 | « Refusée : Photo illisible » | 3 |
| Bureau 3 | He says **300 m** (sur 900) | 1 |
| Bureau 4 | « Brouillon préparé », + 108 M3 (+ 54 M3 if task 1 was not done) | 2 |
| Bureau 5 | He says **1 470,040 DT** | 1 |
| Sous-traitant 1 | « Bonjour Chef » and « Terrassement Essai » are on his phone | 12 |
| Sous-traitant 2 | He says **1 470,04 DT** | 1 |
| Sous-traitant 3 | « Attend le oui du chef de chantier », 3 workers | 5 |
| Sous-traitant 4 | « Panne d'engin » is sent | 3 |
| Sous-traitant 5 | He says: the number was not right | 0 |

**How to read the result**: a task is good when the person did it alone in less than 3 minutes. Any place where two people stop is corrected before anything new is built (T342). With three people, one stop is already worth a look.

## Page 1: chef de chantier

**Votre chantier : une conduite d'eau. Vous avez le téléphone. Il n'y a pas de mauvaise réponse : c'est l'application que nous essayons, pas vous. Faites les tâches dans l'ordre. Dites « c'est fait » après chacune.**

1. **La tranchée est arrivée au point P7** sur la conduite principale. Dites-le au bureau, avec une photo.
2. **Votre équipe est la même qu'hier.** Dites qui est là aujourd'hui.
3. **Il y a de l'eau dans la tranchée et le travail est arrêté.** Prévenez le bureau, avec une photo.
4. **Il vous faut 30 sacs de ciment.** Demandez-les.
5. **Le bureau a refusé une pose que vous avez envoyée hier.** Trouvez pourquoi, et corrigez.

<div dir="rtl">

**رئيس الحظيرة** (مسودة، يجب أن يقرأها شخص)

**حظيرتكم: قناة ماء. الهاتف معكم. لا توجد إجابة خاطئة: نحن نجرّب التطبيق، لا نجرّبكم. قوموا بالمهام بالترتيب، وقولوا «انتهيت» بعد كل واحدة.**

1. **وصل الحفر إلى النقطة P7** في القناة الرئيسية. أخبروا المكتب، مع صورة.
2. **فريقكم هو نفس فريق أمس.** قولوا من الحاضر اليوم.
3. **يوجد ماء في الخندق والأشغال متوقفة.** أخبروا المكتب، مع صورة.
4. **تحتاجون إلى 30 كيس إسمنت.** اطلبوها.
5. **رفض المكتب عملية وضع أنابيب أرسلتموها أمس.** ابحثوا عن السبب، وصحّحوا.

</div>

## Page 2: bureau

**Vous suivez le chantier « Conduite d'eau Essai » depuis le bureau. Vous avez l'ordinateur. Il n'y a pas de mauvaise réponse : c'est HYDRA que nous essayons, pas vous. Faites les tâches dans l'ordre. Dites « c'est fait » après chacune.**

1. **Le chef a envoyé une tranchée hier**, du point P5 au point P6. Elle est juste. Acceptez-la.
2. **Il a aussi envoyé une pose**, du point P1 au point P2. Regardez sa photo : on ne voit rien. Refusez, et dites pourquoi.
3. **Le patron demande : « Combien de mètres de tranchée sont faits ? »** Trouvez le chiffre et dites-le.
4. **C'est la fin du mois.** Préparez l'attachement du sous-traitant Terrassement Essai. Un brouillon suffit, ne validez rien.
5. **Le sous-traitant téléphone : « Combien me devez-vous encore ? »** Trouvez le chiffre et dites-le.

<div dir="rtl">

**المكتب** (مسودة، يجب أن يقرأها شخص)

**تتابعون الحظيرة «Conduite d'eau Essai» من المكتب. الحاسوب أمامكم. لا توجد إجابة خاطئة: نحن نجرّب HYDRA، لا نجرّبكم. قوموا بالمهام بالترتيب، وقولوا «انتهيت» بعد كل واحدة.**

1. **أرسل رئيس الحظيرة أمس حفر خندق**، من النقطة P5 إلى النقطة P6. هو صحيح. اقبلوه.
2. **أرسل أيضا وضع أنابيب**، من النقطة P1 إلى النقطة P2. انظروا إلى الصورة: لا يظهر شيء. ارفضوه، وقولوا لماذا.
3. **يسأل المدير: «كم مترا من الخندق أُنجز؟»** ابحثوا عن الرقم وقولوه.
4. **انتهى الشهر.** حضّروا كشف أشغال المقاول من الباطن Terrassement Essai. تكفي مسودة، لا تصادقوا على شيء.
5. **يتصل المقاول من الباطن: «كم بقي لي عندكم؟»** ابحثوا عن الرقم وقولوه.

</div>

## Page 3: sous-traitant

**Vous posez la conduite pour l'entreprise. Vous avez le téléphone. Il n'y a pas de mauvaise réponse : c'est l'application que nous essayons, pas vous. Faites les tâches dans l'ordre. Dites « c'est fait » après chacune.**

1. **Le bureau vous donne un code de 10 chiffres.** Entrez dans l'application avec ce code.
2. **Combien l'entreprise doit-elle encore vous payer ?** Trouvez le chiffre et dites-le.
3. **Aujourd'hui vous avez 3 manœuvres.** Dites-le au chef de chantier.
4. **Votre engin est en panne.** Prévenez le chef de chantier.
5. **Hier, le chef de chantier a refusé votre équipe.** Dites pourquoi.

<div dir="rtl">

**المقاول من الباطن** (مسودة، يجب أن يقرأها شخص)

**أنتم تضعون القناة لحساب الشركة. الهاتف معكم. لا توجد إجابة خاطئة: نحن نجرّب التطبيق، لا نجرّبكم. قوموا بالمهام بالترتيب، وقولوا «انتهيت» بعد كل واحدة.**

1. **يعطيكم المكتب رمزا فيه 10 أرقام.** ادخلوا إلى التطبيق بهذا الرمز.
2. **كم بقي لكم عند الشركة؟** ابحثوا عن الرقم وقولوه.
3. **معكم اليوم 3 عمّال.** أخبروا رئيس الحظيرة.
4. **آلتكم معطّلة.** أخبروا رئيس الحظيرة.
5. **رفض رئيس الحظيرة أمس فريقكم.** قولوا لماذا.

</div>

## Table to fill in

Code of the person: ______  Role: ______________  Date: ____________  Phone or computer: ______________  Language used: ______________

| Task | Time (min:s) | Alone, with help, or not done | Where the person stopped (which page, which button) | What they said, in their words |
|---|---|---|---|---|
| 1 | | | | |
| 2 | | | | |
| 3 | | | | |
| 4 | | | | |
| 5 | | | | |

« Qu'est-ce qui vous a gêné le plus ? » ______________________________________________

## Played by us on 01/01/2027, before any real person

All fifteen are possible and give the results above. The office: a real browser at 1440 and 390 px (`frontend/e2e/stories/418-three-people.mjs`). The phone: the real screens and the real outbox of the app on a real server, 390 px,
with a false camera and position (`hydra_v0/testing/live/play.dart`). **Not a real phone, and no time of a person: a program does not hesitate.** That is what the test is for.

Places to watch, because we expect a stop there. Nothing was changed for them: the three people decide.
- **Sous-traitant 1**: one box takes his 10 digits and the 8 digits of the company since T435. Watch if he finds « Taper les chiffres ».
- **Chef 5**: the phone knows that the refused « Travail » is a pose only by the words of the office; he chooses the line and the step again. On the phone that sent it, they are already filled in.
- **Bureau 1**: since T436 the entry opens directly on the piece of work with all its articles. Watch if the person looks at the photo before « Accepter ».
- **Bureau 4**: « Jusqu'au » is the last day of the month before. In the first days of a month, the trench of yesterday is after it: the page shows + 54 M3 until the person writes the date of today. Do the test after the 3rd of the month, or tell the person.
- **Bureau 5**: « 1 470,040 » is what is left on what was validated. The 108 m³ of the draft are not in it.
