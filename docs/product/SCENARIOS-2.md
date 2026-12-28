# Scenarios of the steps of ROAD-2, played in the real application

Server, database and browser, with an invented company: two chantiers, three subcontractors, one person per role. Each story is a program in `frontend/e2e/stories/`: it can be played again at any time.
« What HYDRA did » is the answer of the application, so it is in French. The faults found, and how they were corrected, are under each table.

To play one: start the server (8080) and the built front (3000) on an empty database, then `PGDATABASE=<name> node e2e/stories/<story>.mjs`. It writes its pictures and a table; `write-table.mjs` puts the table here.

## Step 21 — One full day with the voice (T182)
<!-- 21 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Bureau | adds the WhatsApp voice of ST-1 | Envoyé, pas encore écouté. | OK |
| good | Bureau | one voice, two things: one request and one problem | 40 ML Tube DN 200 ; Panne d'engin : La pelle est en panne | OK |
| good | HYDRA | the request made from the voice of ST-1 is for ST-1 | for ST-1 | OK |
| good | Achat, then approvals | the request becomes an order of 40 ml at 50 | CONFIRMED | OK |
| mistake | Chef de chantier | presses « Recevoir » twice | 1 delivery | OK |
| mistake | Fournisseur | delivers 36, the paper says 40 | the gap is in the list of the buyer: 1 | OK |
| mistake | Chef de chantier | receives 40 when 4 are left | Quantité reçue supérieure à la quantité commandée. Commandé : 40, déjà reçu : 36, cette réception : 40, restant possible : 4. | OK |
| mistake | Fournisseur | invoices 60 ml, 40 were delivered | Tube DN 200 : Facturé 60, reçu 40 : 20 en trop. Écrivez pourquoi la facture est quand même validée. | OK |
| mistake | Bureau | types the invoice FA-11 twice | 409 Cette facture existe déjà : n° FA-11 du 25/12/2026 pour le même fournisseur. Cette facture existe déjà : n° FA-11 du 25/12/2026 pour le même fournisseur. | OK |
| mistake | Finance | presses « Demander le paiement » twice | 1 payment | OK |
| good | Finance, then gérant | the invoice of 2 380 is paid | bank 47620 | OK |
| good | HYDRA | the same amount on every page | to pay 0, out 2380, cost HT 2000 | OK |
| good | Gérant | opens the payment and finds the voice that started it | Message du chantier → Demande du chantier → Commande → Livraison → Livraison → Facture → Paiement | OK |
| good | Comptable externe | opens the same file | the voice is absent and the page says so | OK |
| mistake | Métreur | validates himself the work he wrote | 403 Vous n'avez pas cette permission | OK |
| good | ST-1 | lays 40 ml at 120 with the pipes we gave at 50 | left to pay him 5140.8 | OK |
| mistake | Finance | wants to pay ST-1 in full before anybody decided about the pipes given to him | Reste dû à ce sous-traitant : 5 140,800 TND, puis 0,000 TND. 2 choses données à ce sous-traitant attendent une décision sur son contrat. Déduire laisse moins à payer. | OK |
| good | Chef de projet | deducts the pipes given to ST-1 | given 2000, left to pay 3140.8 | OK |
| good | Finance, then gérant | ST-1 is paid, his account is at zero | left 0, bank 44479.2 | OK |
| good | Chef d'équipe | speaks in HYDRA | Envoyé, pas encore écouté. | OK |
| mistake | Bureau 2 | adds the same voice a second time | already there: true | OK |
| mistake | Bureau and Bureau 2 | open the same voice at the same second | 204 et 409 : Bureau Un s'occupe de ce message depuis le 25/12 à 17:07. Prenez-le à sa place si c'est nécessaire. | OK |
| mistake | Chef d'équipe | the voice cannot be understood: a question goes back, the answer comes on the same message | Écouté par Bureau Un. | OK |
| mistake | Bureau | types 100 valves for 10, withdraws the request, reopens the voice and makes it again | the request of 10 is made | OK |
| mistake | Bureau | chooses the wrong chantier, then corrects | PRJ-A Conduite nord | OK |
| mistake | Bureau | chooses ST-1 on a chantier where he does not work | Ce sous-traitant n'a pas de contrat sur ce chantier. | OK |
| mistake | Nobody | listens for two days, and the listener is absent | late: 1, on the list of the others: true | OK |
| technical | Bureau | sends a sound above 2 MB | Un des messages vocaux dépasse 2 Mo. Demandez-le en plusieurs morceaux. | OK |
| technical | Bureau | sends a file renamed .ogg | « voix.ogg » n'est ni un message vocal ni une photo. | OK |
| technical | Bureau | sends an empty file | Un des fichiers est vide. | OK |
| technical | Bureau | the network stops while sending, then comes back | « Pas envoyé. Pas de connexion internet. Vérifiez le réseau, puis réessayez. » The file stayed on the page, sent once only. | OK |
| technical | Gérant of another company | tries the addresses of the voice, its sound, its file and the request | 404, 404, 404, 404 | OK |
| technical | Chef de chantier of another chantier | tries the addresses of the voice, its sound, its file and the request | 404, 404, 404, 404 | OK |
| technical | Bureau 2 | the sign-in ends while typing | the password is asked over the page, « Il attend le béton pour demain » is still there, 1 call recorded | OK |
| good | Gérant | reads in the history of the voice who did what | 200, 2899 letters | OK |
<!-- /21 -->

**Faults found, all corrected, story played again from the start**

| Fault | Correction |
|---|---|
| « Le dossier » of a payment stopped at the order: the voice and the request were not in it | Two new first steps, the sound can be heard there (DO10) |
| 100 typed for 10: the request could be withdrawn, but the voice was finished and nothing more could be made from it | « Rouvrir » on a finished message, written in the history (VO-16) |
| The sign-in ends while somebody writes: the page « Se connecter » took the place of what was typed | The password is asked over the page; the refused act is then sent once, and nothing is typed again |
| ST-1 could be paid in full while the pipes given to him were not deducted: the page of the payment said only « Reste dû » | It now says that two things wait for a decision (AS2b) |
| « Commandé: 40.000, déjà reçu: 36.000 » | « Commandé : 40, déjà reçu : 36 » |

**Not a fault, checked**: a person of the role Bureau reads the voices of every chantier. The ready role is made for the whole company; a chef de chantier of another chantier gets « not found ».

**Not tried**: a real WhatsApp file from a real telephone (the sounds are made here, in the same format); the share menu of a real Android phone.

## Step 27 — Every address tried by the wrong person (T188)
<!-- 27 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Chef de projet | makes a version of the bordereau of his chantier | 200, « Version 1 » | OK |
| good | Chef de projet | adds an ouvrage on his chantier | Lot commun R1 | OK |
| good | Achat | imports an Excel of articles | the line « Bride DN 200 » is shown before it is saved | OK |
| mistake | Gérant and Chef de projet | approve the same payment at the same second, one of them presses twice | 1 accepted; the others read « Cette étape a déjà été traitée par une autre personne. » | OK |
| mistake | Chef de projet of PRJ-A | deletes an ouvrage of PRJ-B, where he does not work | 404 Chantier introuvable. | OK |
| mistake | Chef de projet of PRJ-A | makes a version of the bordereau of PRJ-B | 404 Chantier introuvable. | OK |
| mistake | Chef de projet of PRJ-A | opens the page of PRJ-B from a link somebody sent him | Chantier introuvable, ou vous ne le voyez pas. | OK |
| mistake | Chef de chantier | types the address of the bank forecast | / | OK |
| mistake | Finance | names who holds the money, which only the gérant and the direction do | 403 Vous n'avez pas cette permission | OK |
| mistake | Gérant | gives a holder to a bank account | 400 Un compte bancaire n'a pas de porteur. | OK |
| mistake | Bureau 2, who left the company | goes on with the page still open | 401 | OK |
| technical | Achat | gives an Excel of 60 KB that becomes 60 MB once opened | Ce fichier Excel a trop de lignes pour HYDRA. Gardez seulement la feuille utile, supprimez les lignes vides du bas, puis réessayez. | OK |
| technical | Achat | gives an Excel of 200 000 lines | 400 Ce fichier Excel a trop de lignes pour HYDRA. Gardez seulement la feuille utile, supprimez les lignes vides du bas, puis réessayez. | OK |
| technical | Achat | gives a text renamed .xlsx | 400 Ce fichier Excel ne peut pas être lu. Enregistrez-le en .xlsx ou en CSV et réessayez. | OK |
| technical | A program | sends words where a file is expected | 415 HYDRA n'a pas reçu ce qu'il attendait. Rechargez la page et choisissez le fichier à nouveau. | OK |
| technical | Somebody | writes « =2+3 » at the start of a label, the gérant opens the export in Excel | 2026-12-25;;ST-1 Terrassement;;'=2+3 Avance ST-1;OUT;VIREMENT;;;700.000;TND;DRAFT;PRJ-A Conduite nord | OK |
| technical | Gérant of another company | tries the addresses of the payment, its dossier, the PDF of the dossier, its bon, the chantier, the bordereau | 404, 404, 404, 404, 404, 404 | OK |
| technical | Chef de chantier of PRJ-B | tries the same addresses | 403, 404, 404, 403, 404, 404 | OK |
| technical | Gérant of another company | ties his bordereau to a document that is not his | 404 Document introuvable sur ce chantier. | OK |
| technical | Somebody without sign-in | asks for the list of the chantiers | 401 | OK |
| technical | Somebody without sign-in | opens the link of a payment | /login | OK |
| good | Everybody | the server still answers after these files | 200 | OK |
<!-- /27 -->

The 820 addresses themselves are tried by `WrongPersonTest` at each run of the tests, not by this story: `docs/modules/platform/mauvaise-personne.md` has the rules, the eleven faults it found and their corrections.

## Step 26 — Fast on a cheap phone, and kept fast (T187)
One year of work: every record of the company copied 250 times. The phone of the first lines is slowed down by the browser: slow 4G, a processor 4 times slower.
<!-- 26 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Anybody | opens the sign-in on a cheap phone with slow 4G | 2.2 s | OK |
| good | Chef de chantier | opens « Accueil » on a cheap phone with slow 4G | 2.7 s | OK |
| good | Chef de chantier | opens « À écouter » on a cheap phone with slow 4G | 3.5 s | OK |
| good | Chef de chantier | opens the requests of the chantier on a cheap phone with slow 4G | 3.3 s | OK |
| good | Finance | opens the bank account, 502 operations in it | 100 lines in 1.5 s, then « Voir les suivantes » | OK |
| good | HYDRA | the balance of the account, on its page and added by hand from every operation | 12519880 and 12519880; on the dashboard the same | OK |
| mistake | Finance | presses « Voir les suivantes » twice | 200 lines | OK |
| mistake | Somebody else | makes a payment while finance reads the list | 299 lines, then 502 to the end: none twice, none of the 502 missing | OK |
| mistake | Finance | the network is cut while the next operations come | 100 lines still there, the button too; « Erreur Pas de connexion internet. Vérifiez le réseau, puis réessayez. Erreur Pas de connexion internet. Vérifiez le réseau, puis réessayez. » | OK |
| mistake | Finance | opens the account while the network is cut | Les opérations n'ont pas pu être lues. | OK |
| good | Finance | the network is back, presses « Réessayer » | 100 lines | OK |
| mistake | Chef de chantier | opens the bank account from a link | /, 403 | OK |
| mistake | Finance | presses « Reprendre » by mistake, then Échap in the question | the payment is still DRAFT, its approval still waits | OK |
| technical | Gérant | the server fails at the very first question of the page | /login « HYDRA Bonjour Adresse e-mail Mot de passe Se connecter Mot de passe oublié ? » | OK |
| technical | Chef d'équipe | a message is said before the piece that draws the messages has come | Dire Ajouter une voix WhatsApp Noter un appel Tout En retard À écouter Question posée Fait Répondu Fermé Filtres 0 ligne Exporter Excel Impossible de charger la liste | OK |
| technical | Gérant | keeps a tab of yesterday open, a new HYDRA was installed (1 old pieces refused) | the page loads itself again: /engins | OK |
<!-- /26 -->

**Faults found, all corrected, story played again from the start**

| Fault | Correction |
|---|---|
| The home page of a chef de chantier waited 70 seconds with one year of work | « Whose turn is it » is asked once per chantier; the questions of rights keep their plan (V167) |
| The network is cut: the account said « 0 opération » and « Voir les suivantes » disappeared, as if everything was read | « Les opérations n'ont pas pu être lues », « Réessayer »; the lines and the button stay |
| A message said while the page opens was not drawn before the next touch | The corner gives it when its drawing is over |
| A balance of eight figures made the page of the account wider than a telephone; the table hid the amounts there | The balance goes under the name; on a telephone the operations open as cards |

The time of every address is read by `SpeedTest`, not by this story: `docs/modules/platform/vitesse.md`. **Not tried**: a real cheap phone, the real server.

## Road step 24 (T185): ten voices in ten minutes
Story `frontend/e2e/stories/24-fast-listener.mjs`. Ten messages: five simple, two with two things, one already asked, one that cannot be understood, one private. The first sound to the last word: 14 seconds for the machine, so the page adds almost nothing to the time of listening.

<!-- 24 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Bureau | 1. « et mes 6 tubes ? »: presses « C'est la même » | 1 request; the next message is open | OK |
| good | Bureau | the next sound does not play alone; the space bar plays it | Écouté par Bureau Un. | OK |
| good | Bureau | presses what he asked before | thing « Tube DN 200 », quantity « »: it is typed again | OK |
| good | HYDRA | the same thing was asked before | Déjà demandé par Bureau Un le 25/12/2026 : 6 ML, pas encore servi. | OK |
| mistake | Bureau | types half of the number | Ce numéro n'est pas complet : 8 chiffres, ou l'indicatif du pays avec +. | OK |
| good | Bureau | 5. answers on WhatsApp | https://wa.me/21620999111?text=Demain à 7 h, le béton arrive à 8 h | OK |
| good | Bureau | 6. and 7. one voice, two things: a request and a problem | 3 ML Tube DN 200 ; Autre / Une cabane ; Autre | OK |
| good | Bureau | 9. cannot understand: asks on WhatsApp, without a number | https://wa.me/?text=Je%20n'ai%20pas%20co | OK |
| good | Bureau | ten messages, without going back to the list | 14 s for the machine, pictures included; DONE DONE DONE DONE ANSWERED DONE DONE DONE ASKED CLOSED | OK |
| good | HYDRA | counts what was made | 6 requests, 3 problems | OK |
| good | Chef de chantier | receives the message that the office gave him, with the word | Confié à vous par Bureau Un, 25/12/2026 20:10 « Tu étais là quand on l'a creusé » | OK |
| mistake | Bureau | gave it to somebody who is away since this morning | waits for the chef de chantier: 0, for the office: 1 | OK |
| mistake | Bureau | the wrong subcontractor was chosen: « Corriger » | Le chef (ST-1 Terrassement) | OK |
| mistake | HYDRA | keeps who was written first | the history shows ST-2, then Le chef | OK |
| mistake | Bureau | a colleague has the next message in hand | no next message | OK |
| mistake | Bureau | presses « Confier » twice | 204, 204; written 1 time | OK |
| mistake | Bureau | makes the request after giving the message away | 409 Chef Projet Un s'occupe de ce message depuis le 25/12 à 20:10. Prenez-le à sa place si c'est nécessaire. | OK |
| mistake | Chef de projet | gives it to a person who may not listen | 400 Choisissez une autre personne qui écoute les messages de ce chantier. | OK |
| technical | Bureau | the server stops while the request leaves | « Pas envoyé. Backend indisponible »; what is typed is still there: 5 | OK |
| technical | Bureau | presses again when the server is back, still signed in | 1 request | OK |
| good | Chef de chantier | listens to the same person: the number is proposed | 21620999111 | OK |
| technical | Four wrong people | try the addresses of the number directly | chef d'équipe 403, another chantier 404, another company 404, another company, gives it 404, another chantier, writes the number 404 | OK |
| technical | HYDRA | the number is looked for in the list, the message, the history and the audit | nowhere | OK |
<!-- /24 -->

**Faults found, all corrected, story played again from the start**

| Fault | Correction |
|---|---|
| Opened from « À faire », « Corriger » proposed no known speaker: the page gave the names before they were read | The panel reads them when they come |
| « Déjà demandé » was never said to the office when it may not open that request: a second order was possible | It is said without the name (« sur ce chantier ») |
| On a telephone « Précédent », « Suivant » and the box took a third of the screen | One row; the box is in the page |
| The server stopped: « Backend indisponible » on the test server | « Le serveur ne répond pas. Réessayez dans un instant. » What was typed stays |

**Not tried**: a real person with a watch (the « Done » of the road step), the real WhatsApp (the address is checked, nothing is sent), a real French keyboard (the keys are read by their place, tested).

## Step 22 — « Dire » in the phone app, without network (T183)
<!-- 22 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Chef d'équipe | opens the app where there is internet | knows PRJ-A Conduite nord and 13 people who may speak there | OK |
| good | Chef d'équipe | says 20 messages without network; the answer is lost and the phone sends the 20 again | 20 received, 20 already known; 20 messages | OK |
| good | Bureau | sees them before the sounds | La voix est encore sur le téléphone de Chef Équipe Un. Elle arrivera seule. | OK |
| good | HYDRA | puts « Danger » before the others | urgent | OK |
| mistake | Chef d'équipe | each sound leaves twice, the network is bad | 201/200; 20 sounds | OK |
| good | Chef d'équipe | looks at « Mes envois » | not heard yet | OK |
| good | Chef d'équipe | hears the question of the office on his phone | heard: true; « Quel diamètre ? » and its sound (200) | OK |
| good | Chef d'équipe | answers with his voice | created, 201 | OK |
| good | Chef d'équipe | sees what his voice became, and no amount | 12 ML Tube DN 200; ACCEPTED | OK |
| good | Chef de chantier | shares a voice of WhatsApp into the app and says who spoke | Le chef (ST-1 Terrassement) | OK |
| mistake | Three people | share the same voice: two phones, and the office in the web page | 1 message; the web page opens the first one; files 201, 200 | OK |
| mistake | Bureau | closes the message while the answer is still in the trench | the phone says « Vu au téléphone »; then the voice arrives and the message is open again | OK |
| mistake | Chef d'équipe | his phone is two hours ahead | « Heure du téléphone à vérifier », and never a day in the future | OK |
| mistake | Bureau | corrects towards a chantier where this subcontractor has no contract | 400 Ce sous-traitant n'a pas de contrat sur ce chantier. | OK |
| mistake | Chef de chantier | chose the wrong person and the wrong chantier; the office corrects | 204 : Le chef (ST-3 Béton), PRJ-B Réservoir | OK |
| mistake | Chef d'équipe | sends nothing | rejected Il manque la voix, une photo ou un mot. | OK |
| mistake | Chef de chantier | shares a voice and does not say who spoke | rejected Dites qui a parlé. | OK |
| mistake | Chef d'équipe | has no chantier | rejected Choisissez un chantier. | OK |
| mistake | Two people of the office | open the same message at the same second | 204 / 409 Bureau Un s'occupe de ce message depuis le 25/12 à 21:05. Prenez-le à sa place si c'est nécessaire. | OK |
| technical | Chef d'équipe | the server restarts between the message and its sound | 201; Envoyé, pas encore écouté. | OK |
| technical | Chef d'équipe | a sound too long, a film, an empty file, a damaged file | 400 Un des messages vocaux dépasse 2 Mo. Demandez-le en plusieurs morceaux. / 400 Ce fichier n'est ni une photo JPEG ni un message vocal. / 400 Ce fichier n'est ni une photo JPEG ni un message vocal. / 400 Le fichier est | OK |
| technical | Chef d'équipe | after these refusals, the good one | 201 | OK |
| technical | Chef d'équipe | the office stopped his phone; the message stays on it until he signs in again | 401 ; then created | OK |
| technical | the chief of another chantier | speaks on this chantier, answers, takes an id, adds a sound, hears the question | PROJECT_NOT_FOUND, MESSAGE_NOT_FOUND, ENTRY_ID_USED, 404, 404 | OK |
| technical | a person of another company | speaks on this chantier, answers, takes an id, adds a sound, hears the question | PROJECT_NOT_FOUND, MESSAGE_NOT_FOUND, ENTRY_ID_USED, 404, 404 | OK |
| good | HYDRA | at the end: nothing lost, nothing counted twice | 26 messages: 20 of the trench, 1 shared, 5 others; every one has its sound: 0 without | OK |
| good | The app itself (hydra_v0) | its real outbox keeps 20 voices without network, then sends them to this server | 20 messages more, 0 without sound | OK |
| good | HYDRA | the history of the message | {"saves":[{"at":"25/12/2026 21:05","userName":"Bureau Un","origin":"Écran","reason":null,"items":[{"action":"Création","target":"Devenu : Demande du c | OK |
<!-- /22 -->

**Faults found, all corrected, story played again from the start**

| Fault | Correction |
|---|---|
| **A voice could be lost**: the person leaves the page while speaking, the sound was recorded and never joined the draft | The sound (and a photo being written) joins the draft even when the page is closed |
| An id already used by another company got « HYDRA n'a pas pu recevoir cette saisie », and the phone tried again for ever | Refused, with its reason, like any id already used |
| A voice shared from WhatsApp and left without saying who spoke had no way back on the home page | « Un message partagé attend : dites qui a parlé », on the home page |
| « Retour » from a shared voice closed the app | It goes to the home page |
| Two voices shared one after the other kept the first speaker for both | Who spoke is asked again |
| « Demandes du chantier » and « Saisies de terrain » took up to 15 seconds in a database with old statistics (found by the limit of step 26) | The rights are read once per chantier, whatever the statistics; corrected in the branch of step 24 |
| The home page went out of a low screen by one pixel with the sixth line | The picture goes beside the word |

**Not tried**: a real Android phone. The app is compiled (Kotlin of the share included) and its real outbox sent 20 voices to this server; the « Partager » list of WhatsApp, the microphone and the sending in the background need a phone.

## Step 23 — A notice when something waits (T184)
<!-- 23 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Gérante | chooses the hours of the company | 00:00:00 to 23:59:00, Sunday too | OK |
| good | Bureau | says yes on his phone | one press; « Activé ici » and the name of the device | OK |
| good | Bureau | presses « Essayer » | « Essai réussi : vous serez prévenu ici. » after 0 s; the device shows « HYDRA : Essai réussi : vous serez prévenu ici. » | OK |
| good | Chef d'équipe | says something urgent; the office does not look at HYDRA | « Un message urgent attend. » after 10 s | OK |
| good | HYDRA | writes in the notice | no name, no chantier, no amount: Essai réussi : vous serez prévenu ici. Un message urgent attend. | OK |
| good | Bureau | touches the notice | opens /a-ecouter | OK |
| good | Chef d'équipe | says three more things in the next minutes, two of them urgent | 0 notices in the ten minutes, then one: « 2 messages urgents attendent. » after 57 s | OK |
| good | Chef d'équipe | signals a danger, two minutes after another notice | « Un danger est signalé. Écoutez-le maintenant. » after 20 s, not held by the ten minutes | OK |
| good | Bureau | asks a question to the person who spoke | the chef: « Une question vous attend. » after 19 s | OK |
| good | Chef d'équipe | answers | the office: « Une réponse vous attend. » after 20 s | OK |
| good | Finance | sends a payment to decide | the gérante: « Un paiement attend votre décision. » after 20 s; opens /mes-actions | OK |
| good | Gérante | refuses it | Finance: « Une de vos demandes a été refusée. » after 18 s; the gérante is told nothing of her own act | OK |
| mistake | Bureau | was already listening when it arrived | nothing | OK |
| mistake | Chef d'équipe | signals a danger and an urgent need when the company is closed | « Un danger est signalé. Écoutez-le maintenant. » after 15 s: the rest waits for the opening | OK |
| good | HYDRA | at the opening | « Un message urgent attend. » after 20 s | OK |
| mistake | Gérante | types the end before the beginning | 400 L'heure de fin doit être après l'heure de début. | OK |
| mistake | Bureau | presses yes twice | 200 and 200; 1 device | OK |
| mistake | Bureau | signs out and leaves the phone on the table | nothing; 0 device kept | OK |
| mistake | Magasin | signs in on the same phone | 0 device: nobody said yes for him; his page proposes it | OK |
| good | Bureau | comes back on his phone | « Un message urgent attend. » after 8 s, without a press | OK |
| mistake | Bureau | lost his phone and removes it from the computer | the computer: « Un message urgent attend. » after 16 s; the phone: nothing; opened again, it proposes the yes and does not take it back alone | OK |
| technical | The service of notices | is down | 3 tries, then given up; the message is there: 200 | OK |
| technical | HYDRA | restarts between the message and the notice | « Un message urgent attend. » after 19 s, once: 0 more; | OK |
| technical | Somebody | gives a false address, to make the server call it | 400 Ce navigateur utilise un service de notification que HYDRA ne connaît pas. Essayez avec Chrome, Edge, Firefox ou Safari. | OK |
| technical | A person of another company; a chef | removes my device; reads the setting of the company | 404, 403 | OK |
| technical | A person of another company | said yes and waits | 0 notices of all this | OK |
| mistake | Gérante | stops the notices of the company | nothing, even for a danger; « Mon compte » says why | OK |
| good | HYDRA | at the end | 23 things told, 0 told twice | OK |
<!-- /23 -->

The service of notices is a false one: it opens each letter with the key of the browser, as Chrome does, then the real `share-worker.js` shows it.

**Faults found, all corrected, story played again from the start**

| Fault | Correction |
|---|---|
| A person was told of his own payment, still a draft in his name | What he started himself is never news for him |
| A phone removed from another device took its yes back by itself at the next visit | It stays silent until he says yes on it again |
| « Votre société a arrêté les notifications » stood beside the green « Activé ici » | « En pause » |
| The question of the phone app (« Être prévenu quand le bureau répond ? ») pushed the buttons of the home page out of a small phone, then hid a refusal on « Mes envois » | Asked on « Mes envois », only while the last entry waits for an answer |

**Not tried**: the real services (Google, Mozilla, Microsoft, Apple), a real phone (screen off, « ne pas déranger », a brand that stops the background work), an iPhone.

## Step 25 — The sounds in files, « Message privé », how long (T186)
Played with `frontend/e2e/stories/25-private-sounds.mjs`: the real server and a database that begins before T186, on a storage that does not last; the server is stopped in the middle of the move. The backup is played by `deploy/real/test/prove-restore.sh`, with Docker, on this machine: a voice is said, a damaged voice is seen, the server is lost, the voice is heard again on another one: « ALL PROVED ».
<!-- 25 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| technical | HYDRA | has a storage that does not last | 3 voices kept in the: database, database, database | OK |
| technical | HYDRA | moves the old sounds to files; the server is stopped in the middle and started again | all in files 30 s after the start; the same bytes: true, true, true | OK |
| mistake | Bureau | adds a voice of before a second time, after the move | known: true, the same message: true | OK |
| good | HYDRA | receives a new voice | kept as a file, on the disk | OK |
| good | Bureau | hears family words: « Message privé », « C'est privé »: two presses | Message privé, masqué par Bureau Un, 25/12/2026 22:17. Personne ne peut l'écouter. « C'est privé » | OK |
| good | Bureau, gérante, chef de projet | try the address of the hidden sound | 404 Message vocal introuvable. ; 404 Message vocal introuvable. ; 404 Message vocal introuvable. | OK |
| good | Bureau | opens the request made from it: « Dit par… » | « Dit par Le chef (ST-1 Terrassement) le 25/12/2026 22:17 », 0 sound to play | OK |
| good | Gérante | opens the dossier of this request | the step is there, the sound is not | OK |
| mistake | Bureau | adds the hidden voice again | known: true; still hidden: 404 | OK |
| mistake | Bureau | hid it by mistake and wants it back | 409 Seul le gérant peut faire cela. | OK |
| mistake | Gérante | puts it back | heard again: true | OK |
| mistake | Bureau and Bureau 2 | hide the same sound at the same second, one presses twice | 204, 204, 204; 2 lines in the history for two acts | OK |
| mistake | Bureau | gives no reason | 400 Dites pourquoi ce son est masqué. | OK |
| mistake | Gérante; bureau | deletes a sound that is not hidden; deletes without being the gérante | 409 Masquez d'abord ce son avec « Message privé », puis supprimez-le. ; 409 Seul le gérant peut faire cela. | OK |
| mistake | Gérante | presses « Supprimer pour toujours », then « Annuler » | the sound is file | OK |
| good | Gérante | deletes it for ever | deleted at once; two hours later (moved by hand) its file leaves the disk in 43 s; the line and the request stay | OK |
| mistake | Gérante | wants a deleted sound back | 409 Ce son a été supprimé. Il ne revient pas. | OK |
| good | Gérante | presses « Qui a écouté ? » | Bureau Un: one line each, although some heard it several times | OK |
| mistake | Bureau | sent the wrong question by voice, and hides it | the phone app: 200 before, 404 after; the question still waits: « Une question attend la réponse de Chef Équipe Un. » | OK |
| technical | Another company; a chef d'équipe; the chef of another chantier; the office; the chef de projet | hide a sound; hide; hear; read who heard; choose a delay | 404, 403, 404, 409, 409 | OK |
| mistake | Gérante | types 1 month for 12 and saves | before saving: « 2 sons sont assez anciens aujourd'hui, sur 9. Un son supprimé ne revie… »; saved 1 from 2027-01-01; a minute later nothing is deleted: file, file | OK |
| mistake | Gérante | corrects it to 12; tries 0 and 500 | kept: 12; 400 Un délai va de 1 à 120 mois. Laissez vide pour ne jamais supprimer. ; 400 Un délai va de 1 à 120 mois. Laissez vide pour ne jamais supprimer. | OK |
| good | HYDRA | seven days later (moved by hand): deletes the sounds finished more than 12 months ago | the old one deleted after 49 s; the young one: file; its request is open: file; contested: file; never finished: file | OK |
| technical | Somebody | changed the file on the server | never played: 409 Ce son ne peut pas être lu : son fichier est perdu ou abîmé sur le serveur. Prévenez le gérant, la sauvegarde l'a peut-être encore. | OK |
| technical | HYDRA | the file comes back from the backup | heard again: true | OK |
| technical | The disk | refuses to write while a voice arrives | the voice is received: 200, kept in the database; the disk works again: a file after 52 s, the same bytes: true | OK |
<!-- /25 -->

**Faults found while building, all corrected, story played from the start on the last build**

| Fault | Correction |
|---|---|
| A sound deleted between the copy of the database and the copy of the files would make the proof of the backup fail | The sound is refused at once; its file leaves the disk two hours later |
| « Cet appareil ne lit pas ce son » was said for a file damaged on the server | The page asks the server why, and says its words |
| The page asked for each sound when it opened: « who heard » would name people who heard nothing | The sound is asked only when it is played; the length is shown from then |
| A storage that does not last, or a full disk, would lose the voice | The voice stays in the database and moves when the storage works |

**Not tried**: a storage of another company (S3), a disk of a real server, 2 GB of old sounds. The two delays (seven days, two hours) were moved by hand.

## Step 30 — The facts of the contract beside the signed paper (T177)
Played with `frontend/e2e/stories/30-contract-facts.mjs`: three contracts with invented figures (levels and a notice; paid after the client; a truck without a price), on the real server and the real pages.
<!-- 30 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Achat | opens « Contrat » of a new contract | Ce que dit le contrat Projet Rien de ceci ne compte avant la signature. Voir les 13 questions sans réponse À vérifier Personne n'a recopié ce que dit le contrat. Recopier le contrat | OK |
| mistake | Achat | forgets a figure and saves | What is missing is said; nothing typed is lost | OK |
| good | Achat | copies the whole paper on one page, one « Enregistrer » | Écrit dans le papier ; Le 27/10/2026 ; 400 jours ; Intempéries ; 10 j : 2 % · 20 j : 4 % de la garantie ; 30 jours après l'attachement ; Attestation CNSS | OK |
| mistake | Achat | typed 400 days for 40, sees it, types 40 before the signature | 40 jours | OK |
| mistake | Achat and métreur | type the same contract at the same moment | the second is refused; kept: 10 jours avant | OK |
| mistake | Achat | a delay of 0 day | 400 « Délai » : écrivez un nombre de jours, de 1 à 3650. | OK |
| mistake | Achat | levels in the wrong order | 400 « S'il est en retard » : chaque palier commence après le précédent (en jours). | OK |
| mistake | Achat | closes the page before « Enregistrer » | still 40 jours | OK |
| good | Gérante | opens it before signing | Pas encore répondu : plafond du retard, si nous sommes en retard, qui accepte l'attachement, pertes de matériel acceptées, qui mesure le travail. | OK |
| good | HYDRA | says the work done before the signature | Travail validé avant la signature : le 10/11/2026. | OK |
| good | HYDRA | counts the days | 20 jours de retard, fin prévue le 05/12/2026. | OK |
| good | Finance | opens « À payer »: the day of payment is not read by a second person | due: none | OK |
| mistake | Achat | changes the delay after the signature | 409 Ce contrat est signé : corrigez d'après le papier, avec un motif, ou enregistrez un avenant. | OK |
| mistake | Chef de projet | reads the answers while the signed paper is not in HYDRA | 409 Ajoutez d'abord le contrat signé : on relit une réponse à côté du papier. | OK |
| mistake | Achat | reads its own typing without the right | 403 Vous n'avez pas cette permission | OK |
| good | Chef de projet | reads the money answers beside the paper: « Tout relu » | 0 left to read; due 24/01/2027; Selon le contrat, situation n° 1 acceptée le 25/12/2026 + 30 j | OK |
| good | HYDRA | the same day on « Tiers » and « À payer » | 24/01/2027 and 24/01/2027 | OK |
| good | HYDRA | calculates the price of the late days | 20 jours de retard, palier « 20 j : 4 % » de la garantie (10 000,000 TND) | OK |
| mistake | Chef de projet | presses « Proposer cette déduction » twice | 1 proposal; left to pay 5400 and 5400 | OK |
| good | Gérante | decides « Déduire » | left 5000 on the contract, 5000 on « À payer » | OK |
| good | HYDRA | the line of « Déductions » was made with 20 days: now 15 | 15 jours de retard, palier « 10 j : 2 % » de la garantie (10 000,000 TND). « Déductions » garde 400,000 TND : retirez cette ligne pour la recalculer | OK |
| good | Conducteur, chef de projet | one asks 5 days of rain, the other accepts | 15 jours de retard, fin prévue le 10/12/2026 (5 jours ajoutés). | OK |
| mistake | Conducteur | asks the same days again | 409 Ces jours sont déjà écrits, pour la même raison. | OK |
| mistake | Conducteur | asks days that have not come | 400 Ces jours ne sont pas encore passés : ajoutez-les quand ils sont finis. | OK |
| mistake | Achat, then chef de projet | typed 30 days, the paper says 60: corrected with a reason | 60 jours après l'attachement; « À payer » still 24/01/2027 until a person has read it | OK |
| good | Gérante | reads the correction | « À payer »: 23/02/2027 | OK |
| good | Gérante | types an avenant with its paper: 50 days, paid after 15 | 5 jours de retard, fin prévue le 20/12/2026 (5 jours ajoutés). 50 jours; the old work keeps 23/02/2027 | OK |
| mistake | Gérante | an avenant that changes nothing | 400 Un avenant change au moins une réponse. | OK |
| good | Achat | writes the day of the order to start | Fin prévue le 19/03/2027, reste 84 jours. | OK |
| good | Finance | opens « À payer »: 80 % waits for the client | 9000 left; 7 200,000 TND : attend le paiement du client : pas encore de décompte pour cette période | OK |
| mistake | Finance | pays all of it before the client has paid | Contrat ST-A-1 : attend le paiement du client : pas encore de décompte pour cette période. 1 800,000 TND seulement ne l'attend pas. | OK |
| good | Gérante | opens the 13 weeks | in the weeks 1800 + 7200 + 5000, later 0 | OK |
| good | Gérante | opens a hire before signing | Pas encore répondu : début des travaux, délai, jours qui ne comptent pas, s'il est en retard, plafond du retard, préavis pour demander le matériel, si nous sommes en retard, qui accepte l'attachement, papiers à donner av | OK |
| good | HYDRA | a contract of before, without answers | 0 answers, days: nothing, late: nothing | OK |
| mistake | Another company, another chantier, chef de chantier, bureau | try the address directly | 404 Contrat de sous-traitance introuvable. ; 403 Vous n'avez pas cette permission ; 403 Vous n'avez pas cette permission ; 403 Vous n'avez pas cette permission ; 404 Contrat de sous-traitance introuvable. | OK |
| technical | Chef de projet | corrects an answer that does not exist | 404 Réponse introuvable : rechargez la page. | OK |
| technical | Gérante | her sign-in ended while she types | 403; nothing written: true | OK |
| good | HYDRA | the history | SUBCONTRACT_FACTS_READ 4, SUBCONTRACT_FACTS_SAVED 4, SUBCONTRACT_FACT_CORRECTED 1 | OK |
<!-- /30 -->

**Faults found while building, all corrected, story played from the start on the last build**

| Fault | Correction |
|---|---|
| An avenant that changed only the page number was accepted: a new avenant with nothing in it | Refused: « Un avenant change au moins une réponse » |
| The late amount was put in « Déductions » with 20 days; then 5 days of rain were accepted: the page showed 200, « Déductions » kept 400, and nothing said it | The page says it: « Déductions » garde 400,000 TND : retirez cette ligne pour la recalculer |
| After « Enregistrer » the page stayed far below the answers, on another part of the contract | The page goes back to the beginning of the answers |

**Not tried**: a real contract (all figures are invented), a lawyer's reading, three years of contracts on one chantier.

## Step 31 — The clock of material: who waits for whom (T178)
Played with `frontend/e2e/stories/31-material-clock.mjs`: he spoke 14 days ago, his contract gives 10 days, the office listens today; three contracts with invented figures, on the real server and the real pages.
<!-- 31 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | HYDRA | the contract is not signed yet: no clock | null | OK |
| good | Bureau | listens today to a voice said 14 days ago, and makes the request | À apporter au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| good | Magasinier | opens the request: until when we may bring it | À apporter au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| mistake | Magasinier | gives 2 of 3: the thing is not there yet | 204; À apporter au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Déjà apporté : 2 sur 3. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| mistake | Magasinier | gives the last one and presses twice | 204, 204; Apporté le 25/12/2026, au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| good | HYDRA | proposes the days, with the sheets | 4 days, 10 days of a stopped worker; the end: Fin prévue le 29/12/2026, reste 4 jours. | OK |
| good | Chef de projet | one touch from « À faire » to the days | 4 jours à ajouter à son délai ? 22/12/2026 5 personnes à l'arrêt (attente) 23/12/2026 5 personnes à l'arrêt (attente) 24/12/2026 5 personnes au travail 25/12/2026 il n'est pas sur la feuille 10 journé | OK |
| mistake | Conducteur | adds the days without the right | 403 Vous n'avez pas cette permission | OK |
| mistake | Chef de projet | says no without a reason | 400 Écrivez pourquoi, en quelques mots. | OK |
| mistake | Chef de projet | chooses days when nobody waited | 400 Choisissez des jours entre le 22/12/2026 et le 25/12/2026. | OK |
| mistake | Chef de projet | opens « Seulement une partie » and closes the page | Fin prévue le 29/12/2026, reste 4 jours. | OK |
| mistake | Chef de projet and gérante | press « Ajouter 4 jours » at the same second, twice each | 1 decision; Fin prévue le 02/01/2027 (4 jours ajoutés), reste 8 jours. | OK |
| good | HYDRA | keeps the stopped workers, without an amount | Jours ajoutés, du 22/12/2026 au 25/12/2026, par Gérante Un. 10 journées d'ouvrier à l'arrêt, à payer d'après son contrat : le prix n'est pas écrit, à décider avec lui. | OK |
| mistake | ST-4 | asks 2 days before, the contract says 10 | À apporter au plus tard le 04/01/2027. Demandé le 25/12/2026. Demandé 2 jours avant, le contrat dit 10 : l'attente jusqu'au 04/01/2027 n'est pas de notre côté. | OK |
| good | Magasinier | gives it the same day all the same | Apporté le 25/12/2026, au plus tard le 04/01/2027 : à temps. Demandé le 25/12/2026. Demandé 2 jours avant, le contrat dit 10 : l'attente jusqu'au 04/01/2027 n'est pas de notre côté. | OK |
| good | ST-4 | asks 12 days before | À apporter au plus tard le 06/01/2027. Demandé le 25/12/2026. | OK |
| good | Magasinier | gives it before the day | Apporté le 25/12/2026, au plus tard le 06/01/2027 : à temps. Demandé le 25/12/2026. | OK |
| good | HYDRA | a thing that he brings by his contract | Son contrat dit que c'est à lui de l'apporter : ses jours d'attente ne sont pas de notre côté. | OK |
| good | HYDRA | a contract that says nothing of the notice | Son contrat ne dit pas combien de jours avant il doit demander : aucun jour n'est compté. | OK |
| good | HYDRA | a request for our own team | null | OK |
| mistake | Chef de chantier | chose the wrong subcontractor, removes the request and makes it again | ST-4 had 4 lines, now 3; ST-5 has 2 | OK |
| mistake | Conducteur | asks 2 days of rain, on days we were already late | Fin prévue le 02/01/2027 (4 jours ajoutés), reste 8 jours. | OK |
| mistake | Magasinier | takes the exit back after the decision | 200; À apporter au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Déjà apporté : 2 sur 3. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| good | Magasinier | gives the right one the same day | Apporté le 25/12/2026, au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| mistake | Chef de projet | said yes, then learns that the team worked elsewhere | Jours refusés, par Chef Projet Un : L'équipe posait ailleurs. Fin prévue le 31/12/2026 (2 jours ajoutés), reste 6 jours. | OK |
| mistake | Chef de chantier | 3 is typed as 30: 3 given, the storekeeper ends the request with a word | À apporter au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Déjà apporté : 3 sur 30. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. → 204; Apporté le 25/12/2026, au plus tard le 21/12/2026 : 4 jours | OK |
| mistake | Fournisseur | the paper says 40, the truck brings 36 | À apporter au plus tard le 23/12/2026 : 2 jours de retard de notre côté. Déjà apporté : 36 sur 40. Demandé le 13/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| good | Fournisseur | brings the 4 that were missing | Apporté le 25/12/2026, au plus tard le 23/12/2026 : 2 jours de retard de notre côté. Demandé le 13/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| good | HYDRA | the same words on the request, the list and the contract | Apporté le 25/12/2026, au plus tard le 21/12/2026 : 4 jours de retard de notre côté. Demandé le 11/12/2026, arrivé dans HYDRA le 25/12/2026. | OK |
| mistake | Another company, another chantier, storekeeper | try the address directly | 404 Contrat de sous-traitance introuvable. ; 403 Vous n'avez pas cette permission ; 404 Contrat de sous-traitance introuvable. ; 403 Vous n'avez pas cette permission | OK |
| technical | Gérante | decides for a request that does not exist | 404 Demande introuvable pour ce contrat. | OK |
| good | HYDRA | the history of the decisions | SUBCONTRACT_WAIT_DECIDED, SUBCONTRACT_DAYS_ASKED, SUBCONTRACT_DAYS_DECIDED, SUBCONTRACT_DAYS_DECIDED | OK |
| good | HYDRA | no amount was taken by the clock | 0 late amount | OK |
<!-- /31 -->

The scenarios found no fault in this step. Two limits to know: the day 24/12 had people at work and is still in the four days proposed (the page shows it; a person takes « Seulement une partie »); a request ended by a word is « brought » the day of the word.

**Not tried**: a real contract and a real dispute; a word of a Friday evening (question Y-10); public holidays (the days are calendar days, Y-07).

## Step 28 (T189), the trial kit

`frontend/e2e/stories/28-trial-kit.mjs`. The seven sheets take their pictures from the same application: `28-role-sheets.mjs`.

<!-- 28 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Gérante | opens « L'essai »: 6 days written of the days of work | Jours de travail avec au moins une saisie Limite : 8 sur 10 au moins Sans rien : 21/12, 22/12, 23/12, 24/12, 25/12 Demandez pourquoi, sur place, avant d'ajouter quoi que ce soit. 6 sur 11 À regarder | OK |
| good | HYDRA | nothing to measure is said, it is not a bad mark | Messages écoutés à temps Aucun message du chantier. — Rien à mesurer | OK |
| good | HYDRA | the answer of the server holds no name of a person | 0 names in 716 letters | OK |
| good | Chef de chantier | gives something said on a day that was empty | Jours de travail avec au moins une saisie Limite : 8 sur 10 au moins Sans rien : 22/12, 23/12, 24/12, 25/12 Demandez pourquoi, sur place, avant d'ajouter quoi que ce soit. 7 sur 11 À regarder | OK |
| mistake | Chef de projet | presses « Envoyer » twice | 1 souci | OK |
| good | HYDRA | the address of the page has no number of the record | /projects/… / Chantiers, Liste | OK |
| mistake | Chef d'équipe | has no network when he sends his voice | the voice stays in the form (1), sent when the network is back: 1 souci with a voice | OK |
| mistake | Magasinier | opens « Un souci ? » and says nothing | « Envoyer » is closed | OK |
| mistake | Magasinier | writes, then closes the panel | Fermer sans enregistrer ? Ce que vous avez écrit sera perdu. | OK |
| mistake | Magasinier | sends spaces | 400 Dites ce qui ne va pas : un mot, ou votre voix. | OK |
| mistake | Magasinier | sends a page as a sound | 400 Ce fichier n'est pas un message vocal. | OK |
| mistake | Magasinier | sends a sound that is too big | 400 Le message vocal est trop long. Une minute au plus. | OK |
| mistake | Magasinier | writes too much | 400 1 000 lettres au plus. Dites le reste avec la voix. | OK |
| mistake | Magasinier | sends with the number of the souci of another person | 409 Ce souci est déjà envoyé. Fermez, puis recommencez.; its words did not change | OK |
| mistake | A page | sends an address with a number and an amount | /besoins/… | OK |
| mistake | Achat | sends the same thing forty times | 409 30 soucis envoyés depuis hier : appelez le gérant.; 30 kept | OK |
| mistake | Chef de projet | tries the pages of the gérant by their address | 403, 403, 403, 403, 403 | OK |
| mistake | Bureau | tries the pages of the gérant by their address | 403, 403, 403, 403, 403 | OK |
| mistake | Finance | tries the pages of the gérant by their address | 403, 403, 403, 403, 403 | OK |
| mistake | The gérant of another company, and a colleague | try the voice and the souci by their address | 404 Souci introuvable. / 404 Souci introuvable. / 404 Chantier introuvable. / 404 Souci introuvable. | OK |
| mistake | Bureau | types /essai in the browser | / | OK |
| good | Gérante, then chef de projet | answers; the person reads it where they wrote | Réglé Je ne trouve pas la facture de Fournisseur Alpha de 12 500 dinars pour PRJ-A Conduite nord. J'ai demandé à Finance Un. Ouvrez Achats, puis Factures. | OK |
| mistake | Gérante | closed it by mistake and opens it again | open | OK |
| good | Gérante | « Copier pour le support »: no name, no amount | Je ne trouve pas la facture de [nom] de # dinars pour [nom]. J'ai demandé à [nom]. | OK |
| mistake | Gérante | types 150 for a limit on 100 | Une limite va de 1 à 100 %. | OK |
| good | Gérante | puts the limit at 50: the same number is now good | Jours de travail avec au moins une saisie Limite : 5 sur 10 au moins Sans rien : 22/12, 23/12, 24/12, 25/12 7 sur 11 Bien | OK |
| mistake | Gérante | the last day before the first | 400 Choisissez deux dates dans l'ordre, six mois au plus. | OK |
| good | Chef d'équipe | opens « Ma fiche » | Dire ce qui manque | OK |
| good | HYDRA | the Arabic says that it must be read by a person | À relire par une personne qui lit l'arabe | OK |
| good | Gérante | prints the seven sheets: one page each | chef-equipe 1+1, chef-chantier 1+1, magasinier 1+1, bureau 1, chef-projet 1, finance 1, gerant 1 | OK |
| good | Gérante | says that the Arabic was read | {"read":true,"by":"Gérante Un","at":"2026-12-25T23:04:59.39761Z"} | OK |
| mistake | Gérante | a sheet that does not exist | Votre fiche Aucune fiche pour vos droits. Regardez la liste. Toutes les fiches Un souci su | OK |
| good | Conducteur | a role without a sheet of its own | Chef de chantier Fiche de prise en main العربية Imprimer Toutes les fiches Écrir | OK |
| good | HYDRA | the history shows the answer, the limits and the Arabic | TRIAL_ARABIC, TRIAL_LIMITS, TROUBLE_ANSWERED | OK |
<!-- /28 -->

**Faults found and corrected**
- The storekeeper opens « Demandes du chantier à servir »: « Erreur technique ». The filter « À servir par moi » had lost a space in its question to the database since step 26. A test now asks each filter alone.
- « À faire » of the gérant on a small laptop (1000 px): the name of a request was written one letter under the other. The line now looks at its own room, not at the width of the window.
- « Copier pour le support » took « Alpha » out but left « Finance Un », a name made of usual words. A name of several words now goes whole.
- A souci written on a chantier was named « Liste ». It is now « Chantiers, Liste ».

**Not tried**: a person who never saw HYDRA with the sheet alone (road step 28 asks it, only people can do it); the Arabic, a draft that a person must read; a real printer; « Un souci ? » in the phone app, which does not have it yet.

## The ten stories again, on the last branch (26/12/2026)

After step 28, on a new empty database, each story was played from the start with the code of all ten steps together: 21, 22, 23, 24, 25, 26, 27, 28, 30 and 31. Step 25 needs a server started with `HYDRA_STORAGE_PERSISTENT=false`; started otherwise, its first line fails and says nothing of the product.

Result: 283 lines, 0 fault. The server tests (1,605) and the front tests (692) were run on the same code.

## Voice first (T197)

`FILES=<folder of the server> HYDRA_V0=<folder of the phone app> node e2e/stories/197-voice-first.mjs`, about six minutes: the story waits for the three tries of a storage that is broken. The day of an end is moved by hand in the database, as if months had passed.
The two lines « pages of the app » are the tests of the phone app with its real pages and database; its camera, microphone and network are false there. No real phone was used.

<!-- 197 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Gérante | opens « L'essai » before anybody spoke | Avec « Dire » 0 Par WhatsApp 0 Appels notés 0 | OK |
| good | Bureau, who listens | opens « À écouter »: « Dire » is the main button, the two others stay plain | Dire, Ajouter une voix WhatsApp, Noter un appel, Qui écoute ? | OK |
| mistake | Chef d'équipe | closes the form while he speaks (web, 390 px) | « Fermer sans enregistrer ? » : nothing is lost without a word | OK |
| mistake | Chef d'équipe | « Dire », speaks, « Envoyer » pressed twice: three touches | 1 message | OK |
| mistake | Chef d'équipe | spoke in a trench three hours ago; the network comes back, « Envoyer » leaves twice at the same second | created and duplicate; 1 message, 1 sound | OK |
| good | Chef d'équipe | looks at « Mes envois »: Envoyé, Écouté par, the question, what it became | heard false; heard by Bureau Un; « Quel diamètre ? »; 12 ML Tube DN 200 | OK |
| good | Chef d'équipe | answers the question of the office with his voice | the office reads: OPEN, 3 sounds in one message | OK |
| good | Gérante | opens « L'essai » again: how many by each door | Avec « Dire » 2 Par WhatsApp 1 Appels notés 1 | OK |
| good | HYDRA | the count holds three numbers: no person, no limit, no mark | {"said":2,"whatsapp":1,"calls":1} | OK |
| good | Gérante | types 12 months: the number counts also the voices of the soucis and of the refusals | 2 sons sont assez anciens aujourd'hui, sur 11. Un son supprimé ne revient pas. La suppression commencera sept jours après l'enregistrement. Le délai compte depuis la fin du message, de la demande, du souci, ou depuis le | OK |
| mistake | Gérante | the delay passes and a souci of 20 months is still open | kept, heard: 200; the one closed 14 months ago: deleted (59 s); closed today: kept | OK |
| good | HYDRA | the voices of three old refusals | « Déjà envoyé », finished: deleted; sent again and not decided: kept; never corrected: kept | OK |
| good | Gérante; chef d'équipe | open the souci and the refusal whose sound was deleted | « Son supprimé », 0 play button; the phone says it too: true; by the address: 409 Ce son a été supprimé, après le délai choisi par l'entreprise. Il ne revient pas. ; 409 Ce son a été supprimé, après le délai choisi par l | OK |
| technical | A colleague; another company; another chantier | hear a souci; open the message; count « L'essai »; read the breakdown of the gérant | 404, 404, 404, 404, 404, 409 | OK |
| technical | The same, with the phone app | speak on this chantier, answer the question of another | PROJECT_NOT_FOUND, PROJECT_NOT_FOUND, MESSAGE_NOT_FOUND, MESSAGE_NOT_FOUND | OK |
| good | The app itself (hydra_v0) | its real outbox keeps 20 voices without network, then sends them to this server | 20 messages more | OK |
| good | Chef d'équipe (pages of the app) | opens, speaks, sends without network: 3 touches | as expected | OK |
| mistake | Chef d'équipe (pages of the app) | closes the app while he speaks | what he said is kept, and is there when he comes back | OK |
| good | Chef de chantier (pages of the app) | « Partager » is off; a shared voice already waited | as expected | OK |
| technical | The disk of SOC-B | refuses the sounds | told before the third time: false; after 222 s: 3 tries, one minute later still 3; next in 24 hours | OK |
| good | Bureau of SOC-B | plays this voice during the breakdown | 200, the same bytes: true | OK |
| good | Gérante of SOC-B | « À faire » tells her once; one press opens the explanation, « J'ai compris » | the line is gone; the setting still says it: 1 voice | OK |
| technical | The disk of SOC-B | works again; the next day (moved by hand) | in a file after 44 s; voices that wait: 0 | OK |
<!-- /197 -->

**Faults found and corrected**
- Before the correction, the delay deleted the voice of a souci still open, and of a refusal still discussed (`VoiceStillNeededTest` failed on 5 of 6 with the old code). The number shown before choosing did not count these voices.
- Web, « Dire »: closing the form while speaking closed it at once. The voice was lost without a word, and the microphone stayed open. HYDRA now asks « Fermer sans enregistrer ? », and closing stops the microphone. The same in « J'ai besoin de… » and « Un souci ? ».
- « À faire » opened a page that does not exist for the sounds that cannot move. It now opens « Qui écoute ? ».

**Not tried**: a real phone, its real « Partager » list (the built manifest was read in both positions of the switch) and a real microphone; a real storage that breaks for days (one try a day was moved by hand); Windows itself (a file with Windows line endings was compared on Linux).

The stories 21, 22, 24, 25 and 28 were played again on this branch: 146 lines, 0 fault.

## One invented month (T199, played again after T200, and in T202 with T42, T191, T179, T41, T39, T201)

Why, rules and how to play it again: `INVENTED-MONTH.md`. The clock of the server really moves from 1 November to 1 December. After each act on money the balances are compared with an Excel written from the papers; at the end `month/compare.py` compares the totals of `analyse.py` with HYDRA.

<!-- 199 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| mistake | Gérante | 01/11 types two digits of the password the wrong way round | Email ou mot de passe incorrect | OK |
| mistake | Gérante | 01/11 creates the same person twice | 409 Un utilisateur avec cet email existe déjà | OK |
| good | Gérante | 01/11 first sign-in: the company, its size and its eight people | « Mise en route » : 1 sur 6 | OK |
| mistake | Achat | 01/11 creates the same supplier spelled another way | 409 Ce tiers existe peut-être déjà : Ets Fournisseur Un. Donnez un motif pour le créer quand même. | OK |
| good | Bureau, Achat, Métreur, Chef de projet | 01/11 two chantiers, their bordereaux, one market, two contracts, two suppliers | 4 articles | OK |
| good | Finance, then gérant | 02/11 imports the statement of October; HYDRA proposes the starting balance | Banque 1 : 80000 | OK |
| mistake | Finance | 02/11 puts 1 450 in the envelope written 1 500 | the box of Beta has 1450; one gap to decide | OK |
| good | HYDRA and the Excel | 02/11 the three balances after the two envelopes | bank 75550 / 75550, Alpha 3000 / 3000, Beta 1450 / 1450 | OK |
| good | Chef de projet | 02/11 opens the contract of ST Ali, two weeks before the work | Le contrat porte la date du 20/10/2026, mais personne ne l'a marqué signé. Personne n'a dit si l'acheteur public doit accepter ST Ali. Personne n'a recopié ce que dit le contrat. Personne n'a dit qui apporte quoi : matér | OK |
| mistake | Chef de projet | 02/11 makes the text of the contract before the answers | 200; 17 places are written « à compléter », the page names each one | OK |
| good | Chef de projet | 02/11 answers the questions and makes the text in French and Arabic | 200; Fait le lundi 2 novembre par Chef Projet Un, avec « Pose, avec notre matériel », version 1. « Projet » on every page: true | OK |
| good | Chef de projet | 02/11 what is still missing | Le contrat porte la date du 20/10/2026, mais personne ne l'a marqué signé. Personne n'a dit si l'acheteur public doit accepter ST Ali. | OK |
| mistake | Bureau | 03/11 hears 120 tubes, types 1200, takes it back, reopens the voice and makes it again | 204 then 204 | OK |
| mistake | Chef de projet and gérante | 04/11 approve the same request in the same second | 409 Cette demande est déjà terminée ou retirée : rechargez la page. ; 200 {"stepInstanceId":"8e9545b0-9cd7-49ee-b3e8-700d273006d8","newStatus":"DONE"} | OK |
| good | Achat, then approvals | 04/11 orders 120 ml at 45,500 | CONFIRMED | OK |
| mistake | Fournisseur Deux | 05/11 delivers 30 bags of cement that nobody ordered | 200 the chef photographs the paper, the chef de projet makes it a delivery: POSTED | OK |
| technical | Chef Alpha | 06/11 receives the first delivery of a new chantier: nobody said where its store is | 200 {"id":"4523768a-6b97-4d65-a563-976b57a78ebc"} | OK |
| mistake | Chef Alpha | 06/11 presses « Recevoir » twice | 1 delivery | OK |
| mistake | Ets Fournisseur Un | 06/11 writes 120 on the paper, 110 are there | in the list of the buyer, to claim: 1 | OK |
| mistake | Ets Fournisseur Un | 09/11 invoices 120 ml, 110 were counted | 409 Tube DN 200 : Facturé 120, reçu 110 : 10 en trop. Écrivez pourquoi la facture est quand même validée. | OK |
| mistake | Achat | 09/11 types the invoice FA-121 twice | 409 Cette facture existe déjà : n° FA-121 du 09/11/2026 pour le même fournisseur. | OK |
| mistake | Finance | 10/11 copies the RIB with a wrong last figure | La clé du RIB ne correspond pas : vérifiez le numéro. | OK |
| mistake | Finance | 10/11 validates the RIB they typed | 403 Vous n'avez pas cette permission | OK |
| mistake | Somebody outside | 10/11 sends an e-mail « our RIB has changed » | 200 {"active":{"id":"aa281357-0bc5-473a-9e57-27bd7c433f97","rib":"01000603518359847854","bankName":"Banque Y","accountName":"Titulaire","status":"ACTIVE","reason":n: refused after a call; the old RIB stays | OK |
| mistake | Finance | 11/11 types 59 559,500 for 5 955,950 | 409 Le montant dépasse ce qui reste. Reste à payer : 5 955,950 TND. | OK |
| good | HYDRA and the Excel | 11/11 the three balances after the first two payments | bank 67594.05 / 67594.05, Alpha 3000 / 3000, Beta 1450 / 1450 | OK |
| mistake | Chef de projet | 11/11 forgot the scan of the contract, ST Ali starts in 5 days | « Accueil » says it: 1 contract, 2026-11-16 | OK |
| good | Gérante | 11/11 marks the contract signed, adds its scan and reads the three answers about money | « Projet » on the text: false; « Accueil »: quiet | OK |
| mistake | Finance | 12/11 writes the number of a cheque already used | before the press: told; 409 Le chèque n° 0001201 de ce compte est déjà utilisé le 11/11/2026 : 2 000,000 TND à ST Ali. Vérifiez le numéro sur le carnet. Écrivez le motif pour continuer. | OK |
| mistake | Finance | 12/11 reads 1 500 on the ticket of 150 | 400 Un motif d'écart est obligatoire quand le montant évalué diffère du montant réclamé | OK |
| mistake | Chef Alpha | 12/11 photographs the same fuel ticket a second time | HYDRA says: PHOTO_REUSED | OK |
| good | HYDRA and the Excel | 12/11 the three balances after the tickets | bank 67594.05 / 67594.05, Alpha 2801.5 / 2801.5, Beta 1129.75 / 1129.75 | OK |
| mistake | Chef de projet | 13/11 is away until Tuesday while Beta needs 20 bags | the gérante approves in his place: SERVE Accepté, à préparer au dépôt : Magasin Un. | OK |
| mistake | Magasinier | 16/11 types 1 100 ml for ST Ali, 110 are in the store | 409 Stock insuffisant à « Dépôt Alpha » : il reste 110, vous demandez 1100. | OK |
| good | Magasinier | 16/11 gives the 110 ml to ST Ali | 204 | OK |
| good | Chef Alpha, then métreur | 16/11 the sheet of the day: 100 ml laid, 60 m3 dug | 100 ml in the metre | OK |
| mistake | Chef Beta | 17/11 has no network at the end of the day and sends the same sheet three times | first try: no network; then 1 sheet, 1 quantity | OK |
| mistake | Chef Beta | 17/11 sends the same voice twice | 1 voice | OK |
| mistake | Chef Alpha | 18/11 declares the rain on 28 instead of 18 | 400 La date de l'arrêt est dans le futur. | OK |
| good | Chef Alpha | 19/11 rain on 18 and 19: work stopped, with its photo | 2 days | OK |
| mistake | Métreur, then chef de projet | 20/11 write and validate 1 000 ml for ST Ali: his contract has 500, the site laid 100 | 409 « Pose de conduite DN 200 » : cumul de 1 000 ML pour 500 au contrat. « Pose de conduite DN 200 » : 1 000 ML pour lui, 100 acceptés sur le chantier. Écrivez le motif pour continuer. | OK |
| mistake | Métreur | 20/11 types the attachement of ST Ali a second time | 409 Un attachement est déjà en brouillon pour ce contrat : terminez-le ou abandonnez-le. | OK |
| mistake | Métreur | 20/11 validates the work they typed | 403 Vous n'avez pas cette permission | OK |
| good | Chef de projet | 20/11 validates the work of the two | left to pay: ST Ali 757.825, ST Sami 906.066 | OK |
| good | Magasinier | 20/11 110 ml given to ST Ali, 100 laid | 10 ml « à expliquer » (LEFT) | OK |
| good | Magasinier | 20/11 ST Ali brings back 10 ml | 0 left to explain | OK |
| good | Gérante | 20/11 a new machine: nobody knows yet what it burns | 420 L for 16 h: NO_REF, nobody is suspected | OK |
| mistake | Chef Alpha | 20/11 writes 260 L for 8 hours, the digger burns 20 L an hour | 100 L « à expliquer » | OK |
| good | Chef Alpha | 20/11 says why: « Terrain dur » | TOLD | OK |
| good | Achat | 20/11 10 ml of the 120 never came: « Relancer » | Madame, Monsieur, Notre commande BC-2026-0001 du 04/11/2026, pour le projet « Alpha », devait être livrée le 06/11/2026. À ce jour, 14 jours après, il nous manque : - 10 ML : Tuyau fonte ductile DN 200 Nous vous demandon | OK |
| mistake | Achat | 20/11 presses « Faire la lettre » a second time | 409 La lettre COU-2026-0001 est déjà faite par Achat Un. Envoyez-la, ou annulez-la. | OK |
| good | HYDRA and the Excel | 20/11 the three balances after the pipes, the fuel and the letter | bank 67594.05 / 67594.05, Alpha 2801.5 / 2801.5, Beta 1129.75 / 1129.75 | OK |
| mistake | Chef Alpha | 23/11 counts 2 781,500: 20 are missing | gap -20, to explain | OK |
| mistake | Chef Alpha | 23/11 decides alone about his own gap | 403 Vous n'avez pas cette permission | OK |
| good | HYDRA and the Excel | 23/11 the three balances after the two counts | bank 67594.05 / 67594.05, Alpha 2781.5 / 2781.5, Beta 1129.75 / 1129.75 | OK |
| mistake | Finance and gérante | 24/11 pay the same invoice in the same second | 201 {"id":"58815abc-4fc4-4659-80e1-708392d0dec8","state":"SENT","warnings":["Premier virement vers ce RIB : vérifiez-le avec le tiers."]} ; 409 Cette facture est déjà entièrement payée ou en cours de paiement. | OK |
| good | HYDRA and the Excel | 24/11 the three balances after the invoice paid by two people | bank 67087.11 / 67087.11, Alpha 2781.5 / 2781.5, Beta 1129.75 / 1129.75 | OK |
| mistake | Métreur | 25/11 types 1 000 ml in the décompte, the site laid 100 | 409 « Conduite DN 200 » : 1 000 ML au client, 100 acceptés sur le chantier. Écrivez le motif pour continuer. | OK |
| good | Métreur, then chef de projet | 25/11 the décompte n°1: 11 250 HT | the client owes 11313.562 | OK |
| mistake | Finance | 26/11 forgets the advance and asks 2 757,825 for ST Ali, 757,825 are left | 201 {"id":"cc6e91d4-1f77-4b1f-b53c-4f99c3e3f9a6","state":"SENT","warnings":["Premier virement vers ce RIB : vérifiez-le avec le tiers."]} « Rien n'est dû à ce sous-traitant aujourd'hui : après ce paiement, il aura 4 757, | OK |
| mistake | Finance | 27/11 types 11 331,562 for the 11 313,562 of the client | WARN Ce client doit 11 313,562 TND sur ce chantier : vous écrivez 18,000 TND de plus. Relisez le montant de la banque. / INFO Au-delà de 1 000,000 TND, une autre personne valide : l'opération reste en brouillon. / INFO B | OK |
| good | Finance, then gérante | 27/11 the money of the client; above the limit a second person looks | 409 Au-delà de 1000 TND, une autre personne doit valider ce mouvement (vous l'avez saisi). | OK |
| good | HYDRA and the Excel | 27/11 the three balances after the money of the client | bank 76736.781 / 76736.781, Alpha 2781.5 / 2781.5, Beta 1129.75 / 1129.75 | OK |
| mistake | Finance | 28/11 pays the hire of Beta on Alpha; the gérante reverses it, it is written again | out: Alpha 8932.275, Beta 2213.256 | OK |
| good | HYDRA and the Excel | 28/11 the three balances after the wrong chantier | bank 76256.781 / 76256.781, Alpha 2781.5 / 2781.5, Beta 1129.75 / 1129.75 | OK |
| good | Finance | 30/11 the statement of November: every line has its operation | 0 line(s) left; the bank says 76244.281 | OK |
| good | HYDRA and the Excel | 30/11 the three balances at the end of the month | bank 76244.281 / 76244.281, Alpha 2781.5 / 2781.5, Beta 1129.75 / 1129.75 | OK |
| mistake | Gérante | 30/11 wants to close November on the 30th | 409 Le mois de novembre 2026 n'est pas terminé. Clôturez-le à partir du 1/12/2026. | OK |
| good | Gérante | 01/12 reads what is missing before « Valider le mois » | 1 paiement(s) de fournisseur sans facture (480,000 TND). 1 saisie(s) de terrain du mois à vérifier. 6 dépense(s) du mois à imputer (chantier, lot ou nature) (6 429,750 TND). Un mois plus ancien est encore ouvert : octobr | OK |
| good | Gérante | 01/12 types the totals of the Excel beside those of HYDRA | 11 totals, all the same | OK |
| good | Gérante | 01/12 closes November | 200 {"month":"2026-11","label":"novembre 2026","closed":true,"scope":"COMPANY","closedAt":"2026-12-01T08:00:05.402350Z","closedBy":"Gérant","reopenedAt":null,"reope | OK |
| mistake | Finance | 01/12 types a payment of 29 November after the close | 409 Le mois du 29/11/2026 est clôturé : choisissez une date dans un mois ouvert. | OK |
| mistake | Achat | 01/12 finds an invoice of 27 November in the car after the close | 200 {"id":"e964cc3f-fc70-47ad-9e36-4b24de01f1c2","orgId":"9267acc0-24e6-43a4-ac8e-bddb504e5cc2","projectId":"08bdb45b-53cc-4b21-891b-31de161346ca","projectName":"Be 409 Facture sans commande ni réception : HYDRA ne peut | OK |
| good | Gérante | 01/12 opens « Marge par prix » of Alpha | sold 11250, left 3471.5; the dashboard says 3471.5 | OK |
| mistake | Chef Beta | 01/12 opens the address of the chantier Alpha | 404 Chantier introuvable. | OK |
| mistake | Gérante of another company | 01/12 tries six addresses of SOC-A | 404, 404, 404, 404, 404, 404 | OK |
| mistake | Gérante | 01/12 types a wrong password before taking the data | 409 Mot de passe incorrect. | OK |
| mistake | Finance | 01/12 wants to take the data of the company | 403 Vous n'avez pas cette permission | OK |
| good | Gérante | 01/12 takes everything: one file | hydra-mes-donnees-2026-12-01.zip, 2691 lines, 23 files, 0 missing; month/compare.py adds up its operations | OK |
| good | Support | 01/12 comes in with the code of the gérante | reads the balance: 76244.281 | OK |
| mistake | Support | 01/12 tries to write | 403 Le support lit, et ne change rien. | OK |
| good | Support | 01/12 two hours and five minutes later, asks again | 401 {"timestamp":"2026-12-01T12:05:00.253Z","status":401,"error":"Unauthorized","path":"/api/cash/pots/92434ebd-2b44-4103-9829-6a51c435b8a7/balance"} | OK |
| good | Gérante | 01/12 finds the door closed, and who read what | Fermé tout seul | OK |
<!-- /199 -->

**Played again on 28/12/2026 with the rules of ROAD-10 and ROAD-11 (T351)**: 96 lines, 50 mistakes, no fault, 22 totals equal; the new lines are in `INVENTED-MONTH.md`.

**Totals beside `analyse.py`**: since T202, 22 figures, all equal: the 19 below, and the three balances added up from the data the gérante took away. The table is the month of T202, with the six steps after it (83 lines). Before: 19 figures, all equal to the millime since T200 (17 of 19 in T199: the money in and out of the bank was 480,000 TND too much, fault F1). The first play had 59 lines and 5 marked `fault`.

**Faults found**: F1 to F8 in `INVENTED-MONTH.md`, corrected in T200. **Not tried**: a real phone; the design faults are in `design-study-2026-12/FAULTS-SEEN.md`.

## What is missing, before (T42)

`frontend/e2e/stories/42-what-is-missing.mjs`: gérante, chef de projet, finance, chef de chantier; pictures at 1280 and 390 px.

<!-- 42 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Chef de projet | opens the contract of ST-1 before the work | 5 things: Le contrat porte la date du 16/11/2026, mais personne ne l'a marqué signé. Personne n'a dit si l'acheteur public doit accepter ST-1 Terrassement. Personne n'a recopié ce que dit le contrat. Personne n'a dit qui | OK |
| good | Chef de projet | nobody said when he starts: is « Accueil » quiet? | no line | OK |
| good | Chef de projet | the contract says that he starts in 5 days | « Accueil » : 1 contract, 2026-12-31 | OK |
| good | Chef de projet | one press on the line of « Accueil » | Il commence le jeudi 31 décembre, dans 5 jours. | OK |
| good | Chef de projet | presses « Répondre » beside the guarantee | the part « Garantie » is on the screen | OK |
| good | Chef de projet | answers that no guarantee is needed | 4 things left, the guarantee left alone | OK |
| good | Chef de chantier | is he asked something more? | contract page 403, « Accueil » no line | OK |
| mistake | Gérante | validates the first attachement although the contract was never signed (the company asks a reason) | 409 Premier attachement, et il manque encore : 12 réponses du contrat manquent : prix, délai, jours qui ne comptent pas, s'il est en retard et 8 de plus. Personne n'a dit qui apporte quoi : matériel, engins, gasoil. Écri | OK |
| good | Gérante | writes why | 200; kept: Le contrat signé arrive lundi | OK |
| good | Chef de projet | the next morning, « Accueil » | quiet: it was said at the attachement | OK |
| mistake | Gérante | opens « Valider le mois »: a delivery has no invoice, a message is not finished, the Excel says 49 000 | MONTH_DELIVERY, MONTH_MESSAGE, MONTH_EXCEL | OK |
| good | Gérante | one press on « Voir la livraison » | /stock/receptions/… | OK |
| good | Gérante | sets « Livraison sans facture » to « Demander un motif » | the four lines of the month are among the controls | OK |
| good | Finance | looks at the month | 403 | OK |
| mistake | Gérante | wants to close without writing anything | the button waits for the reason | OK |
| mistake | Gérante | the same, by the server | 409 CONTROL_REASON_NEEDED | OK |
| mistake | Gérante | closes from two tabs at the same second | closed 1 time | OK |
| good | Gérante | opens the closed month | « La facture arrive lundi » : 1 livraison sans facture validée ce mois. 1 message du chantier pas terminé ce mois. 1 écart avec votre Excel n'a pas de nom. Un mois plus ancien est encore ouvert : octobre 2026. Clôturer n | OK |
<!-- /42 -->

**Faults seen in the pictures and corrected**: a title printed as code on « Valider le mois »; « signé le… » beside « pas marqué signé » (the sentence now says both); a short date on « Accueil » (now « jeudi 31 décembre, dans 5 jours »).

## « Relancer » (T191)

`frontend/e2e/stories/191-remind.mjs`: buyer, finance, chef de projet, conducteur, outside accountant, gérante; pictures at 1280 and 390 px, the French and the Arabic PDF read as pictures.

<!-- 191 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Achat | opens an order awaited in 2 days | nothing is said | OK |
| good | Achat | three days after, presses « Relancer » | Madame, Monsieur, Notre commande BC-2026-0001 du 17/12/2026, pour le projet « PRJ-A Conduite nord », devait être livrée le 23/12/2026. À ce jour, 3 jours après, il nous manque : - 120 ML : T… | OK |
| mistake | Achat | leaves an empty place in the text | the button waits, « Il reste un vide » | OK |
| good | Achat | presses « Faire la lettre »: the PDF is one press further | COU-2026-0001, a PDF of 38 Ko | OK |
| mistake | Chef de projet | writes to the same supplier while the first letter waits | 409 La lettre COU-2026-0001 est déjà faite par Achat Un. Envoyez-la, ou annulez-la. | OK |
| good | Achat | sends it from their mailbox, then says « Par e-mail » | Envoyée le samedi 26 décembre par e-mail (dit par Achat Un). Prochaine relance proposée : samedi 2 janvier, dans 7 jours. Votre délai est de 7 jours. | OK |
| mistake | Achat | says it a second time from another tab | 409 Une autre personne vient de changer cette lettre. Rechargez la page, puis recommencez. | OK |
| good | Achat | the same evening, « Accueil » | quiet | OK |
| good | Achat | 8 days later nothing came: one press on the line of « Accueil » | 1 line; Toujours rien : une nouvelle relance est proposée depuis le vendredi 25 décembre. | OK |
| good | Achat | writes again | Nous vous avons déjà écrit à ce sujet le 18/12/2026 (COU-2026-0001). | OK |
| good | Achat | opens « Le dossier » of the order | the letter, who wrote it, who said it left | OK |
| mistake | Comptable externe | opens the same order | reads what was sent, cannot write | OK |
| good | Achat | the 120 ML arrive | nothing late any more, « Accueil » is quiet | OK |
| good | Finance | the client had to answer, nobody said that he accepted: what does the letter say? | Réponse du client attendue le samedi 5 septembre, il y a 112 jours. « Nous attendions votre réponse au plus tard le 05/09/2026 » | OK |
| good | Finance | « On nous doit », « Date passée »: one press on the late décompte | Paiement attendu le mercredi 16 décembre, il y a 10 jours. Relancer | OK |
| good | Finance | writes it in Arabic | COU-2026-0002, a PDF of 43 Ko, 10056.5 TND to receive | OK |
| mistake | Finance | sees that the letter is for another person, cancels it | COU-2026-0002 : Annulée : Mauvaise personne. A new one can be written: yes | OK |
| mistake | Achat | asks for the letter of the client | 404 | OK |
| good | Chef de projet | ST-1 had to start 6 days ago | Début prévu le dimanche 20 décembre, il y a 6 jours. Before writing: Un travail saisi sur ce chantier attend sa vérification : il a peut-être travaillé. | OK |
| mistake | Chef de projet, Gérante | write to him at the same second | 201 and 409: 1 letter | OK |
| good | Conducteur | is he asked something more? | 200; « Accueil » quiet | OK |
| good | Gérante | sets 3 days between two reminders | 3 | OK |
<!-- /191 -->

**Faults found and corrected, each with its test**: a décompte deposited and not accepted was « paiement attendu », which was false: the letter now waits for « votre réponse »; the warning « il a peut-être travaillé » could never appear, because an entry not yet checked names no contract.

## Contract models in French and Arabic (T179)

`frontend/e2e/stories/179-contract-models.mjs`: gérante, chef de projet, finance, magasinier; pictures at 1280 and 390 px, the PDF in French, in both languages and after the signature read as pictures.

<!-- 179 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Gérante | opens « Modèles de contrat » for the first time | 4 texts, 4 say « À faire lire par votre avocat » | OK |
| good | Chef de projet | opens the tab « Contrat » of ST-1: with which text? | 18 answers are missing, each with the place to answer | OK |
| mistake | Chef de projet | makes it at once, with its blanks | a PDF of 44 Ko; the blanks are read « à compléter » in the paper | OK |
| mistake | Gérante, Chef de projet | she refuses texts with blanks; the chef tries again | 409 18 choses ne sont pas écrites dans le contrat : matricule société, adresse société, matricule sous-traitant, adresse sou… | OK |
| good | Chef de projet | answers the questions, comes back | the page says that the text is old; missing now: nothing | OK |
| good | Chef de projet | makes it again in both languages, with one special condition | 2 texts, the last: Fait le samedi 26 décembre par Chef Projet Un, avec « Pose, avec notre matériel », version 1. a PDF of 61 Ko | OK |
| good | Finance | compares the paper with the contract page | paper 14280.000 TND TTC, page 14280.000 TND TTC | OK |
| mistake | Gérante | writes a word that HYDRA does not know | HYDRA ne connaît pas : {prix du jour}. | OK |
| good | Gérante | adds an article: version 2, « Un nombre est écrit : 10 % » | the 2 texts already made are the same, letter for letter | OK |
| good | Gérante | says that the lawyer read version 2 | 3 texts still say « à faire lire » | OK |
| mistake | Chef de projet, Gérante | make a text at the same second | 200 and 409: Une autre personne vient de faire le texte n° 3. Rechargez la page. | OK |
| mistake | Magasinier | asks for the text and its prices | 403 | OK |
| good | Finance | reads the text; may finance make one? | reads: 200; makes: 403 | OK |
| mistake | Gérante | marks it signed without the scan | « Projet » stays on every page, and the page asks for the scan | OK |
| good | Chef de projet | the scan is there; he tries to make another text | « Copie », a PDF of 44 Ko; another text: 409 Ce contrat est signé : son texte ne change plus. Un changement est un avenant. | OK |
<!-- /179 -->

**Faults found and corrected, each with its test**: on the Arabic page « 14 280,000 » was cut by its space and could be read 280,000 14: the figure now stays in one piece; the columns of the Arabic price table had the widths of the French one, so the amount was cut on two lines; an article whose first paragraph left the text lost its title; « cinquante mille dinars » had one letter too many in Arabic.

## Given against laid, and the fuel (T41)

`frontend/e2e/stories/41-given-against-laid.mjs`: magasinier, conducteur, chef de chantier, finance, gérante; pictures at 1280 and 390 px.

<!-- 41 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Magasinier | opens « Posé » of ST-1: 600 given, 540 laid | 60 to explain in the list and on the page; the lines add up to 540 | OK |
| good | Magasinier | reads whether ST-1 can still use them | Il lui reste 460 ML à poser sur son contrat. Ce qu'il a peut encore servir, et il lui en faudra 400 de plus. | OK |
| mistake | Magasinier | ST-1 lent 50 m to ST-2 and nobody wrote it | Pose a posé 50 ML de plus que reçu, sur ce chantier. Un prêt entre eux ? | OK |
| good | Magasinier | follows the link | the account of ST-2 asks the same question from the other side | OK |
| mistake | Gérante | writes 120 % of offcuts for the pipes | 400 Chutes acceptées : un nombre de 0 à 100, avec deux décimales au plus. Laissez vide pour le chiffre de l'entreprise. | OK |
| good | Gérante | writes 10 %: 60 of 600 is accepted | state SMALL, « chiffre de cette famille »: true | OK |
| good | Conducteur | opens « Gasoil » of last month | 320 L à expliquer, sur 2 lignes. | OK |
| good | Conducteur | looks at the truck without litres and at the new compactor | NO_LITRES, NO_REF: nobody is suspected | OK |
| good | Conducteur | 600 L left the store, 380 L are on the sheets | 220 L to explain; the total of litres stays 380 | OK |
| good | Gérante | opens « Valider le mois » | Gasoil : 320 L à expliquer sur 2 lignes ce mois. | OK |
| good | Conducteur | presses « Terrain dur », then saves: 3 presses | TOLD: « Terrain dur » | OK |
| mistake | Chef de chantier | explains the same line at the same moment, on an old page | 409 Conducteur Un vient de l'expliquer : « Terrain dur ». Rechargez la page. | OK |
| mistake | Magasinier | explains the litres he gave himself | 403 | OK |
| mistake | Chef de chantier | sends a forgotten sheet: 200 L for 5 h | the question comes back: 240 L, LEFT | OK |
| good | Conducteur | types −3, is refused, then writes the figure of the machine: 20 L an hour | SAID, expected 500, OK | OK |
| good | Finance | asks for the page | sees it: her right covers the machines | OK |
<!-- /41 -->

**Fault found and corrected**: the button « Enregistrer l'explication » was in the middle of the panel and not at its foot, so a long panel hid it on a phone; a machine without written litres showed « 0 L » as if somebody had said zero.

## Margin per price (T39)

`frontend/e2e/stories/39-margin-per-price.mjs`: chef de projet, gérante, finance, conducteur, chef de chantier; pictures at 1280 and 390 px.

<!-- 39 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Chef de projet | opens the page of a chantier without a client market | Ce chantier n'a pas de marché client | OK |
| mistake | Chef de projet | the trench is sold 18 and given to ST-1 at 21 | Prévision : 1 prix est acheté au sous-traitant plus cher que vendu. Si tout le travail des contrats se fait : 6 000,000 TND de perte. | OK |
| mistake | Gérante | wants to mark this contract signed | Marquer ce contrat signé ? Prix plus haut que celui du client : « Travail » 21,000 TND HT pour 18,000 TND au plus. Ses lignes, ses quantités et ses prix ne changeront plus que par un avenant. | OK |
| mistake | Gérante | the company blocks this case, and she signs all the same | 409 Prix plus haut que celui du client : « Travail » 21,000 TND HT pour 18,000 TND au plus. Votre entreprise bloque ce cas (Entreprise, onglet « Contrôles »). | OK |
| good | Gérante | puts the rule back to « Prévenir » and signs | the warning stays in the history of the checks | OK |
| good | Gérante | opens the page after the first décompte | 1 prix perd 1 500,000 TND. | OK |
| good | Gérante | compares with the margin of the dashboard | 12449.999 there; the 7 lines add up to 12449.999 | OK |
| good | Gérante | the valves were paid after the last day billed | Pas comptées ici : 5 000,000 TND de dépenses après ce jour. Leur vente viendra avec le prochain décompte. | OK |
| mistake | Finance | paid 650 and said nothing about it | 3 383,334 TND de dépenses n'ont pas d'article : la marge de chaque prix est donc plus basse en réalité. | OK |
| good | Finance | follows « Imputer » and says it was for the trench | the trench loses 2150, the margin of the chantier does not move | OK |
| good | Gérante | filters « Perd de l'argent », then opens the line | the page of the price: contracts, work, expenses | OK |
| good | Gérante | « Exporter Excel » | 200, attachment; filename="marge-par-prix.xlsx" | OK |
| mistake | Chef de chantier | asks for the page | 403: neither the price of the client nor the costs | OK |
| mistake | Chef de chantier of PRJ-B | asks for the margin of PRJ-A | 403 | OK |
| good | Conducteur | opens it on his chantier | sees it | OK |
| mistake | Conducteur | asks for the chantier of somebody else | 404 Chantier introuvable. | OK |
<!-- /39 -->

**Fault found and corrected**: « Reste », the figure of the page, was the last column and outside the screen at 1280 px. It is now beside the state.

## The company leaves with its data, and the support (T201)

`frontend/e2e/stories/201-leave-and-support.mjs`: the gérant of every company of the server, finance, and a person of the support; pictures at 1280 and 390 px. The database was the one of all the stories: 25 invented companies.

<!-- 201 -->
| Kind | Who | What they did | What HYDRA did | |
|---|---|---|---|---|
| good | Gérante | opens « Mes données » | Télécharger tout : 665 lignes et 0 fichier | OK |
| mistake | Gérante | types a wrong password | Mot de passe incorrect. | OK |
| good | Gérante | types the good one: one folder comes | hydra-mes-donnees-2026-12-26.zip, 216 lists. aujourd'hui, samedi 26 décembre, à 12:15, par Gérante Un 668 lignes, 0 fichier, 191 Ko Parti en entier | OK |
| good | Gérante | looks for the other company of the same name in the folder | nothing of it | OK |
| mistake | Finance | opens the address of the page | 403 Vous n'avez pas cette permission | OK |
| mistake | Gérant of the other company | uses the address of this download | 404 Ce téléchargement n'existe pas. | OK |
| mistake | Gérante | opens yesterday's address again | 409 Ce téléchargement n'est plus ouvert : demandez-le à nouveau. | OK |
| good | The gérants of the 25 companies of the server | each takes the data of the company | 20358 lines, 601 files, 0 named as missing; ten lists counted against the database, no number of another company | OK |
| good | Gérante | chooses two hours and says why | Ouvrir jusqu'à 14:16 | OK |
| good | Gérante | opens | La porte est ouverte jusqu'à 14:16 | OK |
| mistake | Gérante | opens a second one on another computer | 409 Un accès est déjà ouvert. Fermez-le d'abord pour en ouvrir un autre. | OK |
| mistake | Support | types a wrong code | Ce code n'ouvre rien : il est mal écrit, terminé ou fermé. Demandez au gérant. | OK |
| good | Support | types the code, in small letters | Support : lecture seule, jusqu'à 14:16. Vous voyez ce que voit « Finance ». | OK |
| mistake | Support | tries to write a supplier | 403 Le support lit, et ne change rien. | OK |
| mistake | Support | tries to take an Excel | 409 Le support ne peut pas ouvrir les fichiers. Demandez-le au gérant. | OK |
| mistake | Support | tries to take the data of the company | 403 Vous n'avez pas cette permission | OK |
| good | Gérante | looks at what was read | Ce qu'il a lu Entreprise et réglages à 12:16 Chantiers à 12:16 À payer à 12:16 Fournisseurs et tiers à 12:16 Accueil à 12:16 Historique Qui a changé quoi, et quand | OK |
| good | Gérante | opens the list of the people | the support is not in it | OK |
| good | Support | opens one more page after the hour | L'accès est terminé. Pour revenir, demandez un nouveau code au gérant. | OK |
| good | Gérante | comes back later | Une facture ne passe pas Ouvert par Gérante Un, vu comme Finance. Entré : Aide Une. A lu : Entreprise et réglages, Chantiers, À payer, Fournisseurs et tiers, Accueil. Fermé tout seul à 12:16 | OK |
| good | Gérante | reads the history | DATA_TAKEOUT_ASKED, DATA_TAKEN_OUT, DATA_TAKEOUT_ASKED, DATA_TAKEN_OUT, SUPPORT_OPENED, SUPPORT_ENTERED, SUPPORT_CLOSED_ALONE | OK |
<!-- /201 -->

**Fault found and corrected**: opened directly, `/support` jumped to « Se connecter »: the person of the support never saw where to write the code.
**Said, not corrected**: the buttons that write stay on the screen of the support; the server refuses them.
