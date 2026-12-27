# « Dossier pour le client » (T239, D324)

Who gains: the chef de projet and the bureau. At the end the client asks for the file of the works; today somebody looks in five binders for two days.
Now: Marché → Fin de chantier → « Préparer le dossier » → read → « Télécharger le dossier ».

| Rule | |
|---|---|
| **DC1** | In it: the **good** tests, the material the client accepted (also with remarks), the plans in force, the PV de réception. One folder for each, and `liste.xlsx` |
| **DC2** | A failed or a cancelled test, a refused material, an old plan (« remplacé », « refusé », « archivé ») are not in it |
| **DC3** | No amount, no order, no price, nothing of a subcontractor |
| **DC4** | A line without its paper is on the list and is said before the download |
| **DC5** | Tests: `MARKET_READ`. Material: also `PURCHASE_READ`. Plans and PV: also the right to download their folder. What the person may not see is not in their file |
| **DC6** | HYDRA sends nothing to the client: a person downloads, looks, and sends |

Code: back `market/ClientFile`, `GET /api/markets/{id}/client-file` and `/zip` (made while it is sent, never kept); front `features/market/client-file.component.ts`. Test `ClientFileTest`. No migration.
Not in it: signed attachements (the client has his), photos (hundreds; the ones of the month are in « Rapport du mois »), a page for the client to open by himself (T231).
