# Who opens which folder — each company decides

> Decision **D247** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3), task T119, V131. Owner, 24/12/2026: limited at first, and each
> company can make its own configuration.

| Rule | |
|---|---|
| AD1 | Three levels, the nearest wins: the choice made on one chantier, then the choice of the company, then the values of HYDRA (`FolderAccessService.MATRIX`) |
| AD2 | The imported bordereau is in « Bordereaux et DQE » (`02_TECH.BORDEREAUX`), which has its own rights. Values of HYDRA: who works in « Technique » and holds `CLIENT_PRICE_READ`: Chef de projet, Conducteur, Métreur. The rest of « Technique » does not change |
| AD3 | The company chooses in Entreprise, tab « Dossiers » (`ORG_SETTINGS`): folder × role × see, add, download, approve, delete. Any other sub-folder follows its main folder until the company chooses for it |
| AD4 | The choice counts for the chantiers of today and for the next ones. What a person decided on a chantier stays: a rule given there (`folder_access.granted_by`) and a rule removed there |
| AD5 | The gérant always opens everything. A folder where nobody is left is for the gérant alone, it does not open again to the roles of its main folder |
| AD6 | A role that does not see the prices elsewhere can be ticked on the folder of the prices: the screen says that it will read them there |
| AD7 | The bordereau page names the Excel file only to who may open its folder |
| AD11 | (T362) A file made by a job goes in its folder with the right of the job: who may import the bordereau files it, who writes an invoice joins its paper. The folder itself does not open to them |
| AD9 | (D352, V199) The sub-folders match the work: the chef de chantier sees and downloads « Plans » and « Fiches techniques », the magasinier sees, adds to and downloads « Bons de livraison » (`FolderDefaults.ALSO`). Only while the sub-folder follows its main folder: a choice of the company or of a chantier wins, as in AD1 |
| AD10 | (D352) A new company has AD9 at once (`organization.folder_edition` = 2). A company already there keeps its rights until its gérant accepts: a line on his home page, then « Accepter » or « Garder mes accès » in the tab « Dossiers ». Nobody else can answer. « Garder » is not asked again and can be changed later |
| AD8 | The dialog of a chantier sends only what was changed, so the other rules keep following the company |

Where: `security/FolderDefaults`, `FolderDefaultsController` (`/api/folder-defaults`), table `folder_access_default`,
`features/entreprise/folder-defaults.component.ts`, `features/projects/folder-access-dialog.component.ts`. Tests: `FolderDefaultsTest`, `FolderEditionTest`, `folder-defaults.spec.ts`,
`folder-access-dialog.spec.ts`. A new folder that needs its own rights: rows with its whole code in `MATRIX`, and a migration for the folders of today.
