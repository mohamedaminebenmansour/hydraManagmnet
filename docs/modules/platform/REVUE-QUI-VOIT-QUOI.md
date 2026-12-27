# Review: who can see and do what (company, people, roles, sign-in, support)

27/12/2026, claude account2, branch `claude/review-who-sees-what-ce8d1b`. Nothing in the application was changed.
Tested on the real app on a local PC, with invented people only: company SOC-A started from an empty database (gérant and about fifteen people), and
the demo company beside it (16 jobs). Security points are never written in the repository: the owner receives them directly.

## 1. The answer in short
- **The locks are good, the explanation is weak.** The server refuses what it must refuse. But the gérant has no screen that says
  « this person sees this » or « these people see the money of this chantier ».
- **Two screens are really broken:** the panel of a person on a phone, and the table of folder rights at 1280 px.
- **One screen says something false:** the list of people counts the chantiers a person was added to, not those the person sees.
- **Best repair:** one tab « Ce qu'il voit » in the panel of a person, and one list « Qui voit l'argent » in the team of a chantier.
  Both read the rights that exist already. No new right, no new module.

## 2. What was tried and works (keep)
| Tried | Result |
|---|---|
| Every read address without id, 271 addresses × 16 jobs | same answer as `wrong-person/doors.txt`; the 7 differences are the gérant alone and are owner addresses |
| 85 addresses with a real id, asked by each job | nobody opened an address outside the written list |
| The same 85, and payment, invoice, order, document, person, asked by the gérant of the other company | nothing of the other company came back; people of the other company are not found |
| 56 pages typed in the address bar × 16 jobs | the page opens, or the person goes home with a message |
| Every link of the menu × 16 jobs | no link leads to a refused page |
| Dashboard of a chantier for a chef, a magasinier | the page opens and every amount is empty |
| Invitation by e-mail, first sign-in | nothing opens before the person has chosen a password |
| Lost password | same answer for a known and an unknown address; link works once; open sessions are closed |
| Second step | password alone opens nothing; wrong code refused; right code accepted; the gérant can reset it |
| Change of job, blocked person | the open session stops at once |
| Person who holds a cash box | HYDRA says how much must be counted and handed over before the person leaves |
| Support by code | reads only, only the chosen role; closed at once by the gérant, who then sees what was read |

Not tried: a real phone and its code, a real mail server, the 52 addresses with an id for which the invented data has no example,
the roles Qualité and HSE by hand (read in the code only), many people at the same time.

## 3. Who sees what: job by screen
✓ sees · – refused · « his » = only the chantiers he is in. This is what was **seen**, equal to the written list. The last column is the advice.

| Job | Chantiers | Bank accounts page | Cash and payments | Supplier invoices | Client prices | Purchase prices | People and roles | Advice on the default |
|---|---|---|---|---|---|---|---|---|
| Gérant | all | ✓ | ✓ | ✓ | ✓ | ✓ | ✓ | keep |
| Direction | all | ✓ | ✓ | ✓ | ✓ | ✓ | – | keep |
| Finance | all | ✓ | ✓ | ✓ | ✓ | ✓ | – | keep; folders: T303 |
| Comptable externe | all | – | ✓ | ✓ | ✓ | ✓ | – | ask the gérant once: all chantiers, or the closed months only? He also reads the journal |
| Chef de projet | his | – | ✓ | ✓ | ✓ | ✓ | – | keep |
| Conducteur | his | – | ✓ | – | ✓ | ✓ | – | give « télécharger les documents » (T303): the métreur has it, he does not |
| Chef de chantier | his | – | – | – | – | – | – | right for money; plans: T303 |
| Chef d'équipe | his | – | – | – | – | – | – | keep |
| Magasinier | his | – | – | – | – | – | – | right for money; delivery notes: T303 |
| Mécanicien | all | – | – | – | – | – | – | keep (machines move) |
| Acheteur | all | – | – | ✓ | – | ✓ | – | keep |
| Métreur | his | – | – | – | ✓ | – | – | keep |
| Ingénieur d'études | his | – | – | – | – | – | – | ask the three people (T231): he may need the bordereau with prices |
| Contrôle documentaire | his | – | – | – | – | – | – | keep |
| Bureau | all | – | – | – | ✓ | ✓ | – | too wide for a secretary: client prices off by default, the gérant can turn them on |
| Sous-traitant | his | – | – | – | – | – | – | keep |

HYDRA has no salary screen. Hours are seen without money by the field jobs.
Folders by role are not repeated here: `docs/modules/project/PARCOURS-NOUVEAU-CHANTIER.md` §3 (branch `claude/review-new-site-a-to-z-056d90`) and T303.

## 4. The two questions of the gérant
| Question | Clicks today | Does he get the answer? |
|---|---|---|
| « What can this person see? » | 4 clicks to read the name of the role (Réglages, Personnes, the person, Rôles), then 4 more to the page of the role (Réglages, Plus, Rôles, the role) and 71 ticks to read; folders are in a third place, one page per folder | **No.** Two roles are never added up, and the chantiers shown are not all those the person sees |
| « Who can see the money of this chantier? » | 3 clicks to the team (Chantiers, the chantier, Équipe), 4 clicks to « Qui peut faire quoi », then the people of each role one by one | **No.** The team page says « and the roles that see all chantiers » without a name |

Target: 3 clicks and one sentence for the first, 3 clicks and one list for the second.

## 5. Problems, the worst first
« new » = no T number exists yet.

### 1. Nobody can read what a person sees → new
Steps: Réglages › Personnes › a person: five tabs (Profil, Rôles, Chantiers, Activité, Sécurité), none says what the person sees.
Change: `frontend/src/app/features/users/user-panel.component.*`, `backend/src/main/java/tn/hydra/user/UserService.java`.
Best design: first tab « Ce qu'il voit », seven lines with ✓ or –: chantiers, client prices, purchase prices, payments, bank, documents,
people. Under each line, the role that gives it. « Voir comme… » (`docs/product/ROLES-AND-ACCESS.md` §6) comes later, if people still ask.

### 2. Nobody can read who sees the money of a chantier → new
Steps: Chantiers › a chantier › Équipe.
Change: the team tab of the chantier and one read address beside its members.
Best design: a short block « Qui voit l'argent de ce chantier » with the names, those of the team and those who see all chantiers.

### 3. The list of people says a false number of chantiers → new
Steps: Personnes: Gérant « 0 » ; a buyer without a team « Sans chantier » ; the demo buyer « 1 », and this buyer opens 2.
« Mon compte » tells the buyer « Aucun chantier assigné ».
Change: `UserService.userStatus` and `projectCount`; `users.component.html`; `my-account.component.html`.
Best design: a role with all chantiers shows « Tous ». « Sans chantier » stays for a person who really sees none: it is then a useful alarm.

### 4. The panel of a person is cut on a phone → new
Steps: 375 px, Personnes, touch a person: the panel is 560 px wide, its left half and its closing cross are outside the screen.
Change: `user-panel.component.html:2` (`min(560px, 100vw)`). One line, and one test at 375 px.

### 5. The folder rights cannot be read at 1280 px → T303
Steps: Entreprise › Dossiers: the ticks « Voir » cover the names of the roles, « Supprimer » is cut, the page scrolls sideways.
Change: `folder-defaults.component.ts:91`: five columns of 92 px beside two menus leave nothing for the name.
Best design: name of the role on its own line, as the screen already does under 900 px; the limit must follow the width of the box, not of the window.

### 6. A warning in English at the most serious moment → T321
Steps: a person with Finance, add Achat, Enregistrer: « The person who buys cannot be the person who pays. »
Change: the sentences written by `V2__seed.sql` and `V14__company_roles_and_folder_permissions.sql`, by a new migration.
Best design: « La même personne achèterait et paierait. Donnez un des deux rôles à quelqu'un d'autre, ou écrivez pourquoi. »

### 7. « Nouvel utilisateur » forgets the chantier → new; phone and « Fonction » not kept → T308
Steps: Personnes › Nouvel utilisateur: 18 roles in one block, no chantier asked. A new chef de chantier then opens an empty HYDRA.
Best design: name, e-mail or phone, one job (six usual ones, « Autres » for the rest), « Quels chantiers ? », then one sentence: « Il verra … ».

### 8. The page of a role is a wall → T322
Steps: Rôles › Chef de chantier: 71 grey ticks, 2,769 px high, with the words « Système » and « Permissions ».
Change: `frontend/src/app/features/roles/role-detail.component.*`.
Best design: first what the role **can** do, in seven lines; « Changer » opens the ticks, group by group.

### 9. « Copier un rôle » does not copy its folders → new
The folder rights are kept by role code, so the copy starts without them and people lose their folders without a message.
Change: `RoleService` (copy), folder rights of the company. Best design: copy them, and say it.

### 10. Three ticks change nothing → new
`DOCUMENT_APPROVE`, `FOLDER_GRANT`, `PROJECT_ADMIN` are shown, and neither the server nor a screen asks for them. Hide them until something does.

### 11. A refused page sends the person home → T320
The message exists now (« Page non accessible »), but it closes, and it names « Réglages, Utilisateurs » while the tab is « Personnes ».
Best design: stay on a calm page: « Cette page n'est pas dans vos droits », who can give the right, and a button « Accueil ».

### 12. The team calls almost everybody « Ingénieur » → T304
The buyer, the chef d'équipe and Finance are « Ingénieur · dépose des documents ». Show the job of the person, not this old word.

### 13. A person who left can only be blocked → T308
Keep « blocked » for the history, and take the person out of the list by default (« Partis »). Never a real deletion.

### 14. « Devis » asks for something the Bureau may not read → new
Steps: Bureau, Achats › Devis: the page opens, the list of suppliers is refused in silence, the choice stays empty.
Best design: do not ask when the right is missing, and say « Demandez à l'acheteur ».

### 15. Small ones
- The support page chooses « Finance » alone: choose nothing, the gérant decides (new).
- The second step is « Chacun choisit »: propose « Obligatoire pour l'argent et l'administration » in « Mise en route » (new).
- Three names for one thing: « Personnes », « Utilisateurs », « Rôles et accès » (T321). Keep « Personnes » and « Rôles ».
- « Mot de passe oublié » and « Première connexion » have another look than the sign-in page: another colour makes people doubt (new).
- `docs/DEMO.md`: the demo data cannot be written by the restricted database user; say that it needs the owner's connection (new).

## 6. Best target design
1. **One person = one job + some chantiers.** A second job is an exception that is written and seen.
2. **Six usual jobs first**, the others behind « Autres ». The company can still change everything.
3. **Every giving of a right ends with one sentence**: « Il verra : 2 chantiers, les prix du client. Il ne verra pas : la banque. »
4. **The same seven lines everywhere** (person, role, chantier, « Mon compte »): the gérant learns them once.
5. **A person who left is archived**, never erased.

Compared with others (public help pages, 27/12/2026):
- Copy: Buildertrend shows its ready roles side by side and archives a person who left without losing the history
  (<https://buildertrend.com/help-article/internal-users-overview/>); Autodesk asks company, role and access when inviting
  (<https://help.autodesk.com/cloudhelp/ENG/Docs-Admin/files/hub-administration/Manage_Account_Members.html>); Odoo archives too
  (<https://www.odoo.com/documentation/19.0/applications/general/users.html>).
- Do not copy: Procore's level for each tool with templates for each project
  (<https://support.procore.com/products/online/user-guide/project-level/directory/permissions>). It fits a company with an administrator, not one with fifteen people.
- Fieldwire: its help pages could not be opened, so it is not used here.

## 7. Order advised
Before the three people try (T231): 4, 5, 6, 3 (small), then 1 and 7. After they tried: 2, 8, 11 to 15.
No new right, no new role, no new module before the real month (`docs/product/ROAD-9.md`).
