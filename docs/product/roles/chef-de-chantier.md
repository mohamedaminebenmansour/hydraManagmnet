# Chef de chantier — « Mon chantier aujourd'hui »

Face: **Mode Terrain** (phone), sometimes a tablet in the site office.

## 1. Who he is
Runs one site (or two small ones). Manages own workers + 1–3 sous-traitants, receives
deliveries, holds the site cash (caisse), reports to the conducteur / chef de projet.
Under pressure all day; phone calls every 5 minutes.

## 2. Problems today
| Problem | Consequence |
|---------|-------------|
| Writes the journal de chantier at night or never | No proof of weather, blockages, attendance; office types it again |
| Receives material without checking against the BC | Missing items paid anyway |
| Site cash: receipts lost, bons on paper | Caisse never balances, suspicion |
| Validates sous-traitant quantities from memory | Over-payment or disputes |
| Gets orders by phone from 3 people | Contradictions, no trace |
| Asks for material by WhatsApp | Forgotten requests, urgent purchases at high price |
| Tests (pression, compactage) not recorded before backfill | Re-excavation, client refuses |

## 3. What HYDRA gives him
- **« Journal du jour » built automatically** from what happened in the app: presence
  (own + sous-traitants), quantities declared, deliveries, problems, photos, weather (auto from
  GPS + date). He only adds a voice note and taps « Clôturer la journée ». 1 minute, not 30.
- **À valider** inbox: sous-traitant declarations as cards (photo + quantity + value) →
  swipe right ✔ / left ✖ with voice reason. Bulk validate.
- **Réception livraison**: scan/photo the BL, the expected BC lines are pre-filled, tick what
  arrived, number pad for differences, photo of damage → BL recorded, achats notified.
- **Ma caisse**: float left in big digits; « Bon de caisse » = photo of receipt + amount +
  category tile → done. ⚠ when float < 20 %. « Envoyer mon relevé » in one tap.
- **Demande matériel**: voice or picture tiles of usual items + quantity → goes to achats with
  the chantier and the needed date. He sees its status (⏳ → 🚚 commandé → ✔ livré).
- **Essais**: before backfill, the app reminds: « Tronçon 3 posé — essai de pression ? »
  → photo of the manometer + result → PV generated.
- **Instructions**: orders from the office arrive as tasks (ticket TACHE) with a due time, not
  phone calls; « Fait ✔ » with photo.

## 4. Design and clicks
Home: 📓 Journal du jour (progress ring: 4/6 items done) · ✔ À valider (count) ·
🚚 Réception · 💵 Ma caisse · 📦 Demande · ⚠️ Problème.
| Goal | Clicks | Gain |
|------|--------|------|
| Close the daily journal | 2 | ~30 min/day |
| Validate 10 sous-traitant declarations | 2 (open, « Tout valider ») | ~20 min/day |
| Record a delivery | 3–4 | errors on deliveries |
| Bon de caisse | 3 | lost receipts |
| Material request | 3 | forgotten requests |

## 5. Links
`site-diary` (new) · `ticket` · `stock`/`purchase` (BL, demande) · `cash` (caisse chantier) ·
`workforce` (presence) · `attachement` (validated quantities).
