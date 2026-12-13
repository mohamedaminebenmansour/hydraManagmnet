# 30 — Notifications : prévenir la bonne personne, sans fatiguer personne

> Complète 18 §S8 (« Mes actions », résumé quotidien, notifications nées d'événements).
> Verdicts : **GARDER**, **CHANGER**, **AJOUTER**, **REPORTER**, **VALIDER D'ABORD**.

## 1. Le problème

Trop de notifications = plus personne ne les lit, et le jour où c'est grave, on rate l'alerte.
Les guides pratiques convergent (pas d'étude scientifique solide, chiffres à valider chez nous) :
seules les choses urgentes doivent interrompre ; le reste se regroupe en résumé ; le niveau « critique »
doit rester **rare** pour garder son sens. Procore, par exemple, envoie par défaut beaucoup de courriels
et renvoie l'utilisateur au chef de projet pour les régler : c'est exactement ce qu'il faut éviter.

Idée du porteur du projet, vérifiée :

| Idée | Verdict | Pourquoi |
|---|---|---|
| Un système de notifications | GARDER | Sans lui, l'information reste dans WhatsApp. |
| Le patron ne doit pas tout recevoir | GARDER | Le patron reçoit l'**urgent** et un **résumé** ; le reste va au responsable du sujet. Il voit tout sur son tableau de bord, sans être dérangé. |
| Réglable par rôle | GARDER | Défauts par rôle, puis société, puis personne. |
| Si c'est grave, envoyer partout (appli, SMS, WhatsApp, courriel) | CHANGER : **partout, mais en escalier** | Envoyer tout en même temps sur 4 canaux fatigue aussi. On envoie d'abord dans l'appli ; sans réponse après quelques minutes, WhatsApp ; puis SMS ; puis la personne suivante. C'est le modèle des centres d'astreinte (PagerDuty). |

## 2. Quatre niveaux

| Niveau | Sens | Exemples | Canaux | Peut être coupé ? |
|---|---|---|---|---|
| **P1 Urgent** | Danger, argent perdu, chantier arrêté. **À traiter maintenant.** | Accident / blessé ; caisse avec écart > seuil ; vol ; chèque ou virement rejeté ; ordre d'arrêt du maître d'ouvrage ; caution qui expire dans < 7 jours sans renouvellement | Appli (son spécial) → WhatsApp → SMS, en escalier ; **accusé « Je prends »** obligatoire | **Non** (verrouillé) |
| **P2 À faire** | Quelqu'un attend ma décision | Dépense à valider ; demande de paiement ; attachement à valider ; réserve à lever ; livraison à recevoir | Appli + push ; si non lu après le délai du rôle (ex. 4 h) : un rappel WhatsApp | Canal oui, niveau non |
| **P3 Info** | Bon à savoir, rien à faire | Ticket clos ; paiement reçu ; document validé | Appli seulement + **résumé** (7 h et 17 h, réglable) | Oui |
| **P4 Trace** | Historique | Toute autre modification | Rien n'est envoyé ; visible dans l'historique et le fil | — |

Règles :

| ID | Règle |
|---|---|
| NOT-01 | La liste des événements P1 est **courte et fixée** par HYDRA (≤ 10 types). Une société peut **baisser** un P1 en P2 seulement avec motif tracé ; elle ne peut pas en ajouter plus de 3. |
| NOT-02 | La boîte « **Mes actions** » dans l'appli est la vérité. Push, WhatsApp, SMS et courriel ne sont que des **rappels** qui y renvoient. Si un canal échoue, rien n'est perdu. |
| NOT-03 | Une notification va au **responsable** du sujet (porteur de caisse, chef du chantier, valideur). Le patron reçoit : les P1, le résumé quotidien, et ce qu'il a lui-même à valider. |
| NOT-04 | **Regroupement** : plusieurs événements sur le même objet = une seule notification mise à jour (« 5 nouvelles dépenses à valider »), pas cinq. |
| NOT-05 | **Plafond** : au plus N push par personne et par heure (ex. 6) hors P1 ; au-delà, regroupement automatique. |
| NOT-06 | **Heures calmes** par personne (ex. 20 h – 6 h, vendredi après-midi au choix) : seuls les P1 passent. |
| NOT-07 | **Escalade P1** : appli tout de suite ; WhatsApp à +2 min ; SMS à +5 min ; sans « Je prends » à +15 min, la personne suivante de la chaîne (chef → conducteur → patron) reçoit à son tour. |
| NOT-08 | Chaque notification enregistre : à qui, quand, par quel canal, livrée ou non, lue quand, prise en charge par qui. C'est une **preuve que l'information a circulé**, pas un outil pour accuser (voir 31). |
| NOT-09 | Pas de donnée sensible dans WhatsApp, SMS ou courriel : pas de RIB, CIN, montant détaillé de salaire. Un titre court + lien vers l'appli. |
| NOT-10 | Langue de la personne (FR ou AR), pictogramme du type d'événement en tête du message. |
| NOT-11 | Mesure mensuelle par type : nombre envoyé, % lu, délai de prise en charge. Un type ignoré à plus de 80 % est **proposé** au gestionnaire pour baisser de niveau. |

## 3. Réglages : trois couches

Modèle repris des moteurs de notification (Novu) : la couche la plus précise gagne, sauf si l'événement est verrouillé.

1. **HYDRA (défauts par rôle)** — tableau §4, déjà utile sans rien régler (règle STD-01 de 29).
2. **Société** — « Nos règles » : délais de rappel, heures du résumé, seuils (écart de caisse, montant).
3. **Personne** — canaux préférés, heures calmes, résumé oui/non. Elle ne peut pas couper un P1 ni une action qui l'attend (seulement le canal du rappel).

## 4. Défauts par rôle (extrait)

| Événement | Ouvrier / ST | Chef chantier | Conducteur | Magasinier | Finance | Patron |
|---|---|---|---|---|---|---|
| Accident signalé | — | P1 | P1 | — | — | P1 |
| Écart de caisse > seuil | — | P1 (si sa caisse) | — | — | P1 | P1 |
| Mon entrée rejetée | P2 | — | — | — | — | — |
| Entrée terrain à valider | — | P2 | P3 | — | — | — |
| Dépense à valider | — | — | P2 (si valideur) | — | P2 | P2 au-dessus d'un seuil |
| Livraison annoncée | — | P3 | — | P2 | — | — |
| Paiement ST à préparer (client a payé) | — | — | P3 | — | P2 | P3 |
| Caution expire < 30 j / < 7 j | — | — | — | — | P2 / P1 | P3 / P1 |
| Réserve du bureau de contrôle | P2 (si assigné) | P2 | P2 | — | — | P3 |
| Décompte payé par le client | — | — | P3 | — | P3 | P3 |

Le patron reçoit **peu de P2** : seulement ce qu'il valide lui-même. Tout le reste est dans son tableau
de bord et dans le résumé.

## 5. Les canaux

| Canal | Usage | Coût / contrainte (à confirmer par devis) |
|---|---|---|
| Appli (« Mes actions ») | Toujours, source de vérité | Gratuit |
| Push mobile (FCM / APNs) | P1, P2 | Gratuit |
| Courriel | Résumé, documents | Quasi gratuit |
| **WhatsApp Business Platform** | Rappel P2, escalade P1 | Accord (opt-in) de la personne obligatoire ; messages hors fenêtre de 24 h = **modèles** pré-approuvés par Meta, catégorie « utilité » (pas de publicité, sinon reclassé). Prix par message : Tunisie dans « reste de l'Afrique », environ 0,004 $ par message utilité selon les grilles relayées, plus la marge du fournisseur (0,006–0,009 $ chez d'autres). |
| **SMS** | Escalade P1, quand il n'y a pas d'internet | Via API d'un opérateur tunisien (contrat entreprise, nom d'expéditeur validé) ou un agrégateur. Indicatif : 0,1–0,2 TND par SMS en local, ~0,2 $ via un agrégateur international. |
| Appel vocal automatique | — | REPORTER |

## 6. Technique

| ID | Règle |
|---|---|
| NTT-01 | Les modules publient des **événements métier** après commit (table outbox) ; ils n'appellent jamais la notification directement (18 EX-S8.4). |
| NTT-02 | Un module `notification` dans le monolithe : règles (niveau, destinataires selon le rôle et le projet), préférences, regroupement, heures calmes, escalade, puis **une file par canal** avec reprises et clé d'idempotence (pas deux SMS pour la même alerte). |
| NTT-03 | Chaque canal derrière un adaptateur (`PushSender`, `WhatsAppSender`, `SmsSender`, `MailSender`) : changer de fournisseur SMS = un adaptateur. |
| NTT-04 | Les escalades et résumés sont des tâches planifiées persistées en base (elles survivent à un redémarrage). |
| NTT-05 | Un outil externe (Novu auto-hébergé) n'est pas nécessaire pour 10 sociétés et 200 personnes : REPORTER. |

## 7. Étapes (une branche chacune)

| Étape | Contenu |
|---|---|
| N1 | Table outbox + événements des modules existants (tickets, documents) ; boîte « Mes actions » alimentée par les événements |
| N2 | Moteur de règles : niveaux, défauts par rôle (§4), regroupement, plafond |
| N3 | Push mobile (avec l'appli Flutter, `docs/product/MOBILE-APP.md`) + préférences personne |
| N4 | Résumé quotidien par courriel |
| N5 | Escalade P1 + « Je prends » + WhatsApp (après opt-in et modèles approuvés) |
| N6 | SMS (après devis opérateur) |
| N7 | Mesures (NOT-11) et réglages société dans « Nos règles » |

## 8. Questions pour les patrons (à ajouter à 28)

- Quels événements doivent vous **réveiller la nuit** ? (proposer la liste P1)
- Qui est le suivant si le chef de chantier ne répond pas en 15 minutes ?
- Acceptez-vous WhatsApp professionnel avec un numéro au nom de la société ?
- À quelle heure voulez-vous votre résumé ?

## 9. Décisions proposées

- **D68** Quatre niveaux P1–P4 ; P1 courts, fixés et verrouillés.
- **D69** « Mes actions » est la vérité ; les autres canaux sont des rappels.
- **D70** Escalade P1 en escalier avec accusé « Je prends ».
- **D71** Défauts par rôle → société → personne ; le patron reçoit l'urgent et le résumé.
- **D72** Module notification dans le monolithe, adaptateurs par canal.

## Sources

- Fatigue et niveaux : [Courier, 7 stratégies](https://www.courier.com/blog/how-to-reduce-notification-fatigue-7-proven-product-strategies-for-saas) ; [SuprSend](https://www.suprsend.com/post/reduce-notification-fatigue-without-losing-engagement) ; [Notigrid, plafonds](https://notigrid.com/blog/notification-rate-limiting-alert-fatigue) ; [Userintuition, pertinence](https://www.userintuition.ai/reference-guides/notifications-that-help-not-harm-researching-relevance/) (guides de fournisseurs)
- Escalade : [PagerDuty, escalation policies](https://support.pagerduty.com/docs/escalation-policies) ; [PagerDuty, notification rules](https://support.pagerduty.com/docs/notification-rules) ; [PagerDuty, dynamic notifications](https://support.pagerduty.com/docs/dynamic-notifications)
- Procore : [Email notification settings](https://support.procore.com/tc/Tucker/External_User_Guides/Shared_Content/Email_Notification_Settings) ; [digest workflows](https://en-au.support.procore.com/faq/when-are-email-notifications-sent-from-workflows)
- Préférences en couches : [Novu, preferences](https://docs.novu.co/platform/concepts/preferences)
- WhatsApp : [Meta, opt-in](https://developers.facebook.com/documentation/business-messaging/whatsapp/getting-opt-in) ; [Meta, catégories de modèles](https://developers.facebook.com/documentation/business-messaging/whatsapp/templates/template-categorization) ; [prix par pays (relais)](https://whatsarab.com/whatsapp-pricing) ; [Plivo Tunisie](https://www.plivo.com/whatsapp/pricing/tn/)
- SMS Tunisie : [sent.dm, guide Tunisie](https://www.sent.dm/resources/tunisia-sms-guide) ; [Orange, API SMS](https://developer.orange.com/apis/sms/getting-started) ; [INTT, consultation SVA](https://intt.tn/upload/files/Consultation%20publique%20%20sur%20l'%C3%A9volution%20des%20SVA%20en%20Tunisie.pdf)

Prix et règles WhatsApp / SMS à confirmer par devis écrit avant N5 et N6.
