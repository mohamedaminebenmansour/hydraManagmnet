# Five reports the owner received: what they are worth

28/12/2026. Documents only, no code changed. Code read on `main` at `b91a5fc0`.
The five files stay on the owner's computer; they are not copied here.

## 1. Verdict
**Do not decide anything from these reports.** They look long and expert. They are almost empty.

| Checked | Found |
|---|---|
| 125 pages of text in five files | **Two different paragraphs.** Only the title of the page changes |
| Fieldwire, Buildertrend, Autodesk, Procore | The same paragraph and the **same six pictures** in all four. No screen of any of these apps |
| « Screenshot evidence, live product » | Drawings of « ConstructIQ », a made-up looking example. We found no proof that it is a real product |
| « Score 9.2 / 10 », « 15 minutes saved », « support tickets −61 % » | No method, no source |
| « Deep search 2026 » | No link in the text |

The page « Mobile app offline » says the same words as the page « Client portal ». So they cannot tell which app is better at what.

## 2. What is still useful
One picture shows ten small rules. They are common professional rules, and they are right. Checked in HYDRA:

| Rule | HYDRA today |
|---|---|
| Main button in the same place | Rule exists (DP-06); the place is not written |
| Label above the field | Rule in the pieces; not counted again here |
| An error says what to do | Rule exists (DP-13) |
| **« Back » returns to the same line** | **To test.** The shell leaves the browser's own « back » alone, but a « Retour » button that is a link starts the page at its top |
| Show the step (2 of 4) | `hydra-chain` |
| Selected looks selected | Done in the pieces |
| Delete far from save | One `danger` style, with a written reason |
| Empty page helps | `hydra-empty` |
| **A grey button says why** | **Missing**, see §3 |
| Short lines of text | Small gain |

From the approval picture: the amount inside the button, who has approved, who is next, and « 4 depuis plus de 48 h » beside « 18 en attente ». HYDRA already chose the first three. The fourth is worth taking: **a number that waits must say since when.**

**Not taken from the pictures**
- « Maximum 3 colours »: HYDRA needs four state colours. The rule is one meaning per colour.
- « One click approve » for any amount: right only when the checks are green and the result is shown.
- Green main button: green means « good » here; blue means « press ».
- The state written twice in the same line.

## 3. The one gap worth fixing
`hydra-button` can be grey, but it has **no way to say why**. In 43 places a button is grey because something is missing (a file, a name, a reason of three letters). The person sees « Envoyer à vérifier » in grey and does not know what to do.

**Proposal**: one new input, `why`, written under the button: « Ajoutez la photo du bon ». Never only on hover: a finger has no hover.
If the word is not given, a test refuses the grey button **in changed files only**, so old pages do not block work.

| Grey now | Words to show |
|---|---|
| « Envoyer à vérifier » | « Il manque la longueur » |
| « Terminer », text shorter than 3 letters | « Écrivez ce qui a été décidé » |
| « Ajouter », no file | « Choisissez un fichier » |

Small work, one shared file, then page by page. It changes no look, so it does not wait for the test with three people.
For a page with several missing things, better: leave the button blue and show the missing fields when it is pressed.

## 4. The four apps, from real sources
| App | For whom | Price seen on 28/12/2026 | What HYDRA learns |
|---|---|---|---|
| **Fieldwire** | Site teams | Free: 5 people, 3 projects, 100 sheets. Then 39, 64, 89 $ per person a month, paid by year [1] | The task sits **on the plan**, with its photo; made without network, sent later [2] |
| **Buildertrend** | House builders | No price on its page; people and projects unlimited [3] | Client space beside the work |
| **Procore** | Large builders | On quote, by yearly volume of work; people unlimited [4] | « Ball in court »: one person holds the next act, and it moves by itself after an answer [5] |
| **Forma Build** (Autodesk Build until March 2026 [6]) | Teams with 3D models | Not confirmed | Little: our companies work with paper plans |

The report's prices « about 499 $ » (Buildertrend) and « about 100 $ » (Autodesk) were **not confirmed**.

**Three lessons**
1. **« Chez qui ? » is the best idea of Procore**, and HYDRA has it: « C'est chez … ». Keep it on every waiting thing.
2. **Do not count people in the price.** Two of the four do not. With a price per person, a company gives HYDRA to three office people, and the site stays on WhatsApp. This is a judgement for the owner's later choice, not a proof.
3. **Being large is their weakness.** Procore users praise it, and also report limited offline work, fewer functions on the phone and confusing rights [7]. HYDRA wins by being short, not by having everything they have.

What they do not show on the pages read: caisse, avance, retenue, Tunisian withholding. That is HYDRA's ground (see `docs/plan-metier/08-BENCHMARK-LOGICIELS.md`, which already compares them better than these reports).

## 5. How to spot such a report in one minute
1. Read page 3 and page 14. Same sentences? Close it.
2. Look for a link. No link, no proof.
3. Look for one fact that hurts the product. Nothing bad is specific? It is filler.
4. The picture must show the real app, with its name.

A better request to any AI: « Open the real help pages of Fieldwire. For one task (create a request with a photo), list each press, with the link. Write « not found » when you do not know. »

## 6. Limits
Fieldwire, Buildertrend and Procore prices: official pages read today. The Autodesk page and two help pages did not open. Points 2, 5, 6 and 7 come from search summaries. No app was used by us.
« 43 places » counts written conditions about missing data; a few may have a word beside them already.

[1](https://www.fieldwire.com/pricing/) · [2](https://help.fieldwire.com/hc/en-us/articles/360003458332) · [3](https://buildertrend.com/pricing/) · [4](https://www.procore.com/pricing) · [5](https://v2.support.procore.com/en-ca/product-manuals/rfi-project/tutorials/respond-to-an-rfi) · [6](https://www.autodesk.com/blogs/construction/autodesk-construction-cloud-is-now-forma) · [7](https://www.getapp.com/construction-software/a/procore/reviews/)
