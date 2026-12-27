# Review: traces, documents, tickets (27/12/2026)

Tested in the real app (commit 6b06a017, demo data, invented names) as gérant, finance, conducteur and chef de
chantier, on a computer and at 375 px. Compared with Procore, Autodesk, Odoo, Fieldwire and PlanRadar, from their public help pages.
This file proposes; it changes no code. « New » = no task in `TASKS.md` yet: the owner decides and gives the number.

## 1. The answer in short

- **Traces: the base is stronger than the screens.** The database keeps before and after for nearly every change, and the
  app cannot change or erase it. But the « Journal d'activité » often does not say *which* paper or person.
- **Documents: the weakest part.** The window promises plans, iPhone photos and 50 Mo, then refuses them. A deleted
  document cannot come back from any screen.
- **Tickets: good to create, bad to follow.** Six taps with a photo on a phone. Then nobody is named, nobody is told, and the
  gérant can neither give the ticket to somebody nor solve it.
- **WhatsApp:** today HYDRA adds work for problems, because after the ticket the chef must still call somebody.

## 2. Problems, ranked

### Blocks the work

| # | Problem | Steps | Where to change | Task |
|---|---|---|---|---|
| B1 | **A ticket cannot be given to anybody after it is created.** The home page says « À confier à quelqu'un » but no button does it. The gérant sees one action: « Annuler le signalement ». | Chef: Problème, photo, Enregistrer. Gérant: open it. | `features/tickets/ticket-detail.component.*`, `ticket/TicketService` (`actions`, `requireAssigneeOrCreator`) | new |
| B2 | **Someone leaves, their tickets stay stuck.** The window says « ne tient ni caisse ni avance » and is silent about 2 open tickets. Afterwards the gérant can only cancel them. | Personnes, Conducteur Travaux, Sécurité, Désactiver. Open « Tractopelle en panne ». | `features/users/leave-dialog.component.ts`, the list of what a person still holds | new (near T308) |
| B3 | **Plans and iPhone photos are refused.** DWG, HEIC and a 25 Mo PDF: « Fichier invalide ». The same window promises them, « 50 Mo max », and the server accepts them. | Dossiers, Technique, Plans, Téléverser, `Plan masse.dwg`. | `features/document/documents.component.ts:214` `validateFile`: delete the list and the 20 Mo; keep the server's rule (`FileTypes`) | T307, do this line first |

### Wrong or misleading

| # | Problem | Steps | Where to change | Task |
|---|---|---|---|---|
| W1 | **The journal says « Document supprimé » without which document.** The same dash for « Rôle modifié », « Rôles modifiés », « Signalement : état changé », « Document lié ». The side panel adds nothing and has no link. | Delete a document. Réglages, Plus, Journal, click the line. | `DocumentService:427`, `TicketService:326` and `:378` (details are null), `RoleService:179`, `audit/JournalWords`, `features/audit/audit.component.ts` | new |
| W2 | **The journal search misses the payment.** The box says « numéro, nom… ». « OP-2026-0009 » and « Plan regard R12 » give 0 line; both exist. | Journal, type the number. | `audit/JournalQuery:74` searches only the details; write number and title in them, or join the record | new |
| W3 | **Nobody is told about a ticket or an answer.** The gérant answers on the ticket: the chef's home page does not change and no message leaves. | Gérant: « Votre message », Envoyer. Chef: Accueil. | `notice/PushQuery`, `home/HomeQuery` | new |
| W4 | **A deleted document is gone for the user.** The window says it honestly: « Aucun écran ne permet de les remettre ». Its page then says « introuvable ou accès refusé ». The file and history are still in the database. | Open a document, Supprimer. | `DocumentService.softDelete`, a filter « Supprimés » in the register, « Remettre » | T309, restore is new |
| W5 | **An empty list that is not empty.** Finance reads « Aucun document dans ce chantier » while there are 19. It must say « Vous n'avez accès à aucun dossier de ce chantier ». | Finance: register of the first chantier. | `features/document/register.component.ts:28`, a count from the server | T303 for the rights, words new |
| W6 | **A photo becomes the next revision of a PDF plan, with no question.** Two people adding a file at once is safe (Rev.B and Rev.C), but neither learns about the other. | Nouvelle révision on a PDF, choose a .jpg. | `document-detail.component.ts` `onRevFile`: one question when the kind changes | new |
| W7 | **The history of rights shows things that did not happen.** Adding one role writes « Suppression Mécanicien », « Création Mécanicien », « Création Magasinier ». Removing one right of a role writes 5 lines. | Personnes, Rôles, tick one role. Open Historique. | The two services that delete all and write all again: write only the difference | new |
| W8 | **The person who solves a problem can also close it.** « Vérifier et clore » is offered to the chef who has just solved it. Only a « réserve » asks for two people. | Chef: Marquer résolu. | `ticket/TicketService`; same named checker as site work | near T315 |
| W9 | **Opening or downloading a file leaves no line**, and `historique.md` §5 says that it does. | Télécharger: the journal has the same number of lines. | Correct the sentence now. Trace only the folders of contracts, money and people, not every photo | new |
| W10 | **Two lists of kinds of problem.** The ticket form has seven fixed kinds, without leak or water. The company list, which the owner can edit, already has « Eau dans la tranchée », « Tuyau abîmé », « Rocher » and is used by the map and the voices. | Accueil, Problème. | `ticket/TicketType:20` should read `guard/CompanyLists` `PROBLEM_KINDS`; add « Fuite » there | new |
| W11 | **« Le dossier » of a payment says « Validée » for the invoice with no name.** Seen on demo data, which HYDRA wrote itself; check with an invoice validated on the screen. | Paiement, Le dossier. | `dossier` | to check |

### Annoying

| # | Problem | Where | Task |
|---|---|---|---|
| A1 | Adding a document asks title and type first; without them the chosen file is lost. The real button is grey and small; on a phone it leaves the screen. | `documents.component.*` | T307 |
| A2 | English or internal words: « Pending », « KB », « Tags », « Ticket », « auto : bump suivant », « Métadonnées », « OWNER », « FINANCE », « Voir le workflow ». | document and payment pages | T321 |
| A3 | The table of revisions does not say who added the file. The database knows. | `document-detail.component.html` | T309 |
| A4 | The company's file name is replaced; the original name is not shown. | revisions | new, small |
| A5 | Three pages for « what happened »: Journal d'activité, Journal des événements, À regarder. The second says only « Signalement », without its title. | `features/events` | new: hide it from the menu |
| A6 | A closed ticket has no « Rouvrir ». It still accepts messages, which nobody will read. | `TicketService` | new |
| A7 | « Retirer » is shown under the photos of other people and on closed tickets; the server refuses it (read in the code). | `ticket-photos.component.ts:24` | new, small |
| A8 | Same thing, three names: « Problème », « Signalement », « Ticket ». | menus, back link | T321 |
| A9 | A person without the right to the Journal is sent back to the home page without a word. | routes | T320 |
| A10 | Files are added one at a time. | `documents.component` | new, after T307 |
| A11 | On the page of a person, the tab « Activité » says « Aucune activité récente » although their roles have just changed. It means « what this person did »: say so. | `features/users` | new, small |

## 3. Actions and their trace

« Before → after » = the line « Historique » at the bottom of the page. « Journal » = « Journal d'activité ».

| Action | Who and when | Before → after | The journal says which one | Verdict |
|---|---|---|---|---|
| Payment: created, sent, approved, posted | yes | yes | not by its number (W2) | good: the page and « Le dossier » tell it in one click |
| Payment cancelled or reversed | yes | yes | not tried | never erased, only reversed (read in the code) |
| Delivery received | yes | yes | not tried | good |
| Stock movement | yes | recorded, **shown nowhere** | partly | to improve |
| Document added, new revision | yes | yes | number for the first file, only « Rev.C » for the next | to improve |
| Document deleted | yes | recorded, page gone | **no** | wrong (W1, W4) |
| Document linked to a ticket | yes | yes | **no** | to improve |
| Document opened or downloaded | **no** | — | — | W9 |
| Excel export of a list | **no** | — | — | to decide; the full take-out of the data is traced |
| Ticket created | yes | yes | title | good |
| Ticket solved, closed, cancelled | yes | yes, and in « Échanges et étapes » | **no** | the page is good, the journal is not |
| Message on a ticket | yes, on the ticket | — | — | good |
| Roles of a person | yes | yes, with false lines (W7) | **no** | to improve |
| Rights of a role | yes | yes, with false lines (W7) | **no** | to improve |
| Rights of a folder | yes | recorded, **shown nowhere** | **no** (read in the code) | wrong: a change of rights must be readable |
| Closing a month, counting a cash box | yes | recorded, **shown nowhere** | yes | to improve |
| Bank statement line, price list line, supplier quote | yes | recorded, **shown nowhere** | partly | later |

**Can somebody change or erase a trace?** Not from the app. The account of the app may only read `change_log` (V61, V106), and a
trigger refuses to change or delete `event_log` (V1). Read in the migrations; the local test used another database account, so this
was not tried live. A sound erased by its delay leaves the line « Son supprimé ».

## 4. What the others do

| Subject | They do | Copy? |
|---|---|---|
| Deleted file | [Procore](https://support.procore.com/faq/what-is-procores-recycle-bin): a recycle bin, who and when, an administrator puts it back. [Autodesk](https://help.autodesk.com/cloudhelp/ENU/Docs-Files/files/file-folder-actions/Delete_Files_Docs.html): deleted files can be restored. | **Yes**: a filter « Supprimés » and « Remettre ». No new module. |
| Trash that empties itself | [Odoo](https://www.odoo.com/documentation/19.0/applications/productivity/documents.html): erased after 30 days | **No**: a contract may be asked for years later. |
| Same file again | [Procore](https://support.procore.com/products/online/user-guide/project-level/documents/tutorials/upload-files-or-folders-to-the-project-level-documents-tool): several files dropped at once; same name can become a new version | **Yes**, after T307. |
| One thread per record | [Odoo](https://www.odoo.com/documentation/19.0/applications/productivity/discuss/chatter.html): changes, messages and followers in one place | **The idea**: « Échanges et étapes » does it. Tell the people concerned; no list of followers to manage. |
| Ticket from a photo | [Fieldwire](https://help.fieldwire.com/hc/en-us/articles/360017420132): photo becomes a task, a named person is told | **Yes**: « Pour qui ? » on the first screen, one tap, optional. |
| Late ticket | [Procore](https://v2.support.procore.com/product-manuals/punch-list-ios/tutorials/notify-assignees-of-punch-items-ios): e-mail to the person, reminders each day | **Partly**: one line on the home page. No daily e-mail: people stop reading. |
| Ticket journal | [PlanRadar](https://help.planradar.com/hc/en-gb/articles/13257536007069-Track-Activity-on-a-Ticket-in-the-Journal): each change, comment and reading | Changes: already there. **No** reading receipts: it feels like watching people. |
| Closing by itself | [Odoo](https://www.odoo.com/documentation/19.0/applications/services/helpdesk/advanced/close_tickets.html): closed after days without news | **No**: a leak does not repair itself. |
| Log of the project | [Autodesk](https://help.autodesk.com/cloudhelp/ENU/Docs-Admin/files/project-administration/project-activity-log/Project_Admin_Activity_Log_FAQs.html): who, what, when, limited in time | HYDRA keeps more. Copy only « which file ». |

## 5. Best target design

No new module, no new page. Three screens change.

1. **One ticket has one person.** On the ticket: « Confier à… » for the gérant, the conducteur and whoever has « Peut assigner les
   signalements ». The new person sees it in « À faire ». The gérant can also solve and reopen. When somebody leaves, the window
   lists their tickets with « Tout confier à… ».
2. **An answer reaches the person.** A message on my ticket is one line in « À faire », until I open it. The phone message already
   used for urgent voices may follow, once the three people ask for it.
3. **The document comes first.** Choose the file, HYDRA fills the title from its name and the type from its folder, one button
   « Ajouter ». Then « Remettre » for a deleted document.
4. **The journal answers « which one? ».** Each line has the number and title, and « Ouvrir ». A change shows « avant → après », as « Historique » does.
5. **WhatsApp stays.** « Dire » and « Ajouter une voix WhatsApp » are the right way in. What makes people come back is the answer.

**Order:** B3 (a few lines), B1 with B2, W1 with W2, W3, W4. The rest waits until three people have tried it (T231).

## 6. Not tested

A real phone and its camera, the microphone, a real WhatsApp voice, the phone messages, e-mails, the answer to a letter, a
slow network, several hundred documents. « Who sees what » and the creation of a chantier are in other reviews.
