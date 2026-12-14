# CMSJ Economy

[English](README.md) | **Português**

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
- [Transferências](#transferências)
- [Impostos e Banco Central](#impostos-e-banco-central)
- [Jornal diário](#jornal-diário)
- [Personalizar telas](#personalizar-telas)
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
  A hora é a mesma do jogo: 00h é a meia-noite, 06h o nascer do sol e 12h o meio-dia. Com o ciclo do dia parado,
  o mercado continua andando e se acerta quando o ciclo volta.
- **Diferença entre compra e venda (spread).** Não dá para lucrar comprando e revendendo na hora.
- **Itens que levam direto ao fim de jogo** só podem ser vendidos: obsidiana, vara de blaze, pérola do End,
  baú do End, casca de shulker, estrela do Nether, sinalizador, totem, maça e maçã dourada encantada. Não
  aparecem na vitrine, nas ordens, nas ofertas encantadas nem nos leilões. Lojas de jogadores podem vendê-los.
- **Itens de diamante e netherite** são caros para comprar, e a venda rende cerca de 20% do preço de compra.
- **Itens de outras dimensões** (quartzo, pedra luminosa, fungo do Nether...) custam de 20 a 100 vezes o preço
  de venda. Compensa mais ir buscar.
- **Farms têm limite.** Vender o mesmo item sem parar derruba a venda até 5% do normal; ela se recupera em dias.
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
| 4 / 7 / 13 | Até 1 / 2 / 3 lojas de baú próprias |
| 10 | Caravanas: pedidos grandes com recompensa alta |
| 12 / 18 / 25 | Vendas no mercado rendem +3% / +6% / +8% |
| 15 | Informante: veja o que chega na próxima troca da vitrine |
| 20 | Título de Mercador |
| 30 | Título de Barão do Comércio |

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
do baú. Escolha o **tipo de mercadoria** e pronto. Para fechar a loja, abra o baú e use **Fechar loja** no
painel do dono.

- **Tipo de mercadoria.** Cada loja aceita e vende uma categoria só (Minérios, Comida, Ferramentas...), inclusive
  por funil, depósito e balcão. Trocar custa $100, no painel do dono; o que for de outro tipo fica no baú sem
  vender. Lojas antigas recebem o tipo que mais têm em estoque, e a primeira troca delas é grátis.
- **Limite.** Sem empresa, até 3 lojas, conforme o nível da carreira. Uma empresa tem vagas próprias, que
  aumentam com o nível dela (veja Marcos). Acima do limite, as lojas mais novas ficam **paradas**: não vendem,
  mas nada se perde.

- **Clientes** aparecem a cada hora e compram do estoque. Mais clientes vêm com nível alto, uma vila por
  perto, um Caixa ao lado, fregueses fiéis e anúncios no jornal. Só metade dos clientes compra. Cada um traz
  um orçamento (em torno de $20, às vezes bem mais): leva muitas unidades do que é barato (até 32, ou meia
  pilha) e poucas do que é caro. Item mais caro que o orçamento demora para sair, só de vez em quando. Quando
  sai, vem um aviso dourado de **Venda grande!** com som. Uma loja vende no máximo 64 itens por hora.
- **Tela própria para o dono.** Mostra o faturamento das últimas 24 horas, o lucro, os clientes, a fidelidade
  e a margem de lucro. A margem pode ser definida para a loja inteira ou para cada item (role o mouse sobre
  ele).
- **Venda para outros jogadores.** Se você ativar essa opção, outros jogadores compram da sua loja por uma tela
  própria, pagando do bolso, e o dinheiro cai na sua conta.
- **Proteção.** Só o dono (ou um op agachado) abre, quebra e gerencia a loja. Explosões não destroem lojas e
  funis não puxam itens delas.
- **Indicador automático.** Um letreiro flutuante mostra o dono e o item em destaque.
- **Ranking semanal de lojistas.** Os 3 que mais faturam na semana ganham prêmios, e o 1º ganha uma conquista.

### Melhorias da loja

No painel do dono, a aba **Melhorias** vende três itens. Cada um é pago uma vez por loja e tem um botão de
ligar e desligar. Fechar a loja devolve 50% do que foi pago.

- **Depósito ($2.500).** Clique em **Escolher** e depois no baú (até 8 blocos da loja). Ele repõe a loja a cada
  hora e depois de cada venda a jogadores, até 2 pilhas de cada item. Fica trancado e protegido como a loja.
- **Fachada ($500).** Sete estilos de cor e enfeite para o letreiro.
- **Balcão de compras ($6.000).** A loja compra itens de outros jogadores. Você define item, preço e quantidade,
  em até 6 ofertas, e se a loja **revende** ou **guarda** o que comprar. O dinheiro sai da sua conta; numa loja de
  empresa, sai do caixa, com teto de 3x o preço justo, e o balcão para enquanto houver empréstimo. O dono e os
  membros da empresa não vendem para a própria loja.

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
- **Melhorias.** Terrenos encostados (lado a lado) do mesmo dono formam uma **propriedade** e pagam cada melhoria
  uma vez só. Um terreno separado é outra propriedade e paga de novo. Todas têm botão de ligar e desligar:
  - **Iluminação ($2.000).** Monstros não nascem ali, nem no escuro. Geradores continuam funcionando.
  - **Boas-vindas ($500).** Uma mensagem sua, de até 40 letras, para quem entra.
  - **Ponto de viagem ($10.000).** Perto de qualquer Caixa, a aba **Viagens** leva você, seus amigos e membros da
    empresa do terreno até o ponto. Cada viagem custa $20, mais $1 a cada 100 blocos ou $100 para mudar de
    dimensão. Não funciona em combate.
  - Vender o último terreno da propriedade devolve 50% das melhorias. Se você vender só uma parte, elas ficam com
    o resto.
- Ao entrar no terreno de alguém, a barra de ação mostra de quem é.

## Empresas

Em **Negócios › Empresa**, quem chegou ao nível 8 da carreira abre uma empresa por $500 (conta e, se faltar,
bolso). Tudo é feito pela tela. Cada jogador participa de uma empresa só.

- **Especialidade.** Ao abrir, escolha o tipo de produto (Minérios, Comida, Ferramentas...). As lojas da
  empresa vendem esses produtos 15% mais caro aos clientes NPC, e os clientes procuram esses itens 2x mais.
  Toda loja da empresa ainda recebe +1 cliente por hora.
- **Sub-área.** Escolha também uma segunda categoria, diferente da principal, que rende +10%. O dono troca
  a sub-área clicando nela no topo da aba; a troca custa $100 do caixa da empresa.
- **Caixa.** Lojas vinculadas pagam no caixa da empresa (clientes NPC e compras de jogadores). Qualquer membro
  faz aporte; só o CEO e o COO sacam, para a própria conta, com taxa de 5%.
- **Lojas e terrenos.** Cada membro vincula as próprias lojas e terrenos na lista da aba. Lojas vinculadas
  podem ser abertas e repostas por todos os membros; gerentes também mudam as margens. Em terrenos
  vinculados, todos os membros constroem. O mapa mostra os terrenos da empresa em dourado, com o nome dela.
- **Loja em terreno da empresa.** Loja vinculada que fica num terreno vinculado recebe +1 cliente por hora.
  **Centro comercial:** com 3 tipos de loja diferentes no mesmo conjunto de terrenos vizinhos da empresa, cada loja
  dali recebe mais +1; com 5 tipos, +2. Só contam lojas abertas e com estoque. Com o IPTU da empresa atrasado, o
  bônus para até a dívida ser paga.
- **IPTU da empresa.** Terrenos vinculados pagam o IPTU normal, tirado do caixa a cada 24 h com algum membro
  online. Sem dinheiro, vira dívida; depois de 3 cobranças sem pagar, o terreno mais novo volta a ser só do
  dono (ninguém perde o terreno).
- **Membros.** Dono e gerentes convidam jogadores online (até 10 contando convites); o convidado aceita na
  mesma aba. O dono promove funcionários a gerente. Quem sai ou é removido leva as lojas e terrenos de volta.
- **Marcos (★).** A empresa tem 10 níveis, de Startup a Império. Para subir, cumpre as metas do próximo nível:
  vendas totais, lojas e terrenos vinculados. Não é preciso ter outros membros. A aba mostra o progresso de cada meta. Cada
  nível dá um prêmio no caixa e melhorias que se somam: mais bônus na área principal e na sub-área, mais
  clientes por hora, mais vagas de membro, taxa de saque menor e limite de empréstimo maior. A subida é
  anunciada no chat para todos.

  | Nível | Nome | Vendas totais | Lojas (meta) | Terrenos | Prêmio | Limite de lojas |
  |---|---|---|---|---|---|---|
  | 1 | Startup | — | — | — | — | 3 |
  | 2 | Pequena empresa | $1.000 | 2 | 0 | $100 | 4 |
  | 3 | Comércio local | $4.000 | 3 | 0 | $250 | 5 |
  | 4 | Empresa regional | $12.000 | 4 | 1 | $500 | 6 |
  | 5 | Rede de lojas | $25.000 | 5 | 1 | $800 | 8 |
  | 6 | Grande empresa | $50.000 | 6 | 2 | $1.200 | 10 |
  | 7 | Corporação | $90.000 | 8 | 2 | $1.800 | 12 |
  | 8 | Conglomerado | $150.000 | 10 | 3 | $2.500 | 13 |
  | 9 | Multinacional | $240.000 | 11 | 3 | $3.500 | 14 |
  | 10 | Império | $360.000 | 12 | 4 | $5.000 | 15 |
- **Contratos.** CEO e COO digitam o nome do jogador em Membros e montam a proposta: cargo, salário próprio (em
  branco vale o do cargo), prazo em dias, comissão e multa. O jogador vê tudo antes de aceitar. Para renegociar,
  clique no nome do membro; o contrato novo só vale quando ele aceitar. Gerentes só enviam o convite simples.
  - **Comissão:** % do que as lojas da empresa venderem das unidades que a pessoa repôs. Tirar e devolver itens
    da empresa não gera comissão.
  - **Saída:** o caixa paga o salário atrasado, e quem encerrar antes do prazo paga a multa, até onde tiver
    dinheiro. No fim do prazo a pessoa continua na empresa com o salário do cargo.
- **Registro de itens.** Em Relatório › Itens, a chefia vê quem colocou e tirou itens das lojas e dos depósitos da
  empresa. Só o dono da loja pode quebrar o baú dela ou do depósito.
- **Relatório.** Gráfico do faturamento hora a hora nas últimas 24 h e ranking das lojas da empresa.
- **Salários.** O dono define um salário diário para gerentes e outro para funcionários. Ele é pago do caixa
  à meia-noite do mercado, direto na conta. Se faltar caixa, a empresa fica devendo e paga isso primeiro no
  dia seguinte. Salário é renda: paga imposto de renda como lojas, contratos e dividendos.
- **Banco.** Empréstimo empresarial de até 3× as vendas das últimas 24 h, que vai para o caixa. Os juros são
  de 6% ao dia, como o empréstimo pessoal, e as parcelas saem do caixa por 7 dias. Enquanto a empresa deve,
  ninguém saca do caixa. Com parcela atrasada, os dividendos também param.
- **Bolsa (IPO).** Com $2.000 em vendas totais, o dono abre o capital por $500 do caixa e oferece até 49% de
  1.000 ações. Elas aparecem em **Finanças › Ações** com ⌂ antes do nome. O preço é (caixa - dívida + 7 dias de
  vendas) ÷ 1.000, e sobe ou desce até 25% conforme as vendas crescem ou caem em relação ao dia anterior. Quem compra paga o caixa da empresa; quem vende recebe do caixa. O dono escolhe quanto das
  vendas do dia vira dividendo (até 50%), pago à meia-noite aos acionistas.
  **Investidores NPC** também negociam a cada hora, mas em uma hora não colocam mais que 1/24 das vendas do dia. Com vendas subindo e dividendos altos, eles compram, e o
  dinheiro entra no caixa. Com vendas caindo ou empréstimo atrasado, eles vendem, e a empresa paga com o
  caixa. A aba Bolsa mostra quantas ações eles têm, o humor deles e o que fizeram na última hora.
- **CEO e COO.** Quem abre a empresa é o CEO. Na lista de membros, o CEO pode nomear um membro como **COO**,
  o segundo dono. O COO faz tudo que o CEO faz: saca do caixa, define salários, pega empréstimo, abre capital,
  escolhe dividendos, troca a sub-área e promove ou rebaixa gerentes. Só o CEO fecha a empresa e escolhe ou
  tira o COO, e só pode haver um. Nomear outro COO faz o atual voltar a gerente. O COO pode sair da empresa
  normalmente. CEO e COO não podem comprar ações da própria empresa.
- **Fechar.** O CEO fecha a empresa com dois cliques. O empréstimo é quitado e as ações do público são
  recompradas pelo caixa; o resto vai para a conta do dono e tudo é desvinculado.

## Transferências

Em **Finanças › Transferir**, escolha um jogador na lista (online primeiro; dá para buscar pelo nome), digite o
valor e escolha se sai do bolso ou da conta. O botão pede um segundo clique para confirmar. O dinheiro cai na
conta corrente de quem recebe, mesmo offline, e a pessoa é avisada se estiver online. Não tem taxa e funciona
em qualquer lugar. O máximo é $1.000.000 por transferência, e toda transferência fica registrada no log do
servidor.

## Impostos e Banco Central

Para a economia não inflar, o dinheiro que os NPCs pagam é tributado, e o imposto sai do jogo. Tudo aparece em
**Finanças › Impostos**.

- **Vendas ao mercado.** De 0% a 8%, descontado na hora (a tela de venda já mostra o total líquido).
- **Imposto de renda.** Sobre a renda do dia vinda de lojas, contratos, salários e dividendos. Isento até $50 por dia;
  de 5% a 10% até $250 e o dobro acima disso. A isenção volta na virada do dia.
- **Empresas.** De 2% a 6% do que clientes NPC pagam às lojas da empresa.
- **Fortuna.** Até 0,2% por dia do saldo da conta acima de $5.000.
- **Banco Central.** Todo dia mede quanto o dinheiro por jogador ativo cresceu e usa a média dos últimos 3 dias,
  para que um dia atípico não mude os impostos. Acima da meta (3% ao dia), a "pressão" sobe um degrau de 5% e todas as alíquotas sobem juntas; abaixo da metade da meta, descem. Com pressão alta,
  a renda fixa também paga menos juros. As decisões saem no chat e na Gazeta.
- **Relatório da economia.** Todo dia o log do servidor mostra quanto dinheiro foi criado e destruído e de onde
  veio: mercado, lojas, contratos, dividendos, juros, prêmios, investidores NPC, terras, empresas e fortuna. Use
  esse relatório para ajustar o `settings.json` com números reais.
- **Correção monetária.** Terrenos, licenças e abrir ou mudar empresa acompanham o dinheiro médio por jogador
  (nunca abaixo do preço base, até 5×).
- Tudo pode ser ajustado ou desligado por datapack (`taxes` no `settings.json`).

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

## Personalizar telas

O botão **⚙**, no canto direito da tela do mercado, abre as preferências. Elas valem na hora, ficam salvas só no
computador do jogador (`config/cmsj_economy-client.json`) e servem em qualquer mundo ou servidor.

- **Temas:** Escuro, Claro, Vanilla, Nether, Oceano e Contraste, no mercado e nas telas das lojas. O jornal mantém
  o visual próprio.
- **Cor de destaque:** muda títulos e abas.
- **Alta e queda:** verde e vermelho, ou azul e laranja para daltônicos (vale também no mapa de terrenos).
- **Aba inicial:** Mercado, Empresa, Lojas ou a última usada. O Caixa continua abrindo no Banco.
- **Contratos na tela do jogo:** escolha o canto ou esconda.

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

Guia completo com exemplos: **[docs/datapacks.pt-BR.md](docs/datapacks.pt-BR.md)**.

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
| `firm/` | Empresas de jogadores |
| `land/` | Terrenos e melhorias |
| `tax/` | Impostos e Banco Central |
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
