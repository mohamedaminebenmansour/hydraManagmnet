# Plan de déploiement : tout faire marcher avant le code

> Environnement **réel** : hébergement en Tunisie, décision D185 (`docs/product/planning-2026-12-22/3-HOSTING-TUNISIA.md`), installation et sauvegarde : `docs/REAL-SERVER.md`. Cette page décrit l'environnement de test.

État vérifié le 13/12/2026 par les connecteurs Render, Vercel et Supabase (lecture seule).

## Ce qui tourne aujourd'hui

```
Navigateur ──► Vercel « hydra-managmnet » (Angular)
                 │  /api/* réécrit vers  (frontend/vercel.json)
                 ▼
               Render « hydraManagmnet » (Spring Boot, Docker, gratuit, ORÉGON 🇺🇸)
                 │  DB_USER = postgres (propriétaire, RLS ignorée)
                 ▼
               Supabase « hydra » (Postgres 17, eu-west-1 Irlande 🇮🇪)
                 + Storage, seau privé « documents » (fichiers)
```

Le reste : service Render `hydra` **suspendu** le 13/12 ; projets Vercel `hydra-web` et
`hydra-frontend` probablement anciens ; projet Supabase `hydra-v0` (mobile) en pause.

## Problèmes, par ordre

| # | Problème | Effet | Qui |
|---|---|---|---|
| D1 | Serveur en Oregon, base en Irlande | Chaque requête SQL traverse l'Atlantique : lenteur | Claude prépare, vous cliquez |
| D2 | Pas de contrôle de santé sur Render | Render ne voit pas quand l'app est cassée | Vous (2 min) |
| D3 | Aucune sauvegarde planifiée hors Supabase | Perte de données possible sur l'offre gratuite | Claude (GitHub Actions) |
| D4 | Fichiers de config périmés (`vercel.json` racine, ancien `render.yaml`) | Trompent la personne qui déploie | **Corrigé** sur `fix/a0-security-deps` : la vraie config Vercel est `frontend/vercel.json` |
| D7 | Vercel construit avec Node 26, la CI avec Node 20 | Une version peut compiler et l'autre non | **Corrigé** (T11) : CI en Node 22, `frontend/package.json` demande `^22.12 \|\| >=24` (Vercel le lit). À vérifier sur le premier déploiement |
| D5 | Offres gratuites : Render dort après 15 min, Supabase se met en pause | Premier écran lent ; base en pause si inactive | Décision budget |
| D6 | Connexion en `postgres` | Aucune protection RLS entre entreprises | Étape A1 (code + migration) |

## Étapes

### D2 — Contrôle de santé (vous, 2 minutes)
1. https://dashboard.render.com → service **hydraManagmnet** → **Settings**.
2. Section **Health Checks** → **Health Check Path** : `/health` → **Save Changes**.

### D1 — Déménager le serveur à Francfort (gratuit, sans coupure)
Render ne déplace pas un service existant : on en crée un nouveau à côté.
1. Render → **New** → **Blueprint** → dépôt `hydraManagmnet`, branche `main`
   (`render.yaml` crée le service `hydra-api-fra` en région `frankfurt`).
2. Copier les 12 variables du service actuel (Render → Environment, mêmes valeurs).
3. Attendre le déploiement, ouvrir `https://<nouveau>.onrender.com/health` → `UP`.
4. Changer l'URL dans `frontend/vercel.json` (PR), Vercel redéploie.
5. Tester connexion, un écran de liste, un envoi de fichier.
6. Suspendre l'ancien service Oregon (réversible). Supprimer après une semaine.

Claude peut mesurer avant / après le temps de réponse de `/health` et d'un écran.

### D3 — Sauvegarde automatique
Une tâche GitHub Actions chaque nuit : `pg_dump` de la base, **chiffré**, envoyé dans un
seau privé (Supabase Storage ou Cloudflare R2), 30 jours gardés.
⚠ Pas en « artifact » GitHub : le dépôt est public, les artifacts seraient lisibles.
Un essai de restauration sur une base vide chaque mois : une sauvegarde jamais restaurée
n'est pas une sauvegarde.

### D5 — Gratuit ou payant
| Usage | Suffisant |
|---|---|
| Développement, démonstration | Gratuit partout |
| Pilote réel sur chantier | Render Starter (~7 $/mois, ne dort pas) ; Supabase Pro (~25 $/mois : pas de pause, sauvegardes quotidiennes) quand les données deviennent réelles |

Vérifier les prix du jour sur les sites ; ils changent.

### D6 — Rôle `hydra_app` (étape A1, après D1–D3)
Migration avec les règles RLS, création du rôle, tests CI en `hydra_app`, puis
changement de `DB_USER` sur Render. Ne **jamais** changer `DB_USER` avant la migration :
les 21 tables à RLS deviendraient vides.

## Vérification finale « tout est connecté »

- [ ] `https://<api>/health` répond `UP` en moins de 1 s (serveur réveillé)
- [ ] Le front Vercel se connecte et affiche une liste
- [ ] Un fichier envoyé se retrouve dans le seau Supabase `documents`
- [ ] La sauvegarde de la nuit existe et a été restaurée une fois
- [ ] Les alertes Dependabot critiques sont à zéro
