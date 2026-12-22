## Quoi et pour qui
- Tâche :
- Rôle qui gagne du temps :
- Pages touchées (`docs/plan-metier/25-PAGES.md`) :
- Module (`docs/modules/<module>/README.md` mis à jour : oui / sans objet) :

## Règles appliquées (`docs/plan-metier/22-REGLES-INGENIERIE.md`)
- [ ] PERF : listes paginées, pas de N+1, aucune requête nouvelle > 100 ms
- [ ] BE : frontières de module, pas de SQL dans un contrôleur, une action = une transaction, classes ≤ 400 lignes
- [ ] DB : `org_id` + RLS, index commençant par `org_id`, index sur les clés étrangères, argent `numeric(18,3)`
- [ ] FE : OnPush + signals, pas de `subscribe` sans nettoyage, grille commune, propriétés CSS logiques
- [ ] DS : budget de clics respecté (quotidien = 1 clic), couleur + icône + mot, états vide / chargement / erreur / hors ligne
- [ ] La complexité est côté serveur ; l'écran affiche des valeurs prêtes

## Impact (`docs/core/CHANGE-IMPACT.md`)
- Sortie de `python tools/hydra/hydra.py also` ; chaque LOOK / USES : changé, ou « pas concerné, car… » :
- Tables / colonnes touchées, et sortie de `python tools/impact/impact.py who <mot>` :
- Modules lecteurs vérifiés et testés :
- Nouvelle écriture dans la table d'un autre module : non / oui (ADR : …)
- Paramètre configurable ajouté ou changé : non / oui (historisé, figé à la validation)
- `docs/core/IMPACT-MAP.md` régénéré : oui / sans objet

## Tests
- [ ] Permission 200 / 403 sur chaque nouvel endpoint
- [ ] Isolation des entreprises
- [ ] Idempotence (saisie terrain)
- [ ] Chiffres de référence (si un Excel existe)
- Sortie des tests (échecs seulement) :

## Non fait / questions ouvertes
-

## Migration
- `V__…sql` ; `docs/MAP.md` mis à jour : oui / non
