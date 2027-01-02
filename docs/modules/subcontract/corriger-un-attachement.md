# Spec — A wrong quantity of a validated attachement (T459)

ROAD-16 step 19. Who: the person who writes the attachements (`SUBCONTRACT_WRITE`), alone. Budget: « Corriger une quantité » on the validated paper, the right total, « Enregistrer »: 2 clicks and 1 field.

Before T459 the page said « une erreur se corrige par une quantité négative »: the person had to find the contract, open a new attachement and calculate the difference.

- **CA1 — The right total is typed.** « Écrivez la quantité juste, depuis le début ». HYDRA calculates the difference, more or less, and shows the amount of it before saving.
- **CA2 — The signed paper never changes.** The correction is the next attachement; its note says « Corrige l'attachement n° … ». Both are read.
- **CA3 — A closed month and a payment change nothing.** The correction counts from its own day. When more was paid than the right work, the account says so and the next payment is smaller.
- **CA4 — Same checks.** Above the contract (AC1 to AC7), site proof and validation are those of any attachement.

Front `attachment-form.component` (`correct()`), opened from « Le dossier » of the attachement (`?attachement=corriger&de=`). No new address on the server. Test `subcontract.spec.ts`, story `459-found-late`.
