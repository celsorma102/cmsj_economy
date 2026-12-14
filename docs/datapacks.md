# Customizing CMSJ Economy with datapacks

**English** | [Português](datapacks.pt-BR.md)

Everything below is reloaded with `/reload`, without restarting the server. To check the result:

- `/economia catalogo`: how many items the market has.
- `/economia item <id>`: an item's category, base price and premium.
- `/economia config`: what `settings.json` changed from the defaults.
- `/economia eventos`: the loaded seasonal events and when each one happens.

Errors (missing item, invalid JSON) show up in the server log and don't break the rest.

## 1. Market catalog

Files in `data/<namespace>/cmsj_economy/market_items/*.json`. The mod ships one file per category, such as
`cmsj_economy:ores` and `cmsj_economy:blocks`.

```json
{
  "category": "ores",
  "items": {
    "minecraft:coal": 60,
    "minecraft:diamond": { "price": 12000, "buy_premium": 5.0 },
    "minecraft:ender_pearl": { "price": 400, "sell_only": true },
    "#c:ingots": { "price": 400 },
    "create:brass_ingot": { "price": 500, "category": "ores" }
  },
  "remove": ["minecraft:dirt", "#minecraft:logs"]
}
```

| Field | What it does |
|---|---|
| `category` | The file's default category. Values: `blocks`, `ores`, `tools`, `combat`, `redstone`, `farming`, `food`, `mob_drops`, `misc`. |
| `items` | Map of item → base price **in cents** (`60` = $0.60). Accepts the long form with `price`, `sell_only`, `buy_premium` and `category`. |
| `sell_only` | `true`: players can only sell this item; the market never sells it (default `false`). The mod uses it on items that lead straight to the endgame. |
| `buy_premium` | Multiplier on the buying price only (default `1.0`). Makes buying more expensive without forbidding it. The mod uses it on diamond, netherite and items from other dimensions. |
| `#tag` | Puts every item in the tag on the market at that price. |
| `remove` | Ids or `#tags` that leave the market. |

**Order of priority:**
1. Tag entries go in first.
2. Then id entries, which always beat tag ones.
3. Finally, the removals and the `not_sellable` tag.

Between files, those later in the alphabetical order of their id win.

**Replacing one of the mod's files:** create a file at the same path, for example
`data/cmsj_economy/cmsj_economy/market_items/ores.json`. It replaces the whole original.

Existing worlds keep working: if an item's base price changes, the chart history is rescaled in the same
proportion.

## 2. `settings.json`

It lives in `data/cmsj_economy/cmsj_economy/settings.json`. Datapacks **add up**: include only what you want to
change. For example, a pack with just this leaves the other fields at their defaults:

```json
{ "bank": { "max_loans": 5, "loan_rate_per_hour": 0.003 } }
```

Money is in cents; rates are fractions (`0.05` = 5%). The default values are:

| Section | Field | Default | |
|---|---|---|---|
| bank | `starting_balance` | 0 | Money a new player starts with |
| bank | `death_loss` | 0.9 | Fraction of the pocket lost on death |
| bank | `max_loans` | 2 | Loans at the same time |
| bank | `loan_days` | 3 | Loan term |
| bank | `loan_rate_per_hour` | 0.0025 | Hourly compound interest |
| bank | `overdue_rate_per_hour` | 0.005 | Interest after the due date |
| bank | `stock_fee` | 0.005 | Stock brokerage fee |
| bank | `dividend_month_days` | 7 | Days in a dividend "month" |
| market | `event_chance_per_day` | 0.45 | Chance of an event (shortage, boom) per day |
| market | `max_events` | 2 | Events at the same time |
| market | `price_min_multiplier` / `price_max_multiplier` | 0.05 / 4.0 | Price limits relative to the base. The buying price never drops below 25% of the base |
| market | `auction_chance_per_hour` / `max_auctions` | 0.03 / 3 | Auctions |
| contracts | `board_min` / `board_per_extra_player` / `board_max` | 6 / 2 / 16 | Board size |
| contracts | `new_contract_chance_per_hour` | 0.35 | Chance of a new contract each hour |
| shops | `player_buy_range` | 8.0 | Distance for buying from another player |
| shops | `village_radius` / `caixa_radius` | 48 / 8 | Range of the village and ATM bonuses |
| shops | `ranking_days` | 7 | Length of the ranking week |
| shops | `customer_buy_chance` | 0.5 | Chance of each NPC customer buying something |
| shops | `max_per_customer` | 32 | Most units of an item one customer takes (also limited to half a stack) |
| shops | `customer_budget` | 2000 | A customer's typical budget (cents). Above it: rare sale, with chance budget ÷ price |
| shops | `max_items_per_hour` | 64 | Most items a shop sells per hour |
| shops | `ranking_prizes` | [50000, 25000, 10000] | Prizes for 1st, 2nd, 3rd... (can have more or fewer) |
| news | `edition_price` / `ad_price` / `ad_hours` | 200 / 2000 / 24 | Newspaper and classifieds |
| news | `fake_rumor_chance` | 0.3 | Chance of a false rumor on a quiet day |
| fixed_income | `terms` | 1d 1%, 3d 3.5%, 7d 9% | Fixed income terms: `[{ "days": 7, "rate": 0.09 }]` (up to 3; `rate` is the total return over the term) |
| fixed_income | `min_amount` / `max_active` | 1000 / 3 | Minimum amount and investments at the same time |
| insurance | `death_loss` | 0.3 | Fraction lost on death from the part of the pocket covered by insurance |
| insurance | `plans` | $500 for $3/day, $5,000 for $20/day | Plans: `[{ "coverage": 50000, "daily_price": 300 }]` (up to 3) |
| licenses | `price` / `days` | 5000 / 7 | Price and duration of a license |
| licenses | `sell_bonus` / `max_active` | 0.1 / 2 | Bonus when selling the category and licenses at the same time |
| land | `price` / `price_growth` | 15000 / 0.2 | Price of the first chunk and how much each extra one adds (+20% per chunk already owned) |
| land | `refund` | 0.5 | Fraction of the price refunded when selling a plot. Also applies to land and shop upgrades |
| land | `daily_tax` | 200 | Land tax per plot every 24 h with the owner online |
| land | `max_plots` / `grace_days` | 25 / 3 | Plots per player and unpaid charges before losing a plot |
| land | `structure_margin` | 1 | Spare chunks around blocked structures (0 = only their own chunk) |
| land | `map_radius` | 7 | Radius of the map in the Land tab (7 = 15×15 chunks); also the maximum distance for buying |
| land | `protect_explosions` | true | Explosions don't break blocks on bought plots |
| land | `dimensions` | overworld and Nether | Dimensions where plots can be bought: `["minecraft:overworld"]` |
| upgrades | `land_lighting` / `land_welcome` / `land_travel_point` | 200000 / 50000 / 1000000 | Land upgrades, paid once per estate (adjacent plots) |
| upgrades | `travel_base` / `travel_per_100_blocks` / `travel_dimension` | 2000 / 100 / 10000 | Price of each trip: base, plus the distance or, between dimensions, the fixed amount |
| upgrades | `shop_storage` / `shop_facade` / `shop_counter` | 250000 / 50000 / 600000 | Shop upgrades, paid once per shop |
| upgrades | `counter_offers` | 6 | Offers on the buying counter (1 to 6) |
| upgrades | `shop_type_change` | 10000 | Cost of changing a shop's type of goods |
| companies | `price` / `min_career_level` | 50000 / 8 | Cost of opening a company and career level required |
| companies | `specialty_bonus` | 0.15 | Extra income on products of the main area (sales to NPC customers) |
| companies | `sub_specialty_bonus` | 0.1 | Extra income on products of the sub-area |
| companies | `sub_change_price` | 10000 | Cost, taken from the company's cash, of changing the sub-area |
| companies | `customer_bonus` | 1 | Extra NPC customers per hour in each company shop |
| companies | `withdraw_fee` | 0.05 | Fee when the owner withdraws from the cash |
| companies | `max_members` | 10 | Members per company, counting pending invites |
| companies.land | `customers` | 1 | Extra customers per hour in a company shop on company land |
| companies.land | `mall_customers` | 1 | Extra customers per hour for each shopping center tier reached |
| companies.land | `mall_types_1` / `mall_types_2` | 3 / 5 | Different shop types needed for the 1st and 2nd shopping center tiers |
| companies.finance | `ipo_fee` / `ipo_min_revenue` | 50000 / 200000 | Cost of going public (from the cash) and total sales required |
| companies.finance | `total_shares` / `max_float` | 1000 / 49 | Shares in each company and maximum % offered to the public |
| companies.finance | `valuation_days` | 7 | Share price = (cash - debt + N days of sales) ÷ shares |
| companies.finance | `max_payout` | 50 | Maximum % of the day's sales paid as dividends |
| companies.finance | `loan_limit_days` / `loan_daily_rate` / `loan_days` | 3.0 / 0.06 / 7 | Loan limit (× 24 h of sales), daily interest and term |
| companies.finance | `max_salary` | 100000 | Maximum daily salary per member |
| companies.finance | `npc_investors` / `npc_trade_share` | true / 0.03 | NPC investors on, and the most they trade per hour as a share of the offered lot |
| taxes | `enabled` | true | Turns on taxes and the Central Bank (`false` zeroes everything, including price indexation) |
| taxes | `target_growth` / `step` | 0.03 / 0.05 | Target daily growth of money per player (average of the last 3 days) and how much the pressure (0 to 1) moves per day |
| taxes | `start_pressure` | 0.2 | Pressure when the world starts |
| taxes | `sales_min` / `sales_max` | 0 / 0.08 | Tax on market sales, at pressure 0 and 1 |
| taxes | `company_min` / `company_max` | 0.02 / 0.06 | Tax on company income (NPC customers) |
| taxes | `fixed_income_min_factor` | 0.5 | Fixed income interest at maximum pressure (×0.5) |
| taxes | `income.exempt` / `income.bracket2` | 5000 / 25000 | Exempt daily income and start of the 2nd income tax bracket (cents) |
| taxes | `income.min` / `income.max` | 0.05 / 0.1 | Income tax in the 1st bracket (the 2nd pays double) |
| taxes | `wealth.enabled` / `wealth.threshold` / `wealth.max` | true / 500000 / 0.002 | Daily tax on the account balance above the threshold |
| taxes | `indexation.enabled` / `indexation.reference` | true / 300000 | Price indexation and the money per player that counts as ×1 |
| taxes | `indexation.max` / `indexation.daily_step` | 5 / 0.05 | Indexation cap and how much it moves per day |

On-screen text (interest, rates, prizes) follows the server's values. Lists such as `terms`, `plans` and
`ranking_prizes` are replaced whole: include the complete list you want.

## 3. Seasonal events

Files in `data/<namespace>/cmsj_economy/seasonal_events/*.json`. These are dated events on a calendar that repeats
every `period_days` in-game days. The default is the same 7-day "month" as dividends. The mod ships three events
(days on the market clock):

| File | When | Effect |
|---|---|---|
| `miners_week` | day 2 of each month (2, 9, 16...) | Ores sell for +20% |
| `harvest_fair` | days 4–5 (4–5, 11–12...) | Farming and food sell for +25% |
| `black_friday` | day 7 (7, 14, 21...) | Everything is 20% cheaper to buy |

```json
{
  "title": { "pt": "Feira da Colheita", "en": "Harvest Fair" },
  "description": { "pt": "Cultivos e comida valem mais.", "en": "Crops and food sell for more." },
  "period_days": 7,
  "start_day": 3,
  "duration_days": 2,
  "buy_multiplier": 1.0,
  "sell_multiplier": 1.25,
  "categories": ["farming", "food"],
  "items": ["minecraft:pumpkin", "#minecraft:logs"]
}
```

| Field | What it does |
|---|---|
| `title`, `description` | Plain text or `{ "pt": ..., "en": ... }`. Shown in chat and on the market's ticker. |
| `period_days` | The event repeats every this many days (default 7, the in-game "month"). |
| `start_day` | Day of the cycle it starts on, counting from 0: `start_day` 0 is "Day 1" on the market clock. |
| `duration_days` | How many days it lasts (less than `period_days`). |
| `buy_multiplier` / `sell_multiplier` | Multiply the buying and selling prices (between 0.1 and 10). |
| `categories`, `items` | What the event affects: categories, ids and `#tags`. With neither, it affects everything. |
| `enabled` | `false` turns the event off. To turn off one of the mod's, create a file at the same path with just `{ "enabled": false }`. |

Discounts never let the buying price fall below the selling price, so you can't profit by buying and reselling right
away.

## 4. Tags

| Tag | Type | Default | What it does |
|---|---|---|---|
| `cmsj_economy:shop_containers` | block | chest, trapped chest, barrel, copper chests | Blocks that can become a shop. Blocks from other mods must hold 27 items or more. |
| `cmsj_economy:not_sellable` | item | empty | Items that never enter the market, even if they are in the catalog. |
| `cmsj_economy:village_poi` | point of interest | `minecraft:meeting` (bell) | What counts as a village for the customer bonus. |
| `cmsj_economy:land_blocked` | structure (`worldgen/structure`) | villages, pillager outpost, mansion, temples, witch hut, igloo, monument, ruined portal | Structures where plots can't be bought. Structures not listed (mineshafts, ancient city) are allowed. |

Example, `data/cmsj_economy/tags/item/not_sellable.json`:

```json
{ "values": ["minecraft:elytra", "#minecraft:music_discs"] }
```
