# BreakInv

BreakInv é um aplicativo desktop, feito em Java e JavaFX, para registrar e analisar uma carteira de investimentos. Os dados ficam em um banco SQLite no próprio computador; cotações vêm da [BRAPI](https://brapi.dev/) e os índices CDI, SELIC e IPCA vêm do Banco Central do Brasil.

## Download

Versão publicada: [v0.5.0](https://github.com/DeD-TechStack/BreakInv/releases/tag/v0.5.0), de 17/03/2026. Não é preciso instalar Java.

| Plataforma | Instalador |
| --- | --- |
| Windows 10/11 (x64) | [BreakInv-0.5.0.msi](https://github.com/DeD-TechStack/BreakInv/releases/download/v0.5.0/BreakInv-0.5.0.msi) |
| Linux Debian/Ubuntu (amd64) | [breakinv_0.5.0_amd64.deb](https://github.com/DeD-TechStack/BreakInv/releases/download/v0.5.0/breakinv_0.5.0_amd64.deb) |

**Aviso do SmartScreen:** o instalador do Windows não é assinado, então o Windows pode bloquear a primeira execução. Se você baixou o arquivo desta página, clique em **Mais informações** e depois em **Executar assim mesmo**.

No Linux, instale com `sudo apt install ./breakinv_0.5.0_amd64.deb`.

A v0.5.0 não traz arquivos `.sha256`. Para conferir o download, compare o hash do arquivo com o SHA256 que o GitHub mostra na página da release.

### O que mudou no código depois da v0.5.0

O restante deste README descreve o `main`, que ainda usa o número 0.5.0. As páginas do aplicativo são as mesmas, mas o instalador publicado **não** tem, entre outras mudanças:

- a correção que impede o primeiro registro da carteira de contar como lucro;
- o arredondamento dos valores para o centavo mais próximo;
- a remoção de uma estimativa indevida do IBOVESPA quando falta o histórico;
- a atualização automática de cotações ligada por padrão (na v0.5.0, marque a opção em **Configurações**);
- os ajustes visuais e o ícone próprio.

## Recursos

A navegação fica em uma barra lateral.

| Página | O que faz |
| --- | --- |
| Dashboard | Patrimônio total, lucro acumulado, comparação com o CDI, distribuição da carteira, maiores altas e desempenho contra CDI, SELIC, IPCA ou IBOVESPA |
| Carteira | Cadastro e venda de investimentos, com categoria, liquidez, índice de referência e, para ativos de bolsa, ticker, quantidade e preço de compra |
| Diversificação | Distribuição atual contra o modelo ARCA ou percentuais próprios, com sugestão de aportes para equilibrar sem vender |
| Análise | Consulta de um ticker, com indicadores de mercado e histórico de preços |
| Ranking | Variação do dia, rentabilidade acumulada e média móvel dos ativos com ticker |
| Simulação | Projeção por taxa fixa, percentual de CDI, SELIC ou IPCA, modalidade híbrida ou ticker |
| Extrato | Compras e vendas por período, total de aportes, lucro acumulado e patrimônio |
| Configurações | Token da BRAPI com teste de conexão, atualização de cotações, índices do Banco Central e tela de boas-vindas |

O aplicativo também guarda um registro diário da carteira, usado para mostrar a evolução ao longo do tempo.

## Dados e integrações

O banco é criado na primeira execução, fora da pasta de instalação:

```text
<pasta do usuário>/BreakInv/breakinv.db
```

Ele guarda investimentos, transações, registros diários e configurações. Não há servidor próprio nem conta de usuário. As chamadas de rede do aplicativo são:

- **BRAPI** (`brapi.dev`): cotações, dados de mercado e histórico. Os pedidos levam os tickers consultados e o seu token. O token é gratuito e informado em **Configurações**.
- **Banco Central** (`api.bcb.gov.br`): séries de CDI, SELIC e IPCA, convertidas para taxas anuais.

## Limites

- Sem cotação (falta de token ou de internet, por exemplo), o valor de um ativo com ticker é calculado pelo preço de compra.
- A quantidade de um ativo com ticker é um número inteiro.
- O valor de um investimento com rentabilidade anual informada é uma estimativa: juros compostos, contando apenas meses completos.
- O registro diário só é feito quando o aplicativo é usado; dias sem abrir ficam sem registro.
- Não há exportação, importação nem backup pelo aplicativo. Para guardar uma cópia, feche o app e copie o `breakinv.db`.
- O token da BRAPI fica salvo no banco sem criptografia.
- Não há instalador para macOS.

## Tecnologias

Java 21, JavaFX 21.0.10, Maven, SQLite (`sqlite-jdbc`), OkHttp, Gson, Ikonli (ícones Feather), CSS próprio e JUnit 5.

## Estrutura do projeto

```text
BreakInv/
├── .github/workflows/release.yml   # Instaladores gerados a partir de tags
├── docs/release.md                 # Guia de release e instalação
├── packaging/                      # Ícones dos instaladores
├── scripts/gen_icons.py            # Geração dos ícones
├── src/main/java/com/daniel/
│   ├── core/                       # Domínio, contratos e regras de negócio
│   ├── infrastructure/             # APIs, persistência SQLite e configuração
│   ├── main/                       # Inicialização (App)
│   └── presentation/               # Telas, componentes e view models
├── src/main/resources/             # Estilos e ícone
├── src/test/java/                  # Testes automatizados
└── pom.xml
```

## Como executar a partir do código

É preciso ter **JDK 21** e **Maven**.

```bash
mvn clean javafx:run   # executa o aplicativo
mvn test               # roda os testes
mvn clean package      # gera target/breakinv-0.5.0.jar, com as dependências
```

Executado assim, o aplicativo usa o mesmo banco da versão instalada.

Ao receber uma tag `vX.Y.Z`, o GitHub Actions gera o MSI e o DEB com `jpackage`, calcula o SHA256 de cada um e publica a release. O [guia de release](docs/release.md) (em inglês) detalha a instalação e a verificação.

## Licença

[MIT](LICENSE).
