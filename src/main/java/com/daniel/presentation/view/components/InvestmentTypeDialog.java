package com.daniel.presentation.view.components;

import com.daniel.presentation.view.util.UiDates;

import com.daniel.core.domain.entity.Enums.CategoryEnum;
import com.daniel.core.domain.entity.Enums.LiquidityEnum;
import com.daniel.core.domain.entity.Enums.InvestmentTypeEnum;
import com.daniel.core.domain.entity.Enums.IndexTypeEnum;
import com.daniel.core.util.Money;
import com.daniel.infrastructure.api.BrapiClient;
import com.daniel.presentation.view.components.ToastHost;

import com.daniel.presentation.view.util.DialogChrome;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

public final class InvestmentTypeDialog extends Dialog<InvestmentTypeDialog.InvestmentTypeData> {

    private enum RentabilityMode {
        FIXED_RATE("Taxa Fixa (% a.a.)"),
        BENCHMARK_PERCENT("% do Benchmark"),
        HYBRID("Híbrida (Índice + Taxa)");

        private final String display;
        RentabilityMode(String display) { this.display = display; }
        public String getDisplay() { return display; }
    }

    private static final Pattern WHOLE_QUANTITY = Pattern.compile("[0-9]+|[1-9][0-9]{0,2}(\\.[0-9]{3})+");

    private final TextField nameField = new TextField();
    private final ComboBox<CategoryEnum> categoryCombo = new ComboBox<>();
    private final ComboBox<LiquidityEnum> liquidityCombo = new ComboBox<>();
    private final DatePicker datePicker = new DatePicker();

    private final ComboBox<RentabilityMode> rentabilityModeCombo = new ComboBox<>();
    private RentabilityMode currentRentabilityMode = RentabilityMode.FIXED_RATE;

    private final TextField profitabilityField = new TextField();
    private final ComboBox<String> benchmarkCombo = new ComboBox<>();
    private final TextField benchmarkPercentField = new TextField();
    private final TextField hybridFixedField = new TextField();
    private final TextField hybridIndexField = new TextField();

    private final TextField investedValueField = new TextField();
    private final Label autoFillLabel = new Label("✓ Calculado automaticamente");

    private final ComboBox<InvestmentTypeEnum> typeCombo = new ComboBox<>();
    private final ComboBox<IndexTypeEnum> indexCombo = new ComboBox<>();
    private final TextField indexPercentageField = new TextField();

    private final TickerAutocompleteField tickerField = new TickerAutocompleteField();
    private final TextField purchasePriceField = new TextField();
    private final TextField quantityField = new TextField();
    private final TextArea noteField = new TextArea();

    // Opening (ledger) — create mode only
    private final ToggleGroup openingGroup = new ToggleGroup();
    private final RadioButton openingZero = new RadioButton("Começar do zero — a primeira compra/aplicação entra depois como movimento");
    private final RadioButton openingImport = new RadioButton("Já possuo este saldo — registrar como saldo inicial (não é aporte nem lucro)");
    private final Label openingHint = new Label();

    // Container VBoxes for visibility control
    private VBox indexFieldsBox;
    private VBox rentabilitySection;
    private VBox ativoCard;
    private VBox fixedRateBox;
    private VBox benchmarkBox;
    private VBox hybridBox;

    private Timer debounceTimer;
    private Timeline tickerLookupDebounce;
    private String lastAutoFilledTicker = null;
    private boolean applyingBrapiPrice = false;
    private final boolean isEdit;

    public InvestmentTypeDialog(String title, InvestmentTypeData existing) {
        this.isEdit = existing != null;

        setTitle(title);
        setHeaderText(null);

        // Apply dark theme
        getDialogPane().getStylesheets().add(
                getClass().getResource("/styles/app.css").toExternalForm());
        getDialogPane().getStyleClass().add("dark-dialog");

        ButtonType confirmButton = new ButtonType(isEdit ? "Atualizar" : "Criar", ButtonBar.ButtonData.OK_DONE);
        getDialogPane().getButtonTypes().addAll(confirmButton, ButtonType.CANCEL);

        // Size: wide enough for two columns, but the height follows the screen (DialogChrome caps it)
        getDialogPane().setMinWidth(560);
        getDialogPane().setPrefWidth(720);
        getDialogPane().setPrefHeight(620);

        TabPane tabPane = new TabPane();
        tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        tabPane.setMinHeight(0);

        Tab tab1 = new Tab("Dados básicos", buildBasicTab());
        Tab tab2 = new Tab("Tipo e rentabilidade", buildTypeTab());
        tabPane.getTabs().addAll(tab1, tab2);
        if (!isEdit) tabPane.getTabs().add(new Tab("Saldo inicial", buildOpeningTab()));

        // Shared frame: header (title + close, draggable) and a body that scrolls on its own; the
        // tabs scroll internally too, so the Criar/Cancelar bar is reachable in a short window.
        DialogChrome.frame(this, title, tabPane, () -> true);

        // ── Dim overlay lifecycle ──
        showingProperty().addListener((obs, wasShowing, isShowing) -> {
            if (isShowing) ToastHost.showDim();
            else ToastHost.hideDim();
        });

        if (existing != null) {
            fillExistingData(existing);
        } else {
            datePicker.setValue(LocalDate.now());
        }
        UiDates.applyBrFormat(datePicker);

        // Listeners
        typeCombo.valueProperty().addListener((o, a, b) -> updateTypeVisibility());
        categoryCombo.valueProperty().addListener((o, a, b) -> {
            updateRentabilityVisibility();
            updateTypeComboItems();
        });

        purchasePriceField.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!applyingBrapiPrice) {
                lastAutoFilledTicker = null;
            }
            scheduleAutoFill();
        });
        quantityField.textProperty().addListener((obs, oldVal, newVal) -> scheduleAutoFill());
        purchasePriceField.setOnAction(e -> updateInvestedValueForStock());
        quantityField.setOnAction(e -> updateInvestedValueForStock());

        tickerLookupDebounce = new Timeline(new KeyFrame(
                Duration.millis(350),
                ev -> {
                    String val = tickerField.getText();
                    if (val != null && val.length() >= 4) {
                        loadStockDataFromBrapi(val);
                    }
                }
        ));
        tickerLookupDebounce.setCycleCount(1);

        tickerField.textProperty().addListener((obs, old, newVal) -> {
            tickerLookupDebounce.stop();
            if (newVal != null && newVal.length() >= 4) {
                tickerLookupDebounce.playFromStart();
            } else if (lastAutoFilledTicker != null) {
                purchasePriceField.clear();
                lastAutoFilledTicker = null;
            }
        });

        rentabilityModeCombo.valueProperty().addListener((obs, old, newVal) -> {
            currentRentabilityMode = newVal;
            updateRentabilityModeInputs();
        });

        setResultConverter(buttonType -> {
            if (buttonType == confirmButton) return buildResult();
            return null;
        });

        Button btn = (Button) getDialogPane().lookupButton(confirmButton);
        btn.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            if (!validate()) event.consume();
        });

        // Style buttons after layout
        Platform.runLater(() -> {
            Button confirmBtn = (Button) getDialogPane().lookupButton(confirmButton);
            if (confirmBtn != null) confirmBtn.getStyleClass().add("primary-btn");
            Button cancelBtn = (Button) getDialogPane().lookupButton(ButtonType.CANCEL);
            if (cancelBtn != null) cancelBtn.getStyleClass().add("ghost-btn");
        });

        updateTypeVisibility();
        updateRentabilityVisibility();
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private VBox buildCard(String title, Node... children) {
        VBox card = new VBox(10);
        card.getStyleClass().add("card");
        if (title != null && !title.isBlank()) {
            Label lbl = new Label(title);
            lbl.getStyleClass().add("card-title");
            card.getChildren().add(lbl);
        }
        card.getChildren().addAll(children);
        return card;
    }

    private ScrollPane wrapInScroll(VBox content) {
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.getStyleClass().add("scroll-pane");
        return sp;
    }

    private void scheduleAutoFill() {
        if (debounceTimer != null) debounceTimer.cancel();
        debounceTimer = new Timer();
        debounceTimer.schedule(new TimerTask() {
            @Override public void run() {
                Platform.runLater(() -> updateInvestedValueForStock());
            }
        }, 500);
    }

    // ── Tab builders ─────────────────────────────────────────────────────────

    private ScrollPane buildBasicTab() {
        // Card 1: Identificação
        Label nameLabel = new Label("Nome do Investimento *");
        nameLabel.getStyleClass().add("form-label");
        nameField.setPromptText("Ex: Tesouro Selic 2027, Ações PETR4...");
        VBox identCard = buildCard("Identificação", nameLabel, nameField);

        // Card 2: Classificação (categoria + liquidez lado a lado)
        categoryCombo.getItems().addAll(CategoryEnum.values());
        categoryCombo.setPromptText("Selecione a categoria");
        categoryCombo.setCellFactory(lv -> new CategoryCell());
        categoryCombo.setButtonCell(new CategoryCell());
        categoryCombo.setMaxWidth(Double.MAX_VALUE);

        liquidityCombo.getItems().addAll(LiquidityEnum.values());
        liquidityCombo.setPromptText("Selecione a liquidez");
        liquidityCombo.setCellFactory(lv -> new LiquidityCell());
        liquidityCombo.setButtonCell(new LiquidityCell());
        liquidityCombo.setMaxWidth(Double.MAX_VALUE);

        Label catLabel2 = new Label("Categoria *");
        catLabel2.getStyleClass().add("form-label");
        Label liqLabel2 = new Label("Liquidez *");
        liqLabel2.getStyleClass().add("form-label");
        VBox catBox = new VBox(4, catLabel2, categoryCombo);
        VBox liqBox = new VBox(4, liqLabel2, liquidityCombo);
        HBox.setHgrow(catBox, Priority.ALWAYS);
        HBox.setHgrow(liqBox, Priority.ALWAYS);
        HBox classifRow = new HBox(12, catBox, liqBox);

        VBox classifCard = buildCard("Classificação", classifRow);

        // Card 3: Data
        Label dateLabel = new Label("Data do Investimento *");
        dateLabel.getStyleClass().add("form-label");
        datePicker.setPromptText("Selecione a data");
        datePicker.setMaxWidth(Double.MAX_VALUE);
        VBox dateCard = buildCard("Data", dateLabel, datePicker);

        Label noteLabel = new Label("Observação");
        noteLabel.getStyleClass().add("form-label");
        noteField.setPromptText("Anotações sobre este investimento (persistidas no cadastro)");
        noteField.setPrefRowCount(2);
        noteField.setWrapText(true);
        VBox noteCard = buildCard("Observação", noteLabel, noteField);

        VBox content = new VBox(14, identCard, classifCard, dateCard, noteCard);
        content.setPadding(new Insets(14));

        return wrapInScroll(content);
    }

    private ScrollPane buildOpeningTab() {
        openingZero.setToggleGroup(openingGroup);
        openingImport.setToggleGroup(openingGroup);
        openingZero.setSelected(true);
        openingZero.setWrapText(true);
        openingImport.setWrapText(true);
        openingHint.getStyleClass().add("text-helper");
        openingHint.setWrapText(true);
        openingHint.setText("Com \"Começar do zero\", o valor investido e a quantidade ficam só como referência do cadastro; "
                + "o patrimônio só muda quando você registrar um aporte e uma compra. Com \"Já possuo este saldo\", a quantidade e o "
                + "valor investido informados viram o saldo inicial no histórico de movimentações (não é aporte nem lucro).");
        VBox card = buildCard("Como o saldo entra no histórico", openingZero, openingImport, openingHint);
        VBox content = new VBox(14, card);
        content.setPadding(new Insets(14));
        return wrapInScroll(content);
    }

    private ScrollPane buildTypeTab() {
        // ── Card 1: Tipo de Investimento ──
        typeCombo.getItems().addAll(InvestmentTypeEnum.values());
        typeCombo.setPromptText("Selecione o tipo");
        typeCombo.setMaxWidth(Double.MAX_VALUE);
        typeCombo.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(InvestmentTypeEnum item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "" : typeDisplayName(item));
            }
        });
        typeCombo.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(InvestmentTypeEnum item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "" : typeDisplayName(item));
            }
        });

        // Index fields (visible only for POS_FIXADO / HIBRIDO)
        indexCombo.getItems().addAll(IndexTypeEnum.values());
        indexCombo.setPromptText("CDI, Selic, IPCA");
        indexCombo.setMaxWidth(Double.MAX_VALUE);
        indexPercentageField.setPromptText("Ex: 110 (para 110% do índice)");

        Label indexLabel2 = new Label("Índice");
        indexLabel2.getStyleClass().add("form-label");
        Label indexPctLabel = new Label("Percentual do Índice (%)");
        indexPctLabel.getStyleClass().add("form-label");
        Label indexPctHint = new Label("Informe o percentual em relação ao índice. Ex: 110 = 110% do CDI.");
        indexPctHint.getStyleClass().add("text-helper");
        indexPctHint.setWrapText(true);

        indexFieldsBox = new VBox(8,
                indexLabel2, indexCombo,
                indexPctLabel, indexPercentageField, indexPctHint);
        indexFieldsBox.setVisible(false);
        indexFieldsBox.setManaged(false);

        Label typeLbl = new Label("Tipo *");
        typeLbl.getStyleClass().add("form-label");
        VBox typeCard = buildCard("Tipo de Investimento",
                typeLbl, typeCombo, indexFieldsBox);

        // ── Card 2: Rentabilidade ──
        rentabilityModeCombo.getItems().addAll(RentabilityMode.values());
        rentabilityModeCombo.setValue(RentabilityMode.FIXED_RATE);
        rentabilityModeCombo.setMaxWidth(Double.MAX_VALUE);
        rentabilityModeCombo.setCellFactory(lv -> new ListCell<>() {
            @Override protected void updateItem(RentabilityMode item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "" : item.getDisplay());
            }
        });
        rentabilityModeCombo.setButtonCell(new ListCell<>() {
            @Override protected void updateItem(RentabilityMode item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "" : item.getDisplay());
            }
        });

        // Fixed rate sub-box
        profitabilityField.setPromptText("Ex: 13.75");
        profitabilityField.setTextFormatter(createDecimalFormatter());
        Label rentAbLabel = new Label("Rentabilidade Anual (%)");
        rentAbLabel.getStyleClass().add("form-label");
        fixedRateBox = new VBox(6, rentAbLabel, profitabilityField);

        // Benchmark sub-box
        benchmarkCombo.getItems().addAll("CDI", "SELIC", "IPCA");
        benchmarkCombo.setValue("CDI");
        benchmarkCombo.setMaxWidth(Double.MAX_VALUE);
        benchmarkPercentField.setPromptText("Ex: 110 (= 110% do CDI)");
        Label benchLabel2 = new Label("Benchmark");
        benchLabel2.getStyleClass().add("form-label");
        Label benchPctLabel2 = new Label("Percentual do Benchmark (%)");
        benchPctLabel2.getStyleClass().add("form-label");
        benchmarkBox = new VBox(6,
                benchLabel2, benchmarkCombo,
                benchPctLabel2, benchmarkPercentField);

        // Hybrid sub-box
        hybridFixedField.setPromptText("Ex: 5.0");
        hybridIndexField.setPromptText("Ex: 4.5 (IPCA estimado)");
        Label hybFixLabel = new Label("Taxa Fixa (% a.a.)");
        hybFixLabel.getStyleClass().add("form-label");
        Label hybIdxLabel = new Label("Taxa do Índice (% a.a.)");
        hybIdxLabel.getStyleClass().add("form-label");
        hybridBox = new VBox(6,
                hybFixLabel, hybridFixedField,
                hybIdxLabel, hybridIndexField);

        Label profitHint = new Label("💡 Não aplicável para Ações, FIIs e Criptomoedas.");
        profitHint.getStyleClass().add("text-helper");
        profitHint.setWrapText(true);

        Label modalidadeLabel = new Label("Modalidade:");
        modalidadeLabel.getStyleClass().add("form-label");
        rentabilitySection = new VBox(10,
                modalidadeLabel, rentabilityModeCombo,
                fixedRateBox, benchmarkBox, hybridBox,
                profitHint);

        VBox rentCard = buildCard("Rentabilidade", rentabilitySection);

        // ── Card 3: Ativo (apenas ACAO) ──
        purchasePriceField.setPromptText("R$ 35,50");
        purchasePriceField.setTextFormatter(Money.currencyFormatterEditable());
        quantityField.setPromptText("100");

        Label tickerLbl = new Label("Ticker");
        tickerLbl.getStyleClass().add("form-label");
        Label priceLbl = new Label("Preço de Compra (unitário)");
        priceLbl.getStyleClass().add("form-label");
        Label qtyLbl = new Label("Quantidade");
        qtyLbl.getStyleClass().add("form-label");
        ativoCard = buildCard("Ativo",
                tickerLbl, tickerField,
                priceLbl, purchasePriceField,
                qtyLbl, quantityField);
        ativoCard.setVisible(false);
        ativoCard.setManaged(false);

        // ── Card 4: Valor Investido ──
        investedValueField.setPromptText("R$ 0,00");
        investedValueField.setTextFormatter(Money.currencyFormatterEditable());
        Money.applyFormatOnBlur(investedValueField);

        autoFillLabel.getStyleClass().addAll("text-xs", "state-positive");
        autoFillLabel.setVisible(false);
        autoFillLabel.setManaged(false);

        Label valueHint = new Label("💡 Para ações/FIIs, preenchido automaticamente (Preço × Quantidade)");
        valueHint.getStyleClass().add("text-helper");
        valueHint.setWrapText(true);

        Label valueLbl = new Label("Valor Investido *");
        valueLbl.getStyleClass().add("form-label");
        VBox valueCard = buildCard("Valor Investido",
                valueLbl, investedValueField,
                autoFillLabel, valueHint);

        VBox content = new VBox(14, typeCard, rentCard, ativoCard, valueCard);
        content.setPadding(new Insets(14));

        return wrapInScroll(content);
    }

    // ── Visibility updaters ───────────────────────────────────────────────────

    private void updateTypeVisibility() {
        InvestmentTypeEnum type = typeCombo.getValue();

        setVisible(indexFieldsBox, false);
        setVisible(ativoCard, false);

        if (type == null) return;

        switch (type) {
            case POS_FIXADO, HIBRIDO -> setVisible(indexFieldsBox, true);
            case ACAO -> setVisible(ativoCard, true);
            case PREFIXADO, FUNDO -> { /* no extra fields */ }
        }
    }

    private void updateRentabilityVisibility() {
        CategoryEnum cat = categoryCombo.getValue();
        if (cat == null) return;

        boolean isVariableIncome = cat == CategoryEnum.ACOES ||
                cat == CategoryEnum.FUNDOS_IMOBILIARIOS ||
                cat == CategoryEnum.CRIPTOMOEDAS;

        setVisible(rentabilitySection, !isVariableIncome);

        if (!isVariableIncome) {
            updateRentabilityModeInputs();
        }
    }

    private void updateRentabilityModeInputs() {
        setVisible(fixedRateBox, false);
        setVisible(benchmarkBox, false);
        setVisible(hybridBox, false);

        if (currentRentabilityMode == null) return;

        switch (currentRentabilityMode) {
            case FIXED_RATE     -> setVisible(fixedRateBox, true);
            case BENCHMARK_PERCENT -> setVisible(benchmarkBox, true);
            case HYBRID         -> setVisible(hybridBox, true);
        }
    }

    private static void setVisible(Node node, boolean visible) {
        if (node == null) return;
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void updateTypeComboItems() {
        CategoryEnum cat = categoryCombo.getValue();
        InvestmentTypeEnum previousSelection = typeCombo.getValue();
        typeCombo.getItems().clear();

        if (cat == null) {
            typeCombo.getItems().addAll(InvestmentTypeEnum.values());
        } else {
            switch (cat) {
                case RENDA_FIXA, PREVIDENCIA -> typeCombo.getItems().addAll(
                        InvestmentTypeEnum.PREFIXADO, InvestmentTypeEnum.POS_FIXADO, InvestmentTypeEnum.HIBRIDO);
                case ACOES, FUNDOS_IMOBILIARIOS, CRIPTOMOEDAS -> typeCombo.getItems().add(InvestmentTypeEnum.ACAO);
                case FUNDOS -> typeCombo.getItems().add(InvestmentTypeEnum.FUNDO);
                case OUTROS -> typeCombo.getItems().addAll(InvestmentTypeEnum.values());
            }
        }

        if (previousSelection != null && typeCombo.getItems().contains(previousSelection)) {
            typeCombo.setValue(previousSelection);
        } else if (typeCombo.getItems().size() == 1) {
            typeCombo.setValue(typeCombo.getItems().get(0));
        }
    }

    private String typeDisplayName(InvestmentTypeEnum type) {
        return switch (type) {
            case PREFIXADO -> "Prefixado";
            case POS_FIXADO -> "Pós-Fixado";
            case HIBRIDO -> "Híbrido";
            case ACAO -> "Ação";
            case FUNDO -> "Fundo de Investimento";
        };
    }

    // ── Auto-fill ────────────────────────────────────────────────────────────

    private void updateInvestedValueForStock() {
        String priceText = purchasePriceField.getText();
        String qtyText = quantityField.getText();

        if (priceText == null || priceText.isBlank() || priceText.equals("R$ 0,00")) return;
        if (qtyText == null || qtyText.isBlank() || qtyText.equals("0")) return;

        long totalCents;
        try {
            long priceCents = Money.textToCentsOrZero(priceText);
            int quantity = parseQuantity(qtyText);
            if (priceCents == 0 || quantity == 0) return;
            totalCents = Math.multiplyExact(priceCents, quantity);
        } catch (NumberFormatException | ArithmeticException refused) {
            return; // runs while the user is still typing; the confirm validation reports the text
        }
        String formatted = BigDecimal.valueOf(totalCents, 2).toPlainString().replace('.', ',');

        investedValueField.clear();
        Platform.runLater(() -> {
            investedValueField.setText(formatted);
            investedValueField.positionCaret(formatted.length());
            setVisible(autoFillLabel, true);
        });
    }

    private void loadStockDataFromBrapi(String ticker) {
        CompletableFuture.supplyAsync(() -> {
            try {
                return BrapiClient.fetchStockData(ticker);
            } catch (Exception e) {
                return null;
            }
        }).thenAcceptAsync(data -> {
            if (data != null && data.isValid()) {
                Platform.runLater(() -> {
                    if (!ticker.equalsIgnoreCase(tickerField.getText())) return;
                    if (purchasePriceField.getText().isBlank() || lastAutoFilledTicker != null) {
                        applyingBrapiPrice = true;
                        purchasePriceField.setText(String.format("%.2f", data.regularMarketPrice()).replace('.', ','));
                        applyingBrapiPrice = false;
                        lastAutoFilledTicker = ticker;
                    }
                });
            }
        });
    }

    // ── Fill / validate / build result ───────────────────────────────────────

    private void fillExistingData(InvestmentTypeData data) {
        nameField.setText(data.name());

        if (data.category() != null) {
            try { categoryCombo.setValue(CategoryEnum.valueOf(data.category())); } catch (Exception ignored) {}
        }
        if (data.liquidity() != null) {
            try { liquidityCombo.setValue(LiquidityEnum.valueOf(data.liquidity())); } catch (Exception ignored) {}
        }
        if (data.investmentDate() != null) {
            datePicker.setValue(data.investmentDate());
        }
        if (data.profitability() != null) {
            profitabilityField.setText(data.profitability().toString());
        }
        if (data.investedValue() != null) {
            long cents = data.investedValue().multiply(BigDecimal.valueOf(100)).longValue();
            investedValueField.setText(String.format("%.2f", cents / 100.0).replace('.', ','));
        }
        if (data.typeOfInvestment() != null) {
            try { typeCombo.setValue(InvestmentTypeEnum.valueOf(data.typeOfInvestment())); } catch (Exception ignored) {}
        }
        if (data.indexType() != null) {
            try { indexCombo.setValue(IndexTypeEnum.valueOf(data.indexType())); } catch (Exception ignored) {}
        }
        if (data.indexPercentage() != null) {
            indexPercentageField.setText(data.indexPercentage().toPlainString().replace('.', ','));
        }
        if (data.ticker() != null) {
            tickerField.setText(data.ticker());
        }
        if (data.purchasePrice() != null) {
            long cents = data.purchasePrice().multiply(BigDecimal.valueOf(100)).longValue();
            purchasePriceField.setText(String.format("%.2f", cents / 100.0).replace('.', ','));
        }
        if (data.quantity() != null) {
            quantityField.setText(data.quantity().toString());
        }
        if (data.note() != null) {
            noteField.setText(data.note());
        }
    }

    TextField investedValueField() {
        return investedValueField;
    }

    TextField purchasePriceField() {
        return purchasePriceField;
    }

    /** Validation messages for the current form content; empty when the form may be submitted. */
    java.util.List<String> validationErrors() {
        java.util.List<String> errors = new java.util.ArrayList<>();

        if (nameField.getText().isBlank()) errors.add("Nome é obrigatório");
        if (categoryCombo.getValue() == null) errors.add("Categoria é obrigatória");
        if (liquidityCombo.getValue() == null) errors.add("Liquidez é obrigatória");
        if (UiDates.commitEditor(datePicker) == null) errors.add("Data inválida ou vazia: use dd/mm/aaaa ou aaaa-mm-dd.");

        CategoryEnum selectedCategory = categoryCombo.getValue();
        if (selectedCategory != null) {
            boolean isVariableIncome = selectedCategory == CategoryEnum.ACOES ||
                    selectedCategory == CategoryEnum.FUNDOS_IMOBILIARIOS ||
                    selectedCategory == CategoryEnum.CRIPTOMOEDAS;
            boolean isFunds = selectedCategory == CategoryEnum.FUNDOS;

            if (!isVariableIncome && !isFunds && profitabilityField.getText().isBlank() &&
                    currentRentabilityMode == RentabilityMode.FIXED_RATE) {
                errors.add("Rentabilidade é obrigatória para " + selectedCategory.getDisplayName());
            }
        }

        if (investedValueField.getText().isBlank() && (isEdit || openingImport.isSelected())) {
            errors.add("Valor é obrigatório");
        }
        // The editable filter admits partial texts ("1,2,3", "-", "R"); refuse them here, at the
        // boundary, so the result converter never throws and the typed text stays for correction.
        if (!investedValueField.getText().isBlank() && !parsesAsMoney(investedValueField.getText())) {
            errors.add("Valor investido inválido: " + investedValueField.getText().trim() + " (use algo como 1234,56)");
        }
        if (!purchasePriceField.getText().isBlank() && !parsesAsMoney(purchasePriceField.getText())) {
            errors.add("Preço de compra inválido: " + purchasePriceField.getText().trim() + " (use algo como 35,50)");
        }
        checkRate(errors, profitabilityField, "Rentabilidade inválida", "13,75");
        checkRate(errors, indexPercentageField, "Percentual do índice inválido", "110 ou 110,5");
        try {
            parseQuantity(quantityField.getText());
        } catch (NumberFormatException e) {
            errors.add("Quantidade inválida: " + quantityField.getText().trim()
                    + " (use um número inteiro, como 1500 ou 1.500)");
        }
        if (!isEdit && openingImport.isSelected()
                && typeCombo.getValue() == InvestmentTypeEnum.ACAO && quantityField.getText().isBlank()) {
            errors.add("Quantidade inteira é obrigatória para importar saldo de ação/FII");
        }
        return errors;
    }

    private static void checkRate(java.util.List<String> errors, TextField field, String problem, String example) {
        if (field.getText().isBlank()) return;
        try {
            Money.parseRate(field.getText());
        } catch (NumberFormatException e) {
            errors.add(problem + ": " + field.getText().trim() + " (use algo como " + example + ")");
        }
    }

    /** Null when blank; otherwise a whole number, optionally with thousands dots. */
    private static Integer parseQuantity(String text) {
        if (text == null || text.isBlank()) return null;
        String s = text.trim();
        if (!WHOLE_QUANTITY.matcher(s).matches()) throw new NumberFormatException("Quantidade inválida: " + s);
        return Integer.valueOf(s.replace(".", ""));
    }

    private static boolean parsesAsMoney(String text) {
        try {
            Money.textToCentsSafe(text);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean validate() {
        java.util.List<String> errors = validationErrors();
        if (!errors.isEmpty()) {
            StringBuilder text = new StringBuilder();
            for (String e : errors) text.append("• ").append(e).append('\n');
            Alert alert = com.daniel.presentation.view.util.Dialogs.buildAlert(Alert.AlertType.ERROR,
                    "Validação", "Corrija os erros:", text.toString(), getDialogPane().getScene().getWindow());
            alert.showAndWait();
            return false;
        }

        return true;
    }

    InvestmentTypeData buildResult() {
        String name = nameField.getText().trim();
        String category = categoryCombo.getValue().name();
        String liquidity = liquidityCombo.getValue().name();
        LocalDate date = UiDates.commitEditor(datePicker);
        if (date == null) throw new IllegalArgumentException("Data inválida ou vazia");

        BigDecimal profitability = null;
        if (!profitabilityField.getText().isBlank()) {
            profitability = Money.parseRate(profitabilityField.getText());
        }

        BigDecimal investedValue = null;
        if (!investedValueField.getText().isBlank()) {
            long cents = Money.textToCentsOrZero(investedValueField.getText());
            investedValue = BigDecimal.valueOf(cents).divide(BigDecimal.valueOf(100));
        }

        String typeOfInv = typeCombo.getValue() != null ? typeCombo.getValue().name() : null;
        String indexType = indexCombo.getValue() != null ? indexCombo.getValue().name() : null;

        BigDecimal indexPerc = null;
        if (!indexPercentageField.getText().isBlank()) {
            indexPerc = Money.parseRate(indexPercentageField.getText());
        }

        String ticker = tickerField.getText().isBlank() ? null : tickerField.getText().trim().toUpperCase();

        BigDecimal purchasePrice = null;
        if (!purchasePriceField.getText().isBlank()) {
            long priceCents = Money.textToCentsOrZero(purchasePriceField.getText());
            purchasePrice = BigDecimal.valueOf(priceCents).divide(BigDecimal.valueOf(100));
        }

        Integer quantity = parseQuantity(quantityField.getText());

        String note = noteField.getText() == null || noteField.getText().isBlank() ? null : noteField.getText().trim();
        boolean importBalance = !isEdit && openingImport.isSelected();

        return new InvestmentTypeData(
                name, category, liquidity, date, profitability, investedValue,
                typeOfInv, indexType, indexPerc, ticker, purchasePrice, quantity, note, importBalance
        );
    }

    // ── Formatters ───────────────────────────────────────────────────────────

    private TextFormatter<String> createDecimalFormatter() {
        return new TextFormatter<>(change -> {
            String text = change.getControlNewText();
            if (text.matches("\\d*[.,]?\\d{0,2}")) return change;
            return null;
        });
    }

    // ── List cells ───────────────────────────────────────────────────────────

    private static class CategoryCell extends ListCell<CategoryEnum> {
        @Override
        protected void updateItem(CategoryEnum item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null); setText(null);
            } else {
                Circle circle = new Circle(5);
                circle.setFill(Color.web(item.getColor()));
                HBox box = new HBox(8, circle, new Label(item.getDisplayName()));
                box.getStyleClass().add("cell-left");
                setGraphic(box); setText(null);
            }
        }
    }

    private static class LiquidityCell extends ListCell<LiquidityEnum> {
        @Override
        protected void updateItem(LiquidityEnum item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null); setText(null);
            } else {
                Circle circle = new Circle(5);
                circle.setFill(Color.web(item.getColor()));
                HBox box = new HBox(8, circle, new Label(item.getDisplayName()));
                box.getStyleClass().add("cell-left");
                setGraphic(box); setText(null);
            }
        }
    }

    // ── Data record ──────────────────────────────────────────────────────────

    public record InvestmentTypeData(
            String name,
            String category,
            String liquidity,
            LocalDate investmentDate,
            BigDecimal profitability,
            BigDecimal investedValue,
            String typeOfInvestment,
            String indexType,
            BigDecimal indexPercentage,
            String ticker,
            BigDecimal purchasePrice,
            Integer quantity,
            String note,
            boolean importBalance
    ) {
        public InvestmentTypeData(String name, String category, String liquidity, LocalDate investmentDate,
                                  BigDecimal profitability, BigDecimal investedValue, String typeOfInvestment,
                                  String indexType, BigDecimal indexPercentage, String ticker,
                                  BigDecimal purchasePrice, Integer quantity) {
            this(name, category, liquidity, investmentDate, profitability, investedValue, typeOfInvestment,
                    indexType, indexPercentage, ticker, purchasePrice, quantity, null, false);
        }
    }
}
