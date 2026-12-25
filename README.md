# 📈 BreakInv

Aplicação desktop em **Java + JavaFX** para **controle, análise e acompanhamento de investimentos**, com persistência local em **SQLite** e integração com a **BRAPI** (cotações e histórico de ativos) e com o **Banco Central do Brasil** (CDI, SELIC e IPCA).

Versão atual: **0.5.0**.

---

## 📌 Visão geral

O BreakInv organiza a carteira de investimentos em uma interface desktop: cadastro de ativos, movimentações, evolução patrimonial e análise de desempenho.

A proposta é ser **local-first**: os dados ficam em um banco **SQLite** embarcado, sem backend próprio. As integrações externas só complementam a análise com dados de mercado e benchmarks; o uso principal não depende delas.

---

## ✨ Principais recursos

- Dashboard com visão consolidada da carteira
- KPIs de patrimônio, lucro/prejuízo e evolução patrimonial
- Snapshots diários para acompanhar a carteira ao longo do tempo
- Extrato de investimentos com movimentações por período
- Análise de diversificação do portfólio
- Simulação de cenários de investimento
- Ranking de ativos por desempenho
- Análise de Ativo: consulta de ticker, indicadores e histórico de preços
- Cadastro de tipos de investimento, com categoria, liquidez, índice de referência e, para ativos de bolsa, ticker, quantidade e preço de compra
- Configuração do token da BRAPI, com teste de conexão, atualização automática de cotações ao abrir o app e escolha do intervalo conforme o plano
- Atualização dos benchmarks CDI, SELIC e IPCA com um clique
- Tela de boas-vindas na primeira execução, com a carteira vazia

---

## 🧱 Tecnologias

- **Java 21** e **JavaFX 21.0.10**
- **Maven**
- **SQLite** (`sqlite-jdbc`)
- **OkHttp** e **Gson** para as chamadas HTTP
- **Ikonli** (ícones Feather)
- **CSS** próprio para o tema da interface
- **JUnit 5**

---

## 🏛️ Estrutura do projeto

```text
BreakInv/
├── .github/workflows/release.yml   # Build e publicação dos instaladores por tag
├── docs/release.md                 # Guia de release e instalação
├── packaging/                      # Ícones e recursos dos instaladores (Windows e Linux)
├── scripts/gen_icons.py            # Geração dos ícones a partir do SVG
├── src/
│   ├── main/
│   │   ├── java/com/daniel/
│   │   │   ├── core/               # Domínio, contratos e regras de negócio
│   │   │   ├── infrastructure/     # APIs (BRAPI, BCB), persistência SQLite e configuração
│   │   │   ├── main/               # Inicialização da aplicação (App)
│   │   │   └── presentation/       # Shell, páginas, componentes e view models
│   │   └── resources/              # Estilos (app.css) e ícone
│   └── test/java/com/daniel/       # Testes automatizados
├── LICENSE
└── pom.xml
```

---

## 🖥️ Páginas da aplicação

A navegação fica em uma barra lateral.

| Item do menu | Descrição |
| --- | --- |
| Dashboard | Visão geral da carteira com KPIs, gráficos e comparativos |
| Carteira | Cadastro dos tipos de investimento (página "Cadastrar Investimento") |
| Diversificação | Distribuição patrimonial e concentração da carteira |
| Análise | Consulta de ticker, métricas de mercado e histórico de preços |
| Ranking | Destaques de ativos por desempenho |
| Simulação | Projeção de cenários |
| Extrato | Histórico e consolidação de movimentações e resultados |
| Configurações | Token da BRAPI, intervalo de atualização, benchmarks do BCB e tela de boas-vindas |

---

## 🌐 Integrações externas

### BRAPI

Fornece cotações, dados de mercado e histórico de preços. Exige um token gratuito, obtido em [brapi.dev](https://brapi.dev/) e informado em **Configurações**. Quando não consegue a cotação (falta de token ou de internet, por exemplo), o app usa o preço de compra.

### Banco Central do Brasil (BCB)

A API pública do BCB fornece as séries de CDI, SELIC e IPCA, usadas como benchmarks. O app converte as taxas para base anual e guarda o último valor em cache local.

---

## 💾 Persistência de dados

O banco SQLite é criado automaticamente na primeira execução, em:

```text
<pasta do usuário>/BreakInv/breakinv.db
```

Ele guarda os investimentos cadastrados, as transações, os fluxos entre investimentos, os snapshots de caixa e de investimentos e as configurações do app (token, intervalo de atualização e últimas taxas do BCB). Não há servidor próprio; as chamadas de rede são as consultas à BRAPI, que levam os tickers consultados e o seu token, e ao BCB.

---

## 📦 Download e instalação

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

---

## ⚙️ Como executar a partir do código

### Pré-requisitos

- **JDK 21**
- **Maven**

### Desenvolvimento

```bash
mvn clean javafx:run
```

### Testes

```bash
mvn test
```

### Build

```bash
mvn clean package
```

O `package` gera um JAR único com as dependências em `target/` (`breakinv-<versão>.jar`).

---

## 🚀 Releases

Os instaladores são gerados pelo GitHub Actions quando uma tag no formato `vX.Y.Z` é enviada: o workflow compila o JAR, monta um runtime com `jlink`, empacota com `jpackage` (MSI no Windows, DEB no Linux), calcula os checksums SHA256 e publica tudo na release.

---

## 🧠 Objetivo do projeto

Projeto de portfólio, voltado a:

- desenvolvimento desktop com **JavaFX**
- organização em camadas (domínio, infraestrutura, apresentação)
- persistência local com **SQLite**
- consumo de APIs com **OkHttp** e **Gson**
- regras de negócio do contexto de investimentos
- interface rica em dados, gráficos e indicadores

---

## 📌 Status

O BreakInv está em evolução contínua, com foco em refinamento visual, melhoria da experiência de uso, evolução das análises da carteira e das integrações de mercado.

---

## 📄 Licença

Licenciado sob a **MIT License**. Veja o arquivo `LICENSE`.
