# Contrôle — le fichier privé des noms

Ce dépôt est public. Aucun nom réel de société, de projet, de partenaire, de sous-traitant ou de
banque n'y est écrit (D235). Pour lire l'Excel « Caisse des projets », HYDRA a besoin des noms de ses
feuilles et de ses comptes : ils sont dans un fichier privé, `controle-noms.json`, gardé par le gérant.

- **Exemple avec des noms inventés** : `backend/src/test/resources/controle/noms-exemple.json`.
- **Chaque champ est expliqué** dans `backend/src/main/java/tn/hydra/controle/ControleNames.java`.
- **Qui le lit** : le serveur (une fois, au démarrage), `tools/controle/convert.py` et `analyse.py`.

## Installer le fichier

| Où | Comment |
| --- | --- |
| Render | Service de l'API → Environment → Secret Files → nom `controle-noms.json`, coller le contenu, enregistrer. Render le place dans `/etc/secrets/`, où HYDRA le cherche. |
| Serveur réel (`deploy/real`) | Copier le fichier dans `/srv/hydra/files/private/controle-noms.json` (lisible par l'utilisateur 10001), puis redémarrer l'API. |
| Sur un PC | `HYDRA_CONTROLE_NAMES_FILE=<chemin>/controle-noms.json` |

## Sans ce fichier

HYDRA démarre et tout le reste marche : les lignes déjà importées, leurs justificatifs, l'import d'un
`.json`. Seul l'import d'un `.xlsx` répond « il manque le fichier des noms », sans rien changer.

## Règles

- Jamais dans le dépôt, un ticket, un message de commit ou une pull request (`.gitignore` le refuse).
- Une nouvelle feuille dans l'Excel = une ligne de plus dans ce fichier, sans toucher au code.
- Ne pas changer un `id` déjà utilisé : les validations du gérant y sont attachées.
- `HYDRA_PASSWORD_FORBIDDEN_WORDS` (facultatif) : noms refusés dans un mot de passe, séparés par des virgules.
