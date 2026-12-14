# CMSJ Economy

**English** | [Português](README.pt-BR.md)

A complete economy mod for **Minecraft 26.4** (Fabric). Money has real value: prices rise and fall with what
players buy and sell, events shake the market, companies pay dividends, and any chest can become a shop.

Works in singleplayer and on servers. The in-game text is available in **Portuguese and English** and follows
each player's language.

---

## Contents

- [Getting started](#getting-started)
- [Market](#market)
- [Contracts and reputation](#contracts-and-reputation)
- [Career](#career)
- [Bank, loans and stocks](#bank-loans-and-stocks)
- [Chest shops](#chest-shops)
- [Land](#land)
- [Companies](#companies)
- [Transfers](#transfers)
- [Taxes and Central Bank](#taxes-and-central-bank)
- [Daily newspaper](#daily-newspaper)
- [Customize screens](#customize-screens)
- [Multiplayer](#multiplayer)
- [Commands](#commands)
- [Datapack customization](#datapack-customization)
- [Installation](#installation)
- [Building from source](#building-from-source)
- [Credits and license](#credits-and-license)

---

## Getting started

1. Press **M** (or use `/market`) to open the market.
2. Sell what you gathered in the **Sell** tab and buy in the **Buy** tab.
3. Take contracts from the board to earn money and reputation.
4. Craft an **ATM** to keep your money in the bank. Dying costs you 90% of what is in your pocket.

```
ATM recipe
 [iron block]  [glass pane ]  [iron block]
 [gold ingot]  [ redstone  ]  [gold ingot]
 [iron block]  [iron block ]  [iron block]
```

> Money in your **pocket** buys at the market. Money in your **checking account** is safe. You can only deposit
> and withdraw near an ATM or a village bell.

## Market

- **Over 200 items** in 9 categories: blocks, ores, tools, combat, redstone, farming, food, drops and misc.
- **Dynamic prices.** Selling a lot pushes the price down, and buying a lot pushes it up. Prices drift back to
  normal over time. Cheap items are liquid; expensive items react faster.
- **Market time = world time.** Each hour on the game clock is one market hour. If everyone sleeps and the night
  is skipped, those hours pass too: prices, interest, rent, land tax and events all move along. The hour matches
  the game: 00h is midnight, 06h is sunrise and 12h is noon. If the day cycle is frozen, the market keeps going
  and lines up again when the cycle returns.
- **Gap between buying and selling (spread).** You can't profit by buying and reselling right away.
- **Items that lead straight to the endgame** can only be sold: obsidian, blaze rod, ender pearl, ender chest,
  shulker shell, nether star, beacon, totem, mace and enchanted golden apple. They never appear on the shelf, in
  orders, in enchanted offers or in auctions. Player shops can sell them.
- **Diamond and netherite items** are expensive to buy, and selling them pays about 20% of the buying price.
- **Items from other dimensions** (quartz, glowstone, nether wart...) cost 20 to 100 times their selling price.
  It pays off to go and get them.
- **Farms have a limit.** Selling the same item nonstop drops its selling price to as low as 5% of normal; it
  recovers over days.
- **Rotating shelf.** Not everything is for sale all the time, and every 6 hours some items leave and others
  arrive.
- **Market events.** Timber shortages, gold rushes, miners' strikes, diamond fever and more move the prices of a
  category for a few days.
- **Special offers and auctions.** Enchanted items (some legendary) and auctions against rivals with a secret bid.
- **Buy orders.** The market buys an item for you when it arrives or when the price drops to what you asked.
- **Chart in the tooltip.** Hover over an item to see its price over the last 48 hours.
- **Seasonal events.** Fixed dates in each 7-day in-game "month": Miners' Day, Harvest Fair and Black Friday.
  Datapacks can add their own.

## Contracts and reputation

- The contract board has requests such as "deliver 64 logs by tomorrow". Completing them pays money and
  reputation.
- **Reputation** goes from ★ to ★★★★★. More stars unlock bigger contracts, more contracts at once, a market
  discount and higher loan limits.
- Market events create contracts that pay more (for example, wood during a shortage).
- Missing a deadline costs reputation.

## Career

Buying, selling, completing contracts and running shops gives merchant experience. There are **50 levels** with
rewards, for example:

| Level | Reward |
|---|---|
| 3 | Buy orders |
| 4 / 7 / 13 | Up to 1 / 2 / 3 chest shops of your own |
| 10 | Caravans: large requests with high rewards |
| 12 / 18 / 25 | Market sales pay +3% / +6% / +8% |
| 15 | Informant: see what arrives in the next shelf restock |
| 20 | Trader title |
| 30 | Trade Baron title |

After level 50 comes **prestige**, with a bonus at every level.

**Licenses.** In Business › Licenses, buy a license for a category (ores, food, combat...) to sell its items for
+10% at the market for 7 days. You can hold two at a time.

## Bank, loans and stocks

- **Checking account.** Money kept here is not lost when you die. Dividends and shop income go straight into it.
- **Loans** with hourly compound interest. The limit depends on your reputation. If the debt goes overdue, the
  bank collects from your account, the interest rises and you lose reputation.
- **Fixed income.** Invest from your account for 1, 3 or 7 days and get a guaranteed return at the end. You can't
  withdraw early.
- **Life insurance.** You pay a daily fee and, when you die, the loss from your pocket drops from 90% to 30%, up to
  the amount covered by the plan.
- **Stock market.** Fictional companies tied to the market's sectors. Share prices follow the sector and the
  events. Many pay **daily dividends**, based on a short "month" of 7 in-game days.

## Chest shops

From career level 4, open a chest or barrel and click **Turn into shop** at the top of the chest screen. Pick the
**type of goods** and you're done. To close the shop, open the chest and use **Close shop** in the owner panel.

- **Type of goods.** Each shop accepts and sells a single category (Ores, Food, Tools...), including through
  hoppers, storage and the buying counter. Changing it costs $100, in the owner panel; items of another type stay
  in the chest unsold. Old shops get the type they have the most of in stock, and their first change is free.
- **Limit.** Without a company, up to 3 shops, depending on your career level. A company has its own slots, which
  grow with its level (see Milestones). Above the limit, the newest shops are **paused**: they don't sell, but
  nothing is lost.
- **Customers** show up every hour and buy from the stock. More of them come with a high level, a nearby village,
  an ATM next to the shop, loyal regulars and newspaper ads. Only half of the customers buy. Each one brings a
  budget (around $20, sometimes much more): they take many units of cheap items (up to 32, or half a stack) and few
  of expensive ones. An item that costs more than the budget takes longer and only sells now and then. When it
  does, you get a golden **Big sale!** notice with a sound. A shop sells at most 64 items per hour.
- **A screen just for the owner.** It shows the income of the last 24 hours, profit, customers, loyalty and markup.
  The markup can be set for the whole shop or per item (scroll the mouse wheel over it).
- **Selling to other players.** If you turn this on, other players buy from your shop on a dedicated screen, paying
  from their pocket, and the money goes to your account.
- **Protection.** Only the owner (or a sneaking op) can open, break and manage the shop. Explosions don't destroy
  shops and hoppers can't pull items out of them.
- **Automatic sign.** A floating label shows the owner and the featured item.
- **Weekly shopkeeper ranking.** The 3 highest earners of the week win prizes, and 1st place gets an advancement.

### Shop upgrades

The **Upgrades** tab in the owner panel sells three items. Each is paid once per shop and has an on/off button.
Closing the shop refunds 50% of what was paid.

- **Storage ($2,500).** Click **Pick** and then the chest (within 8 blocks of the shop). It restocks the shop every
  hour and after each sale to players, up to 2 stacks of each item. It is locked and protected like the shop.
- **Storefront ($500).** Seven color and ornament styles for the label.
- **Buying counter ($6,000).** The shop buys items from other players. You set the item, price and quantity, in up to
  6 offers, and whether the shop **resells** or **keeps** what it buys. The money comes from your account; in a
  company shop it comes from the company's cash, with a cap of 3x the fair price, and the counter stops while there
  is a loan. The owner and company members can't sell to their own shop.

## Land

In the market's **Land** tab, a map shows the chunks around you. Click a free chunk and buy it. Each plot is the whole
chunk, from the bottom of the world to the sky. Everything is done on screen, with no commands.

- **Protection.** Only the owner and their friends can break, place, open chests, use buckets and touch animals, item
  frames and armor stands. Explosions don't destroy blocks on the plot. Shops, the ATM and bells stay open to
  visitors.
- **Friends.** In **My plots**, type the name of an online player and click Add. They can then build on all your
  plots.
- **Price.** The first chunk costs $150 and each extra one costs 20% more. Selling refunds 50% of what was paid, to
  your account.
- **Land tax.** $2 per plot for every 24 hours you are online, taken from your account and, if that isn't enough,
  your pocket. Without money it becomes debt; after 3 unpaid charges, the newest plot is lost.
- **Structures.** You can't buy villages, pillager outposts, mansions, temples, witch huts, igloos, monuments or
  ruined portals, nor the chunks around them. Underground structures (mineshafts, ancient cities, strongholds) don't
  block buying.
- **Admin.** An operator sees the **Release plot** button when selecting another player's plot on the map. The owner
  gets the normal refund.
- **Border.** With the **Borders** button in the Map tab on (it is off by default), a fence of particles marks plot
  edges up to 14 blocks away from you: green for yours, blue for a friend's, red for someone else's.
- **Upgrades.** Adjacent plots (side by side) with the same owner form an **estate** and pay for each upgrade only
  once. A separate plot is another estate and pays again. All of them have an on/off button:
  - **Lighting ($2,000).** Monsters don't spawn there, even in the dark. Spawners keep working.
  - **Welcome sign ($500).** Your own message, up to 40 characters, for anyone who enters.
  - **Travel point ($10,000).** Near any ATM, the **Travel** tab takes you, your friends and members of the plot's
    company to the point. Each trip costs $20, plus $1 per 100 blocks or $100 to change dimension. It doesn't work in
    combat.
  - Selling the last plot of the estate refunds 50% of the upgrades. If you sell only part of it, they stay with the
    rest.
- When you enter someone's plot, the action bar shows whose it is.

## Companies

In **Business › Company**, anyone who reached career level 8 can open a company for $500 (account and, if needed,
pocket). Everything is done on screen. Each player belongs to only one company.

- **Specialty.** When opening it, pick the type of product (Ores, Food, Tools...). Company shops sell those products
  for 15% more to NPC customers, and customers look for them 2x as often. Every company shop also gets +1 customer
  per hour.
- **Sub-area.** Also pick a second category, different from the main one, which earns +10%. The owner changes it by
  clicking it at the top of the tab; the change costs $100 from the company's cash.
- **Cash.** Linked shops pay into the company's cash (NPC customers and player purchases). Any member can deposit;
  only the CEO and COO can withdraw, to their own account, with a 5% fee.
- **Shops and plots.** Each member links their own shops and plots in the tab's list. Linked shops can be opened and
  restocked by all members; managers can also change markups. All members can build on linked plots. The map shows
  company plots in gold, with the company's name.
- **Shops on company land.** A linked shop on a linked plot gets +1 customer per hour. **Shopping center:** with 3
  different shop types on the same group of adjacent company plots, every shop there gets another +1; with 5 types,
  +2. Only open, stocked shops count. While the company's land tax is overdue, the bonus stops until the debt is paid.
- **Company land tax.** Linked plots pay the normal land tax, taken from the cash every 24 h with a member online.
  Without money it becomes debt; after 3 unpaid charges, the newest plot goes back to being only its owner's (nobody
  loses the plot).
- **Members.** The owner and managers invite online players (up to 10, counting invites); the invited player accepts
  in the same tab. The owner promotes employees to manager. Anyone who leaves or is removed takes their shops and
  plots back.
- **Milestones (★).** A company has 10 levels, from Startup to Empire. To level up, it meets the goals of the next
  level: total sales, and linked shops and plots. Other members are not required. The tab shows the progress of each
  goal. Each level gives a prize to the cash and perks that add up: more bonus on the main area and the sub-area, more
  customers per hour, more member slots, a lower withdrawal fee and a higher loan limit. Level-ups are announced to
  everyone in chat.

  | Level | Name | Total sales | Shops (goal) | Plots | Prize | Shop limit |
  |---|---|---|---|---|---|---|
  | 1 | Startup | — | — | — | — | 3 |
  | 2 | Small business | $1,000 | 2 | 0 | $100 | 4 |
  | 3 | Local trade | $4,000 | 3 | 0 | $250 | 5 |
  | 4 | Regional company | $12,000 | 4 | 1 | $500 | 6 |
  | 5 | Store chain | $25,000 | 5 | 1 | $800 | 8 |
  | 6 | Large company | $50,000 | 6 | 2 | $1,200 | 10 |
  | 7 | Corporation | $90,000 | 8 | 2 | $1,800 | 12 |
  | 8 | Conglomerate | $150,000 | 10 | 3 | $2,500 | 13 |
  | 9 | Multinational | $240,000 | 11 | 3 | $3,500 | 14 |
  | 10 | Empire | $360,000 | 12 | 4 | $5,000 | 15 |
- **Contracts.** The CEO and COO type the player's name in Members and put together the offer: role, personal salary
  (blank uses the role's), term in days, commission and penalty. The player sees everything before accepting. To
  renegotiate, click the member's name; the new contract only counts once they accept it. Managers can only send the
  simple invite.
  - **Commission:** a % of what company shops sell from the units that person stocked. Taking company items out and
    putting them back earns no commission.
  - **Leaving:** the cash pays any overdue salary, and whoever ends the contract early pays the penalty, as far as
    their money goes. When the term ends, the person stays in the company on the role's salary.
- **Item log.** In Report › Items, the management sees who added and took items from the company's shops and storage.
  Only the shop's owner can break its chest or its storage chest.
- **Report.** An hour-by-hour income chart for the last 24 h and a ranking of the company's shops.
- **Salaries.** The owner sets one daily salary for managers and another for employees. It is paid from the cash at
  market midnight, straight to their accounts. If the cash runs short, the company owes it and pays it first the next
  day. Salary is income: it pays income tax like shops, contracts and dividends.
- **Bank.** A business loan of up to 3× the sales of the last 24 h, which goes into the cash. Interest is 6% a day,
  like the personal loan, and the installments come out of the cash for 7 days. While the company owes, nobody can
  withdraw from the cash. With an overdue installment, dividends stop too.
- **Going public (IPO).** With $2,000 in total sales, the owner takes the company public for $500 from the cash and
  offers up to 49% of 1,000 shares. They appear in **Finance › Stocks** with ⌂ before the name. The price is (cash -
  debt + 7 days of sales) ÷ 1,000, and moves up or down by as much as 25% as sales grow or fall compared with the
  previous day. Buyers pay into the company's cash; sellers are paid from it. The owner chooses how much of the day's
  sales becomes dividends (up to 50%), paid to shareholders at midnight.
  **NPC investors** also trade every hour, but in one hour they never put in more than 1/24 of the day's sales. With
  rising sales and high dividends they buy, and the money goes into the cash. With falling sales or an overdue loan
  they sell, and the company pays from the cash. The Stocks tab shows how many shares they hold, their mood and what
  they did in the last hour.
- **CEO and COO.** Whoever opens the company is the CEO. In the member list, the CEO can name a member **COO**, the
  second owner. The COO can do everything the CEO does: withdraw from the cash, set salaries, take loans, go public,
  choose dividends, change the sub-area and promote or demote managers. Only the CEO can close the company and choose
  or remove the COO, and there can be only one. Naming another COO makes the current one a manager again. The COO can
  leave the company normally. The CEO and COO can't buy shares of their own company.
- **Closing.** The CEO closes the company with two clicks. The loan is paid off and the public's shares are bought back
  with the cash; the rest goes to the owner's account and everything is unlinked.

## Transfers

In **Finance › Transfer**, pick a player from the list (online first; you can search by name), type the amount and
choose whether it comes from your pocket or your account. The button asks for a second click to confirm. The money
lands in the recipient's checking account, even if they are offline, and they are notified if online. There is no fee
and it works anywhere. The maximum is $1,000,000 per transfer, and every transfer is recorded in the server log.

## Taxes and Central Bank

To keep the economy from inflating, the money NPCs pay is taxed, and the tax leaves the game. Everything is shown in
**Finance › Taxes**.

- **Market sales.** From 0% to 8%, deducted right away (the selling screen already shows the net total).
- **Income tax.** On the day's income from shops, contracts, salaries and dividends. Exempt up to $50 a day; from 5% to
  10% up to $250, and double that above it. The exemption resets at the turn of the day.
- **Companies.** From 2% to 6% of what NPC customers pay to company shops.
- **Wealth.** Up to 0.2% a day of the account balance above $5,000.
- **Central Bank.** Every day it measures how much the money per active player has grown and uses the average of the
  last 3 days, so one unusual day doesn't change taxes. Above the target (3% a day), the "pressure" goes up one 5%
  step and all rates rise together; below half the target, they fall. With high pressure, fixed income also pays less
  interest. Decisions appear in chat and in the Gazette.
- **Economy report.** Every day the server log shows how much money was created and destroyed and where it came from:
  market, shops, contracts, dividends, interest, prizes, NPC investors, land, companies and wealth. Use this report to
  tune `settings.json` with real numbers.
- **Price indexation.** Plots, licenses and opening or changing a company follow the average money per player (never
  below the base price, up to 5×).
- Everything can be adjusted or turned off by datapack (`taxes` in `settings.json`).

## Daily newspaper

A new edition comes out every in-game day. Open it with `/news` or the button in the market.

- **Free:** classifieds for player shops and the social column (ranking, champions).
- **Full edition (paid):**
  - the day's biggest gainers and losers;
  - the best-selling item;
  - stock market highlights;
  - an item to keep an eye on;
  - a showcase of rarities and auctions;
  - the **rumor of the day**, an event that may happen tomorrow.
- Rumors come from a reliable source or from the tavern, and some are false. Those who believe the right rumor get
  ahead.
- **Classifieds.** Advertise your shop for 24 hours to stand out and get +1 customer per hour.

## Customize screens

The **⚙** button, on the right side of the market screen, opens the preferences. They apply right away, are saved only
on the player's computer (`config/cmsj_economy-client.json`) and work in any world or server.

- **Themes:** Dark, Light, Vanilla, Nether, Ocean and Contrast, in the market and the shop screens. The newspaper keeps
  its own look.
- **Accent color:** changes titles and tabs.
- **Up and down:** green and red, or blue and orange for colorblind players (also used on the land map).
- **Starting tab:** Market, Company, Shops or the last one used. The ATM still opens on the Bank.
- **Contracts on the game screen:** pick a corner or hide them.

## Multiplayer

- The contract board grows with the number of players online.
- Contract deadlines, loan interest and land tax only run while the owner is online.
- Players buy from each other through chest shops.
- The weekly ranking and the newspaper are shared by everyone.

## Commands

| Command | Who | What it does |
|---|---|---|
| `/market` · `/mercado` | everyone | Opens the market (shortcut: **M**) |
| `/balance [player]` | everyone | Shows the pocket and account balance |
| `/pay <player> <amount>` | everyone | Transfers money |
| `/shops` · `/lojas` | everyone | Lists your shops and the weekly ranking |
| `/news` · `/jornal` | everyone | Opens the newspaper of the day |
| `/jornal novaedicao` | op | Closes the edition now and draws a new rumor |
| `/leilao` | op | Opens an auction now |
| `/economia catalogo` | op | Shows how many items the market has |
| `/economia item <id>` | op | Shows an item's category, base price and premium |
| `/economia config` | op | Shows what `settings.json` changed from the defaults |
| `/economia eventos` | op | Lists the seasonal events and when each one happens |

## Datapack customization

Almost everything can be adjusted by datapack, without recompiling. The data is reloaded with `/reload`.

- **Seasonal events:** create dated events that change buying or selling prices.
- **Market catalog:** add items (including from other mods, by id or by tag), change prices and remove items.
- **`settings.json`:**
  - loan interest and term;
  - loss on death and starting balance;
  - event chance and price limits;
  - contract board size;
  - ranking prizes;
  - newspaper prices;
  - fixed income terms and rates, insurance plans and licenses;
  - land price, tax, limit and dimensions.

  Each datapack only includes what it wants to change.
- **Tags:**
  - `shop_containers`: blocks that can become a shop;
  - `not_sellable`: items banned from the market;
  - `village_poi`: what counts as a village.

Full guide with examples: **[docs/datapacks.md](docs/datapacks.md)**.

## Installation

1. Install [Fabric Loader](https://fabricmc.net/use/) **0.20.1 or newer** for Minecraft **26.4**.
2. Put the CMSJ Economy `.jar` and the [Fabric API](https://modrinth.com/mod/fabric-api) in the `mods` folder.
3. You need **Java 25 or newer**.

On servers, the mod must be **on the server and on every client**, because of its custom screens.

## Building from source

```powershell
./gradlew.bat build
```

The `.jar` ends up in `build/libs/`. To test:

| Command | What it opens |
|---|---|
| `./gradlew.bat runClient` | The game with the mod |
| `./gradlew.bat runServer` | A development server |

GitHub Actions also builds on every push. The result is in the **Actions** tab, under "Artifacts".

**Code structure** (`src/main/java/com/cmsj`):

| Folder | Contents |
|---|---|
| `market/` | Market, catalog, events and auctions |
| `contract/` | Contracts and reputation |
| `career/` | Career, chest shops and ranking |
| `bank/` | Checking account, loans and stock market |
| `firm/` | Player companies |
| `land/` | Plots and their upgrades |
| `tax/` | Taxes and Central Bank |
| `news/` | Daily newspaper |
| `data/` | Datapacks: catalog, `settings.json` and tags |
| `network/` | Packets between server and client |
| `src/client/` | Screens: market, shops and newspaper |

## Credits and license

- ATM block model: **"Minecraft ATM"**, by **lol_nl**, licensed under
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- Code under the **[MIT](LICENSE)** license. You may use it, modify it, make addons and include the mod in modpacks, as
  long as you keep the copyright notice.
- Made by **celsorma102**.
