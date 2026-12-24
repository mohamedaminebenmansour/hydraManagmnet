# Pictures on the phone (T140, D262, V141)

A site person who does not read knows a trade and a work by its picture. Owner's yes of 24/12/2026 to the easy design of the phone app.

## 1. Rules
- **IM1: a list of words decides.** `field/WorkPictures` reads the name without capitals and accents. The first word of the name that is in the list gives the picture: « Pose de conduite y compris fouille » shows a pipe, « Fouille pour conduite » shows a digging. No model, no guess (D160); the same name always gives the same picture.
- **IM2: an article whose name says nothing** (« En terrain rocheux ») takes the picture of its series (« Fouilles »). Nothing known: « Autre travail », or « Ouvrier » for a trade.
- **IM3: the company chooses another one** when the rule is wrong, and can take its choice back (« Choisie par HYDRA »). For a trade: « Fiches du jour », « Métiers et engins », « Sur le téléphone ». For an article: its page, « Image sur le téléphone », with the right to change the chantier.
- **IM4: the name of a trade in Arabic and English** comes from the same class, only when the whole name is known: « Soudeur PEHD » is not translated as « Soudeur ». The company writes its own names. Without one, the phone shows the picture and the French name.
- **IM5: the French name stays the key.** The phone sends it back; pictures and other names change nothing in the sheets, the costs and the exports.

## 2. Where
Columns `site_resource.picture`, `name_ar`, `name_en`, `project_article.picture` (null = the rule). `GET`, `PUT /api/projects/{id}/articles/{articleId}/picture`. The phone: `picture` of each article and `tradeLooks` in `GET /api/mobile/start`; `trades` stays for an app of before.
Drawings: `frontend/public/pictures/<name>.svg`, the same as `assets/pictures` of `hydra_v0`. A new picture = the file in both repositories, its name in `WorkPictures`, `PictureName`, `shared/phone-picture.component.ts` and the enum of the app.
Tests: `field/WorkPicturesTest`, `mobile/MobileEntriesTest`, `field/phone-picture.spec.ts`.
