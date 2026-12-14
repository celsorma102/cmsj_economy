# Personalizando o CMSJ Economy com datapacks

[English](datapacks.md) | **Português**

Tudo abaixo é relido com `/reload`, sem reiniciar o servidor. Para conferir o resultado:

- `/economia catalogo`: quantos itens o mercado tem.
- `/economia item <id>`: categoria, preço base e ágio de um item.
- `/economia config`: o que o `settings.json` mudou em relação ao padrão.
- `/economia eventos`: os eventos sazonais carregados e quando cada um acontece.

Erros (item inexistente, JSON inválido) aparecem no log do servidor e não derrubam o resto.

## 1. Catálogo do mercado

Arquivos em `data/<namespace>/cmsj_economy/market_items/*.json`. O mod traz um arquivo por
categoria, como `cmsj_economy:ores` e `cmsj_economy:blocks`.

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

| Campo | O que faz |
|---|---|
| `category` | Categoria padrão do arquivo. Valores: `blocks`, `ores`, `tools`, `combat`, `redstone`, `farming`, `food`, `mob_drops`, `misc`. |
| `items` | Mapa de item → preço base **em centavos** (`60` = $0,60). Aceita a forma longa com `price`, `sell_only`, `buy_premium` e `category`. |
| `sell_only` | `true`: o jogador só pode vender esse item; o mercado nunca o vende (padrão `false`). O mod usa nos itens que levam direto ao fim de jogo. |
| `buy_premium` | Multiplicador só no preço de compra (padrão `1.0`). Encarece a compra sem proibir. O mod usa em diamante, netherite e itens de outras dimensões. |
| `#tag` | Coloca todos os itens da tag no mercado com aquele preço. |
| `remove` | Ids ou `#tags` que saem do mercado. |

**Ordem de prioridade:**
1. Primeiro entram as entradas por tag.
2. Depois as entradas por id, que sempre vencem as de tag.
3. Por fim, as remoções e a tag `not_sellable`.

Entre arquivos, os que vêm depois na ordem alfabética do id vencem.

**Substituir um arquivo do mod:** crie um arquivo no mesmo caminho, por exemplo
`data/cmsj_economy/cmsj_economy/market_items/ores.json`. Ele toma o lugar do original inteiro.

Os mundos existentes continuam funcionando: se o preço base de um item mudar, o histórico do gráfico é
reescalado na mesma proporção.

## 2. `settings.json`

Fica em `data/cmsj_economy/cmsj_economy/settings.json`. Os datapacks **se somam**: traga só o que quer
mudar. Por exemplo, um pack com apenas isto deixa os outros campos no padrão:

```json
{ "bank": { "max_loans": 5, "loan_rate_per_hour": 0.003 } }
```

Dinheiro é em centavos; taxas são frações (`0.05` = 5%). Os valores padrão são:

| Seção | Campo | Padrão | |
|---|---|---|---|
| bank | `starting_balance` | 0 | Dinheiro do jogador novo |
| bank | `death_loss` | 0.9 | Fração do bolso perdida ao morrer |
| bank | `max_loans` | 2 | Empréstimos ao mesmo tempo |
| bank | `loan_days` | 3 | Prazo do empréstimo |
| bank | `loan_rate_per_hour` | 0.0025 | Juros compostos por hora |
| bank | `overdue_rate_per_hour` | 0.005 | Juros depois do vencimento |
| bank | `stock_fee` | 0.005 | Corretagem das ações |
| bank | `dividend_month_days` | 7 | Dias de um "mês" de dividendos |
| market | `event_chance_per_day` | 0.45 | Chance de evento (escassez, alta) por dia |
| market | `max_events` | 2 | Eventos ao mesmo tempo |
| market | `price_min_multiplier` / `price_max_multiplier` | 0.05 / 4.0 | Limites do preço em relação à base. O preço de compra nunca cai abaixo de 25% da base |
| market | `auction_chance_per_hour` / `max_auctions` | 0.03 / 3 | Leilões |
| contracts | `board_min` / `board_per_extra_player` / `board_max` | 6 / 2 / 16 | Tamanho do quadro |
| contracts | `new_contract_chance_per_hour` | 0.35 | Chance de surgir contrato a cada hora |
| shops | `player_buy_range` | 8.0 | Distância para comprar de outro jogador |
| shops | `village_radius` / `caixa_radius` | 48 / 8 | Alcance dos bônus de vila e de Caixa |
| shops | `ranking_days` | 7 | Duração da semana do ranking |
| shops | `customer_buy_chance` | 0.5 | Chance de cada cliente NPC comprar algo |
| shops | `max_per_customer` | 32 | Máximo que um cliente leva de um item (também limitado a meia pilha) |
| shops | `customer_budget` | 2000 | Orçamento típico de um cliente (centavos). Mais caro que isso: venda rara, chance orçamento ÷ preço |
| shops | `max_items_per_hour` | 64 | Itens que uma loja vende, no máximo, por hora |
| shops | `ranking_prizes` | [50000, 25000, 10000] | Prêmios do 1º, 2º, 3º... (pode ter mais ou menos) |
| news | `edition_price` / `ad_price` / `ad_hours` | 200 / 2000 / 24 | Jornal e classificados |
| news | `fake_rumor_chance` | 0.3 | Chance de boato falso num dia calmo |
| fixed_income | `terms` | 1d 1%, 3d 3,5%, 7d 9% | Prazos da renda fixa: `[{ "days": 7, "rate": 0.09 }]` (até 3; `rate` é o rendimento total no prazo) |
| fixed_income | `min_amount` / `max_active` | 1000 / 3 | Valor mínimo e aplicações ao mesmo tempo |
| insurance | `death_loss` | 0.3 | Fração perdida ao morrer na parte do bolso coberta pelo seguro |
| insurance | `plans` | $500 por $3/dia, $5.000 por $20/dia | Planos: `[{ "coverage": 50000, "daily_price": 300 }]` (até 3) |
| licenses | `price` / `days` | 5000 / 7 | Preço e duração de uma licença |
| licenses | `sell_bonus` / `max_active` | 0.1 / 2 | Bônus na venda da categoria e licenças ao mesmo tempo |
| land | `price` / `price_growth` | 15000 / 0.2 | Preço do primeiro chunk e quanto cada chunk a mais encarece (+20% por chunk que já tem) |
| land | `refund` | 0.5 | Fração do preço devolvida ao vender o terreno. Vale também para as melhorias de terrenos e lojas |
| land | `daily_tax` | 200 | IPTU por terreno a cada 24 h com o dono online |
| land | `max_plots` / `grace_days` | 25 / 3 | Terrenos por jogador e cobranças sem pagar antes de perder um terreno |
| land | `structure_margin` | 1 | Chunks de folga em volta das estruturas bloqueadas (0 = só o chunk delas) |
| land | `map_radius` | 7 | Raio do mapa da aba Terras (7 = 15×15 chunks); também é a distância máxima para comprar |
| land | `protect_explosions` | true | Explosões não quebram blocos de terreno comprado |
| land | `dimensions` | superfície e Nether | Dimensões onde se compra terreno: `["minecraft:overworld"]` |
| upgrades | `land_lighting` / `land_welcome` / `land_travel_point` | 200000 / 50000 / 1000000 | Melhorias de terreno, pagas uma vez por propriedade (terrenos encostados) |
| upgrades | `travel_base` / `travel_per_100_blocks` / `travel_dimension` | 2000 / 100 / 10000 | Preço de cada viagem: base, mais a distância ou, entre dimensões, o valor fixo |
| upgrades | `shop_storage` / `shop_facade` / `shop_counter` | 250000 / 50000 / 600000 | Melhorias de loja, pagas uma vez por loja |
| upgrades | `counter_offers` | 6 | Ofertas do balcão de compras (1 a 6) |
| upgrades | `shop_type_change` | 10000 | Custo para trocar o tipo de mercadoria de uma loja |
| companies | `price` / `min_career_level` | 50000 / 8 | Custo para abrir uma empresa e nível de carreira exigido |
| companies | `specialty_bonus` | 0.15 | Receita a mais nos produtos da área principal (vendas a clientes NPC) |
| companies | `sub_specialty_bonus` | 0.1 | Receita a mais nos produtos da sub-área |
| companies | `sub_change_price` | 10000 | Custo, tirado do caixa da empresa, para trocar a sub-área |
| companies | `customer_bonus` | 1 | Clientes NPC a mais por hora em cada loja da empresa |
| companies | `withdraw_fee` | 0.05 | Taxa quando o dono saca do caixa |
| companies | `max_members` | 10 | Membros por empresa, contando convites pendentes |
| companies.land | `customers` | 1 | Clientes a mais por hora na loja da empresa em terreno da empresa |
| companies.land | `mall_customers` | 1 | Clientes a mais por hora a cada marco do centro comercial |
| companies.land | `mall_types_1` / `mall_types_2` | 3 / 5 | Tipos de loja diferentes para o 1º e o 2º marco do centro comercial |
| companies.finance | `ipo_fee` / `ipo_min_revenue` | 50000 / 200000 | Custo de abrir capital (do caixa) e vendas totais exigidas |
| companies.finance | `total_shares` / `max_float` | 1000 / 49 | Ações de cada empresa e % máximo oferecido ao público |
| companies.finance | `valuation_days` | 7 | Preço da ação = (caixa - dívida + N dias de vendas) ÷ ações |
| companies.finance | `max_payout` | 50 | % máximo das vendas do dia pago como dividendo |
| companies.finance | `loan_limit_days` / `loan_daily_rate` / `loan_days` | 3.0 / 0.06 / 7 | Limite do empréstimo (× vendas de 24 h), juros ao dia e prazo |
| companies.finance | `max_salary` | 100000 | Salário diário máximo por membro |
| companies.finance | `npc_investors` / `npc_trade_share` | true / 0.03 | Investidores NPC ligados e quanto do lote oferecido negociam por hora, no máximo |
| taxes | `enabled` | true | Liga os impostos e o Banco Central (`false` zera tudo, inclusive a correção monetária) |
| taxes | `target_growth` / `step` | 0.03 / 0.05 | Meta de crescimento diário do dinheiro por jogador (média dos últimos 3 dias) e quanto a pressão (0 a 1) anda por dia |
| taxes | `start_pressure` | 0.2 | Pressão no começo do mundo |
| taxes | `sales_min` / `sales_max` | 0 / 0.08 | Imposto sobre vendas ao mercado, com pressão 0 e 1 |
| taxes | `company_min` / `company_max` | 0.02 / 0.06 | Imposto sobre o faturamento das empresas (clientes NPC) |
| taxes | `fixed_income_min_factor` | 0.5 | Juros da renda fixa com pressão máxima (×0,5) |
| taxes | `income.exempt` / `income.bracket2` | 5000 / 25000 | Renda diária isenta e início da 2ª faixa do IR (centavos) |
| taxes | `income.min` / `income.max` | 0.05 / 0.1 | IR da 1ª faixa (a 2ª paga o dobro) |
| taxes | `wealth.enabled` / `wealth.threshold` / `wealth.max` | true / 500000 / 0.002 | Imposto diário sobre o saldo da conta acima do limite |
| taxes | `indexation.enabled` / `indexation.reference` | true / 300000 | Correção monetária e o dinheiro por jogador que vale ×1 |
| taxes | `indexation.max` / `indexation.daily_step` | 5 / 0.05 | Teto da correção e quanto ela anda por dia |

Os textos das telas (juros, taxas, prêmios) acompanham os valores do servidor. Listas como `terms`,
`plans` e `ranking_prizes` são trocadas inteiras: traga a lista completa que quiser.

## 3. Eventos sazonais

Arquivos em `data/<namespace>/cmsj_economy/seasonal_events/*.json`. São eventos com data marcada num
calendário que se repete a cada `period_days` dias de jogo. O padrão é o mesmo "mês" de 7 dias dos
dividendos. O mod traz três eventos (dias do relógio do mercado):

| Arquivo | Quando | Efeito |
|---|---|---|
| `miners_week` | dia 2 de cada mês (2, 9, 16...) | Minérios vendem por +20% |
| `harvest_fair` | dias 4–5 (4–5, 11–12...) | Agricultura e comida vendem por +25% |
| `black_friday` | dia 7 (7, 14, 21...) | Tudo 20% mais barato na compra |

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

| Campo | O que faz |
|---|---|
| `title`, `description` | Texto simples ou `{ "pt": ..., "en": ... }`. Aparecem no chat e no letreiro do mercado. |
| `period_days` | O evento se repete a cada tantos dias (padrão 7, o "mês" do jogo). |
| `start_day` | Dia do ciclo em que começa, contando do 0: `start_day` 0 é o "Dia 1" do relógio do mercado. |
| `duration_days` | Quantos dias dura (menor que `period_days`). |
| `buy_multiplier` / `sell_multiplier` | Multiplicam o preço de compra e o de venda (entre 0.1 e 10). |
| `categories`, `items` | O que o evento afeta: categorias, ids e `#tags`. Sem nenhum dos dois, afeta tudo. |
| `enabled` | `false` desliga o evento. Para desligar um do mod, crie um arquivo no mesmo caminho só com `{ "enabled": false }`. |

Descontos nunca deixam o preço de compra ficar abaixo do de venda, então não dá para lucrar comprando
e revendendo na hora.

## 4. Tags

| Tag | Tipo | Padrão | O que faz |
|---|---|---|---|
| `cmsj_economy:shop_containers` | bloco | baú, baú com armadilha, barril, baús de cobre | Blocos que podem virar loja. Blocos de outros mods precisam guardar 27 itens ou mais. |
| `cmsj_economy:not_sellable` | item | vazia | Itens que nunca entram no mercado, mesmo que estejam no catálogo. |
| `cmsj_economy:village_poi` | ponto de interesse | `minecraft:meeting` (sino) | O que conta como vila no bônus de clientes. |
| `cmsj_economy:land_blocked` | estrutura (`worldgen/structure`) | vilas, posto pillager, mansão, templos, cabana de bruxa, iglu, monumento, portal em ruínas | Estruturas onde não dá para comprar terreno. Estruturas fora da lista (minas, ancient city) ficam liberadas. |

Exemplo, `data/cmsj_economy/tags/item/not_sellable.json`:

```json
{ "values": ["minecraft:elytra", "#minecraft:music_discs"] }
```
