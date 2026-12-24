# Spec — « Catalogue »: the materials, their characteristics, our code (T136)

> **Accepted by the owner on 24/12/2026 (D259). Step C1 is built (T136, V145); C2 (T137) and C3 (T139) are not.** Owner's words: « each supplier have their code and we need to make our code »,
> « the company match it manually if something wrong », « always make it configurable ». Every reference, price and supplier below is invented.
> The engineering tables (§3, §4) are read by the owner's engineer. A mistake there is corrected on the page « Familles et caractéristiques », without a developer.

## 1. Purpose
Three suppliers write the same flange in three ways, with three references. Without one material of ours behind them, a comparison of prices compares nothing, the stock is split, and the price history is lost.
The catalogue says **what a material is** (family and characteristics), gives it **one code of ours**, and keeps **what each supplier calls it**.

**What it is not**: a list of thousands of articles entered before anyone needs them, nor a matching that decides alone.

## 2. Three things that are not mixed
| Thing | Example | Who gives it |
|---|---|---|
| The material | Robinet-vanne, DN 100, PN 16, short body | Us, once |
| Our code | `RVA-100-01` | HYDRA; a person may correct it, the old one still finds the material |
| The name at a supplier | « 77V100 », « VANNE ELAST. MEPLAT DN100 » | The paper; linked by a person (`supplier_item_name`, V144) |

## 3. Families and characteristics
These are the **first values**: a company gets them once, then they are its own (CA13).

**Identity**: when one of these differs, it is another material. **Said**: kept and shown, does not make another material.

| Code | Family | Identity | Said |
|---|---|---|---|
| `TPE` | Tube PEHD | DE, PN, SDR, PE 100 / PE 80, use (water, gas, sewer) | coil or bar, its length |
| `TFO` | Tuyau fonte ductile | DN, class, joint (automatic, locked), lining | length of the pipe |
| `TPV` | Tube PVC | DE, PN (pressure) **or** SN (sewer) | bar length |
| `CLT` | Collet PEHD | DE, PN, SDR | |
| `BRI` | Bride (loose, flat, to weld, blind) | type, DN, DE of the pipe, PN, material | thickness, coating |
| `MAN` | Manchette à brides | DN, length, PN, material, with puddle flange or not | coating |
| `MCH` | Manchon | DE, PN, way of joining | |
| `COU` | Coude | way of joining, DN or DE, angle, PN, material | radius |
| `TEE` | Té | way of joining, DN or DE, branch, PN, material | |
| `RED` | Réduction, cône | way of joining, both diameters, PN, material | concentric or not |
| `RVA` | Robinet-vanne | DN, PN, body short (F4) or long (F5), ends | brand, turning direction |
| `VPA` | Vanne papillon | DN, PN, wafer or lugged, control | brand |
| `CLA` | Clapet | DN, PN, type | brand |
| `RFL` | Robinet à flotteur | DN, PN | brand |
| `VEN` | Ventouse | DN, PN, single / double / triple function | brand |
| `CPT` | Compteur | DN, PN, type, length | brand, pulse output |
| `LIM` | Limiteur de débit | DN, PN, **flow set** (m³/h) | brand |
| `JDM` | Joint de démontage | DN, PN, locked or not | travel |
| `JPL` | Joint plat | DN, PN, material, thickness | |
| `CRE` | Crépine | DN, ends (threaded, flanged), material | |
| `BOU` | Boulon, écrou, tige | diameter, length, class (4.8, 8.8), coating | with nut and washers |
| `CIM` | Ciment | type, strength class | bag weight (it is a unit, §5) |
| `ACI` | Acier à béton | diameter, grade | bar length |
| `GRA` | Granulats | kind, size 0/d | origin |
| `DIV` | Divers | name | |

« Way of joining » has four choices at the start: bout à bout, électro-soudable (« E/S »), à brides, fileté.

## 4. What an engineer checks, and a program gets wrong
1. **DN is not DE.** A PEHD pipe is sold by its outside diameter (DE 110), a flange by its nominal one (DN 100). They are two fields. Usual pairs: DE 63 / DN 50, 75 / 65, 90 / 80, 110 / 100, 160 / 150, 225 / 200. A flange for PEHD carries **both**.
2. **PN decides the holes.** Up to DN 150, PN 10 and PN 16 flanges are drilled the same way (EN 1092); from DN 200 they are not (8 holes against 12). A missing PN is a question to the supplier, never a guess.
3. **PN alone does not say the wall.** For a PEHD pipe: PE 100, SDR 17 = PN 10; SDR 11 = PN 16. With PE 80 the same SDR holds less.
4. **Quarter turns.** Coude 1/4 = 90°, 1/8 = 45°, 1/16 = 22°30, 1/32 = 11°15.
5. **« 100/250 » has three meanings**: a sleeve DN 100 of 250 mm; a reducer DN 100 to DN 250; a flange DN 100 for a pipe of 250. The family decides, and when it cannot (« 80/75 »: 75 cm or 750 mm?), it is a doubt.
6. **The same shape is not the same part.** A flanged elbow and a PEHD elbow to weld of the same size share neither their use nor their price: the way of joining is part of the identity.
7. **A setting is an identity.** Two flow limiters DN 80 set at 10 and at 20 m³/h are two materials.
8. **DN 60 and DN 65** are close and sometimes sold one for the other: never joined alone (Q3).
9. **Weights are calculated**, not typed: steel bar kg/m = d² / 162 (d in mm); HA 12 = 0,889 kg/m. It gives the factor between a bar, a metre and a kilogram.

## 5. Rules
- **CA1 — One material, one identity.** The family and its identity fields make a key; the company has it once. Entering it twice opens the first one.
- **CA2 — What is missing is said.** A material without its PN is « à compléter ». It is never taken as equal to the one that has it.
- **CA3 — Our code: family, main size, order of creation.** `RVA-100-01`, then `RVA-100-02`. HYDRA gives it. A person may correct it; the old code still finds the material, and no code is ever given to another one, even after a material is stopped.
- **CA4 — The meaning lives in the fields.** The code helps the eye and the voice on the telephone; nothing is ever read from it. A code holding every characteristic (`RVA100PN16F4EPDM…`) breaks at the first correction, and nobody types it.
- **CA5 — Our name is written by HYDRA** from the fields, always in the same order: « Robinet-vanne DN 100 PN 16 court (F4) ». For `DIV` a person writes it.
- **CA6 — A supplier's name is linked by a person, once**: supplier + reference + words + unit → our material and the factor. The reference alone is not enough: one reference is printed for several lengths.
- **CA7 — HYDRA reads the words and proposes**, with fixed rules: family, sizes, PN, length, angle. It shows which characteristics agree, which differ and which are missing. At most three proposals; none is better than a wrong one.
- **CA8 — A wrong link is corrected by hand** by the person who may enter quotes: from this day only, or also on the lines already entered (HYDRA shows how many before). Who, when and what it was stay in the history.
- **CA9 — Two sheets for one material are joined by a person.** The one that leaves keeps its code, its moves and its orders, and points to the one that stays. Nothing is deleted. It can be undone.
- **CA10 — A price that is far away is a doubt about the link.** An offered price under a third or over three times the middle of the known prices of the same material and unit is said: « Vérifier que c'est le même matériel ». It blocks nothing.
- **CA11 — The unit is ours.** U, m, m², m³, kg, L. « Pcs », « Unité », « ML » are read as ours; a bag or a bar keeps a factor.
- **CA12 — The brand is not the identity** (Q4), except when it is **imposed**, with a reason from the list of the company: the client's specification names it, the part cannot be replaced by another,
  warranty or certification, other dimensions or connection. Then it makes another material. Otherwise it belongs to the line of the quote (C2).
- **CA13 — The company changes the settings.** Families, characteristics, choices, what is required, what makes another material, the order of the name, the prefix, the unit proposed. Nothing is deleted, only stopped.
  Before saving, HYDRA says how many materials change and shows examples. When two materials would become one, nothing is saved and the pairs are shown.
- **CA14 — The unit of a used material is locked** (moves, orders, quotes): « m » changed to « barre » would make the old quantities false. Create the right material instead.
- **CA15 — `ITEM_WRITE` creates and corrects materials**: gérant, `ACHAT`, and the roles of a company that had `STOCK_ADMIN`. The others choose from the list. The company gives it to another role on the page of roles.

### Example (invented)
| Supplier | Reference | Words | Price |
|---|---|---|---|
| FRN-A | 77V100 | VANNE ELAST. MEPLAT DN100 PN16 | 300,000 |
| FRN-B | RV-F4-100 | R. Vanne F4 DN 100 | 320,000 |
| FRN-C | 5510 | Joint plat DN 100 | 4,000 |

FRN-A: all the characteristics are read, `RVA-100-01` is proposed. FRN-B: « PN non écrit », proposed with this doubt; the person asks, then links. FRN-C: another family, never proposed.
If somebody links FRN-C to `RVA-100-01` by mistake, 4,000 against 310,000 is said (CA10).

## 6. Records
| Table | Change |
|---|---|
| `item_family`, `item_trait` (V145) | the settings of one company; an article keeps the id of a characteristic and the key of a choice, so a new word changes no value |
| `stock_item` (V30) | + `family_id`, `traits` (jsonb, checked by the server), `identity_key` (unique per company among active materials), `main_size`, `to_complete`, `brand`, `brand_reason_id`, `version` |
| `item_code_counter` (V145) | company, prefix, size, last number: no two people get the same code |
| `item_old_code` (V145) | a corrected code, still searched, never given again |
| `supplier_item_name` (V144) | nothing: it already holds supplier, name, unit, material, factor, with its history |
| `supplier_quote_line` (V144) | + `brand` (C2) |

Code: `stock/catalogue/` — `ItemIdentity` (pure rules: key, name, size, missing), `FirstFamilies` (first values), `Families`, `ItemCodes`, `ItemService`, `ItemQuery`, `CatalogueSettings`; `/api/items`, `/api/item-settings/families`.

Existing materials and codes stay as they are, « Sans famille », until somebody gives them a family. Moves, orders and invoices keep pointing to the same `stock_item`.
**Step 1 of the quotes does not wait for this**: a quote line points to a `stock_item`; the catalogue only makes that sheet richer.

## 7. Screens
| Screen | For | Main act |
|---|---|---|
| `/stock/articles` | Buyer, storekeeper | Filters state, family, size; the search reads the name (with its PN), the codes and the supplier's names; « Nouvel article » = family, then only its fields |
| `/stock/articles/reglages` | `ORG_SETTINGS` | Families and characteristics (CA13) |
| A quote, a need | Buyer | « Créer cet article » at the end of the list: same form, then the material is chosen |
| A material | All | Characteristics, names at the suppliers, stock, prices |
| « Noms à vérifier » (C2) | Buyer | Words of the supplier on the left, proposals on the right; « C'est le même », « Nouveau matériel » |

A foreman still types « vanne 100 » and finds it: the search reads our name, our code and the names of the suppliers.

## 8. Entering the materials after deployment
1. An Excel model per family (a column per characteristic), through `imports`: nothing is written before the review.
2. The review sorts the rows: new, already there, same as another row of the file, to complete, refused with the reason.
3. Or nothing at all: the materials are created while the first quotes are entered. **Recommended**: load the 150 to 300 that the company really buys, not a manufacturer's catalogue.
4. An Excel made by an AI is an entry like another: it passes the review and is **never** written straight to the base. Its links between suppliers are proposals.

## 9. What was learnt from the applications already tried
| Seen | Here |
|---|---|
| Family + size + PN + length read from the words: right idea | Kept (CA1, CA7), as a proposal |
| The names of the suppliers were saved but not read again when matching: a correction by hand was lost at the next quote | The taught name is read **first** (CA6) |
| One material created alone for each new wording | A person decides (CA7) |
| A missing PN joined to the first one found | « À compléter » (CA2) |
| A flanged tee and a tee to weld in one family; a gate valve named a butterfly valve | Way of joining in the identity; separate families (§3) |
| « 90° DE 200 » read as DN 90 | An angle is read before a size |
| Joining two materials deleted one | CA9 |

## 10. Steps and tests
| # | Content | Migration |
|---|---|---|
| **C1, done (T136)** | Settings, families, characteristics, key, code, name, imposed brand; form; « à compléter » | V145 |
| **C2 (T137)** | Reading of the words (list of the company) and proposals on a quote line; « Noms à vérifier »; CA8, CA10 with its limits as settings; brand on a line | small |
| **C3 (T139)** | Import per family with its review; joining two sheets | small |

Tests: CA1 to CA12, one each; fifty invented wordings with the expected reading, wrong ones included; two people creating at the same moment get two codes; 200 / 403; another company sees nothing.

## 11. Answers of the owner (24/12/2026)
| # | Question | Answer |
|---|---|---|
| Q1 | Code `RVA-100-01`? | Yes, and a person may correct it (CA3) |
| Q2 | « E/S » before a PEHD part? | Électro-soudable |
| Q3 | May a DN 60 replace a DN 65? | Two materials; nothing joins them alone |
| Q4 | Does the brand make another material? | No, except the cases of CA12 |
| Q5 | Who creates a material? | The buyer too; the storekeeper and the foreman choose (CA15) |
