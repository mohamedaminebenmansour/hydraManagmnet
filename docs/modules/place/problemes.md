# Problems: from « it happened » to « here is what works » (T267 to T270, T273, D338)

| Rule | |
|---|---|
| **PB1** A problem is a ticket | Type `PROBLEME`, its rights, its comments, its photos, its verification. `plc_problem` adds only the kind, the place, the times and the numbers |
| **PB2** Three questions | What kind, where, a few words; a photo and « qui est concerné » if wanted. Everything else has a value already |
| **PB3** The kinds are the company's | List « Sortes de problème ». A kind taken off keeps its past. **One list for every door** (T344, `ProblemKinds`): « Signalements », the map, the voices and the phone. A ticket keeps the word of its day (`ticket.category_word`; empty = before V213, the word of its category). A kind of the first day has a code that never changes, so an old phone app is still understood, even for a kind taken off. The last kind cannot be taken off |
| **PB2b** Where | On a line, on a piece of a structure (T277), or a point of the map. One of them, never two |
| **PB4** Three times | It happened (a person, now by default), it was said (HYDRA), it was solved (a person). The duration is between the first and the third. The time of the clock is kept, not a rounded day |
| **PB5** Asked at the end only | What worked (required), hours lost in all, estimated cost (both free). « Je ne sais pas » is an answer: an empty field is not zero |
| **PB6** The cost is an estimate | In no account, no margin, no décompte. Seen by who has `COST_READ` on the chantier and by who wrote it; the others do not learn that there is one |
| **PB7** Never a fault | « Qui est concerné », not « responsable ». No score, no ranking of persons or subcontractors |
| **PB8** The middle, not the average | The usual duration is the median: one problem of two months must not make all the others look long. Under three problems solved, the number is written « trop peu » |
| **PB9** « Déjà vu » | Three solved problems of the same kind, those of this chantier first, then the newest, with what worked and the time. The rule is written under them. Nothing is recommended |
| **PB10** Who may solve | The rules of the ticket: the person in charge, or who said it if nobody is in charge |
| **PB11** The history of a place | Touch a part of the strip or of the map: steps, photos (time, place, accuracy), measures, problems, difficult places, on these metres. Newest first, 100 at most and it says so. No amount |
