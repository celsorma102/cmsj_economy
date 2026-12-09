# CMSJ Economy

Mod de economia completa para **Minecraft 26.4** (Fabric). O dinheiro tem valor de verdade: os preços sobem e
descem conforme o que os jogadores compram e vendem, eventos mexem no mercado, empresas pagam dividendos e
cada baú pode virar uma loja.

Funciona no singleplayer e em servidores. Os textos estão em **português e inglês** e seguem o idioma de
cada jogador.

---

## Índice

- [Como começar](#como-começar)
- [Mercado](#mercado)
- [Contratos e reputação](#contratos-e-reputação)
- [Carreira](#carreira)
- [Banco, empréstimos e ações](#banco-empréstimos-e-ações)
- [Lojas de baú](#lojas-de-baú)
- [Terrenos](#terrenos)
- [Empresas](#empresas)
- [Jornal diário](#jornal-diário)
- [Multiplayer](#multiplayer)
- [Comandos](#comandos)
- [Personalização por datapack](#personalização-por-datapack)
- [Instalação](#instalação)
- [Compilando o código](#compilando-o-código)
- [Créditos e licença](#créditos-e-licença)

---

## Como começar

1. Aperte **M** (ou use `/mercado`) para abrir o mercado.
2. Venda o que você coletou na aba **Vender** e compre na aba **Comprar**.
3. Pegue contratos no quadro para ganhar dinheiro e reputação.
4. Construa um **Caixa** para guardar o dinheiro no banco. Quem morre perde 90% do que tem no bolso.

```
Receita do Caixa
 [bloco de ferro]  [painel de vidro]  [bloco de ferro]
 [barra de ouro ]  [   redstone    ]  [barra de ouro ]
 [bloco de ferro]  [bloco de ferro ]  [bloco de ferro]
```

> O dinheiro do **bolso** compra no mercado. O dinheiro da **conta corrente** fica seguro. Depositar e sacar
> só funciona perto de um Caixa ou do sino de uma vila.

## Mercado

- **Mais de 200 itens** em 9 categorias: blocos, minérios, ferramentas, combate, redstone, agricultura,
  comida, drops e diversos.
- **Preços dinâmicos.** Vender muito derruba o preço, e comprar muito faz o preço subir. Com o tempo os preços
  voltam ao normal. Itens baratos são líquidos; itens caros reagem mais rápido.
- **Tempo do mercado = tempo do mundo.** Cada hora do relógio do jogo é uma hora de mercado. Se todos dormem
  e a noite é pulada, essas horas também passam: preços, juros, aluguéis, IPTU e eventos andam junto.
- **Diferença entre compra e venda (spread).** Não dá para lucrar comprando e revendendo na hora.
- **Itens de progressão** (obsidiana, vara de blaze, diamante...) custam bem mais para comprar do que rendem
  ao vender. Assim o mercado não pula etapas do jogo.
- **Vitrine rotativa.** Nem tudo está à venda o tempo todo, e a cada 6 horas alguns itens saem e outros chegam.
- **Eventos de mercado.** Escassez de madeira, corrida do ouro, greve dos mineiros, febre do diamante e outros
  mexem nos preços de uma categoria por alguns dias.
- **Ofertas especiais e leilões.** Itens encantados (alguns lendários) e leilões contra rivais com lance secreto.
- **Ordens de compra.** O mercado compra um item sozinho quando ele chega ou quando o preço cai até o valor
  que você pediu.
- **Gráfico no tooltip.** Passe o mouse num item para ver o preço das últimas 48 horas.
- **Eventos sazonais.** Datas fixas em cada "mês" de 7 dias do jogo: Dia do Minerador, Feira da Colheita e
  Black Friday. Os datapacks podem criar os seus.

## Contratos e reputação

- O quadro de contratos traz pedidos do tipo "entregue 64 troncos até amanhã". Quem cumpre recebe dinheiro e
  reputação.
- A **reputação** vai de ★ a ★★★★★. Mais estrelas liberam contratos maiores, mais contratos ao mesmo tempo,
  desconto no mercado e limites maiores de empréstimo.
- Eventos de mercado geram contratos que pagam mais (por exemplo, madeira durante a escassez).
- Perder o prazo custa reputação.

## Carreira

Comprar, vender, cumprir contratos e manter lojas dá experiência de comerciante. São **50 níveis** com
recompensas, por exemplo:

| Nível | Recompensa |
|---|---|
| 3 | Ordens de compra |
| 4 | Primeira loja de baú |
| 10 | Caravanas: pedidos grandes com recompensa alta |
| 12 / 18 / 25 | Vendas no mercado rendem +3% / +6% / +8% |
| 15 | Informante: veja o que chega na próxima troca da vitrine |
| 20 | Título de Mercador |
| 30 | Título de Barão do Comércio, até 6 lojas |

Depois do nível 50 vem o **prestígio**, com bônus a cada nível.

**Licenças.** Na aba Negócios › Licenças, compre a licença de uma categoria (minérios, comida, combate...) para vender
os itens dela por +10% no mercado durante 7 dias. Dá para ter duas ao mesmo tempo.

## Banco, empréstimos e ações

- **Conta corrente.** O dinheiro guardado não se perde quando você morre. Os dividendos e o faturamento das
  lojas caem direto nela.
- **Empréstimos** com juros compostos por hora. O limite depende da reputação. Se a dívida vencer, o banco
  cobra da conta, os juros sobem e você perde reputação.
- **Renda fixa.** Aplique da conta por 1, 3 ou 7 dias e receba um rendimento garantido no vencimento. Não
  dá para sacar antes.
- **Seguro de vida.** Paga-se uma diária e, ao morrer, a perda do bolso cai de 90% para 30% até o valor
  coberto pelo plano.
- **Bolsa de valores.** Empresas fictícias ligadas aos setores do mercado. O preço das ações acompanha o setor
  e os eventos. Muitas pagam **dividendos diários**, calculados num "mês" curto de 7 dias de jogo.

## Lojas de baú

A partir do nível 4 da carreira, abra um baú ou barril e clique em **Transformar em loja**, no alto da tela
do baú. Para fechar a loja, abra o baú e use **Fechar loja** no painel do dono.

- **Clientes** aparecem a cada hora e compram do estoque. Mais clientes vêm com nível alto, uma vila por
  perto, um Caixa ao lado, fregueses fiéis e anúncios no jornal.
- **Tela própria para o dono.** Mostra o faturamento das últimas 24 horas, o lucro, os clientes, a fidelidade
  e a margem de lucro. A margem pode ser definida para a loja inteira ou para cada item (role o mouse sobre
  ele).
- **Venda para outros jogadores.** Se você ativar essa opção, outros jogadores compram da sua loja por uma tela
  própria, pagando do bolso, e o dinheiro cai na sua conta.
- **Proteção.** Só o dono (ou um op agachado) abre, quebra e gerencia a loja. Explosões não destroem lojas e
  funis não puxam itens delas.
- **Indicador automático.** Um letreiro flutuante mostra o dono e o item em destaque.
- **Ranking semanal de lojistas.** Os 3 que mais faturam na semana ganham prêmios, e o 1º ganha uma conquista.

## Terrenos

Na aba **Terras** do mercado, um mapa mostra os chunks em volta de você. Clique em um chunk livre e compre.
Cada terreno é o chunk inteiro, do fundo do mundo até o céu. Tudo é feito pela tela, sem comandos.

- **Proteção.** Só o dono e os amigos dele quebram, colocam, abrem baús, usam baldes e mexem em animais,
  molduras e suportes de armadura. Explosões não destroem blocos do terreno. Lojas, o Caixa e sinos continuam
  abertos para visitantes.
- **Amigos.** Em **Meus terrenos**, digite o nome de um jogador online e clique em Adicionar. Ele passa a
  construir em todos os seus terrenos.
- **Preço.** O primeiro chunk custa $150 e cada um a mais custa 20% a mais. Vender devolve 50% do que foi
  pago, na conta.
- **IPTU.** $2 por terreno a cada 24 horas com você online, cobrados da conta e, se faltar, do bolso. Sem
  dinheiro, vira dívida; depois de 3 cobranças sem pagar, o terreno mais novo é perdido.
- **Estruturas.** Não dá para comprar vilas, postos pillager, mansões, templos, cabanas de bruxa, iglus,
  monumentos e portais em ruínas, nem o chunk em volta deles. Estruturas no subsolo (minas abandonadas,
  ancient city, fortalezas) não bloqueiam.
- **Admin.** Um operador vê o botão **Liberar terreno** ao escolher o terreno de outro jogador no mapa. O dono
  recebe a devolução normal.
- **Borda.** Ligando o botão **Bordas** da aba Mapa (vem desligado), uma cerca de partículas marca a divisa
  dos terrenos a até 14 blocos de você: verde no seu, azul no de amigo, vermelho no de outro.
- Ao entrar no terreno de alguém, a barra de ação mostra de quem é.

## Empresas

Em **Negócios › Empresa**, quem chegou ao nível 8 da carreira abre uma empresa por $500 (conta e, se faltar,
bolso). Tudo é feito pela tela. Cada jogador participa de uma empresa só.

- **Especialidade.** Ao abrir, escolha o tipo de produto (Minérios, Comida, Ferramentas...). As lojas da
  empresa vendem esses produtos 15% mais caro aos clientes NPC, e os clientes procuram esses itens 2x mais.
  Toda loja da empresa ainda recebe +1 cliente por hora.
- **Caixa.** Lojas vinculadas pagam no caixa da empresa (clientes NPC e compras de jogadores). Qualquer membro
  faz aporte; só o dono saca, para a conta dele, com taxa de 5%.
- **Lojas e terrenos.** Cada membro vincula as próprias lojas e terrenos na lista da aba. Lojas vinculadas
  podem ser abertas e repostas por todos os membros; gerentes também mudam as margens. Em terrenos
  vinculados, todos os membros constroem. O mapa mostra os terrenos da empresa em dourado, com o nome dela.
- **IPTU da empresa.** Terrenos vinculados pagam o IPTU normal, tirado do caixa a cada 24 h com algum membro
  online. Sem dinheiro, vira dívida; depois de 3 cobranças sem pagar, o terreno mais novo volta a ser só do
  dono (ninguém perde o terreno).
- **Membros.** Dono e gerentes convidam jogadores online (até 10 contando convites); o convidado aceita na
  mesma aba. O dono promove funcionários a gerente. Quem sai ou é removido leva as lojas e terrenos de volta.
- **Fechar.** O dono fecha a empresa com dois cliques; o caixa vai para a conta dele e tudo é desvinculado.

## Jornal diário

A cada dia de jogo sai uma edição nova. Abra com `/jornal` ou pelo botão no mercado.

- **De graça:** classificados das lojas dos jogadores e coluna social (ranking, campeões).
- **Edição completa (paga):**
  - maiores altas e quedas do dia;
  - item mais vendido;
  - destaques da bolsa;
  - item para ficar de olho;
  - vitrine de raridades e leilões;
  - o **boato do dia**, um evento que pode acontecer amanhã.
- Os boatos têm fonte confiável ou de taverna, e alguns são falsos. Quem acredita no boato certo sai na frente.
- **Classificados.** Anuncie sua loja por 24 horas para ganhar destaque e +1 cliente por hora.

## Multiplayer

- O quadro de contratos cresce com o número de jogadores online.
- Prazos de contratos, juros de empréstimos e o IPTU dos terrenos só correm enquanto o dono está online.
- Jogadores compram uns dos outros pelas lojas de baú.
- Ranking semanal e jornal compartilhados por todos.

## Comandos

| Comando | Quem | O que faz |
|---|---|---|
| `/mercado` · `/market` | todos | Abre o mercado (atalho: **M**) |
| `/balance [jogador]` | todos | Mostra o saldo do bolso e da conta |
| `/pay <jogador> <valor>` | todos | Transfere dinheiro |
| `/lojas` · `/shops` | todos | Lista suas lojas e o ranking semanal |
| `/jornal` · `/news` | todos | Abre o jornal do dia |
| `/jornal novaedicao` | op | Fecha a edição agora e sorteia um novo boato |
| `/leilao` | op | Abre um leilão agora |
| `/economia catalogo` | op | Mostra quantos itens o mercado tem |
| `/economia item <id>` | op | Mostra categoria, preço base e ágio de um item |
| `/economia config` | op | Mostra o que o `settings.json` mudou em relação ao padrão |
| `/economia eventos` | op | Lista os eventos sazonais e quando cada um acontece |

## Personalização por datapack

Quase tudo pode ser ajustado por datapack, sem recompilar. Os dados são relidos com `/reload`.

- **Eventos sazonais:** crie eventos com data marcada que mudam preços de compra ou venda.
- **Catálogo do mercado:** adicione itens (inclusive de outros mods, por id ou por tag), mude preços e remova
  itens.
- **`settings.json`:**
  - juros e prazo dos empréstimos;
  - perda ao morrer e saldo inicial;
  - chance de eventos e limites de preço;
  - tamanho do quadro de contratos;
  - prêmios do ranking;
  - preços do jornal;
  - prazos e taxas da renda fixa, planos de seguro e licenças;
  - preço, IPTU, limite e dimensões dos terrenos.

  Cada datapack traz só o que quer mudar.
- **Tags:**
  - `shop_containers`: blocos que podem virar loja;
  - `not_sellable`: itens proibidos no mercado;
  - `village_poi`: o que conta como vila.

Guia completo com exemplos: **[docs/datapacks.md](docs/datapacks.md)**.

## Instalação

1. Instale o [Fabric Loader](https://fabricmc.net/use/) **0.20.1 ou mais novo** para Minecraft **26.4**.
2. Coloque na pasta `mods` o `.jar` do CMSJ Economy e o [Fabric API](https://modrinth.com/mod/fabric-api).
3. É preciso ter **Java 25 ou mais novo**.

Em servidores, o mod precisa estar **no servidor e em todos os clientes**, por causa das telas próprias.

## Compilando o código

```powershell
./gradlew.bat build
```

O `.jar` fica em `build/libs/`. Para testar:

| Comando | O que abre |
|---|---|
| `./gradlew.bat runClient` | Jogo com o mod |
| `./gradlew.bat runServer` | Servidor de desenvolvimento |

O GitHub Actions também compila a cada push. O resultado fica na aba **Actions**, em "Artifacts".

**Estrutura do código** (`src/main/java/com/cmsj`):

| Pasta | Conteúdo |
|---|---|
| `market/` | Mercado, catálogo, eventos e leilões |
| `contract/` | Contratos e reputação |
| `career/` | Carreira, lojas de baú e ranking |
| `bank/` | Conta corrente, empréstimos e bolsa |
| `news/` | Jornal diário |
| `data/` | Datapacks: catálogo, `settings.json` e tags |
| `network/` | Pacotes entre servidor e cliente |
| `src/client/` | Telas: mercado, lojas e jornal |

## Créditos e licença

- Modelo do bloco Caixa: **"Minecraft ATM"**, de **lol_nl**, licenciado sob
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- Código sob a licença **[MIT](LICENSE)**. Você pode usar, modificar, fazer addons e incluir o mod em
  modpacks, desde que mantenha o aviso de copyright.
- Feito por **celsorma102**.
