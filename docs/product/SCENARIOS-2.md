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
