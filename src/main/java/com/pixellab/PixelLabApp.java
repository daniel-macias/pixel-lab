package com.pixellab;

import com.pixellab.processing.DitherMethod;
import com.pixellab.processing.ImageExporter;
import com.pixellab.processing.ImageProcessor;
import com.pixellab.processing.ProcessingConfig;
import com.pixellab.processing.ProcessingResult;
import com.pixellab.processing.QuantizationMethod;
import com.pixellab.ui.PreviewPane;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.PixelWriter;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

public final class PixelLabApp extends Application {
    private final ImageProcessor processor = new ImageProcessor();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "pixel-lab-processor");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicLong loadId = new AtomicLong();
    private final AtomicLong processingId = new AtomicLong();
    private final PauseTransition debounce = new PauseTransition(Duration.millis(140));
    private final PreviewPane.ViewState viewState = new PreviewPane.ViewState();
    private final List<PaletteEntry> palette = new ArrayList<>();

    private BufferedImage original;
    private BufferedImage processed;
    private PreviewPane sourcePreview;
    private PreviewPane outputPreview;
    private VBox paletteView;
    private Label status;
    private Slider colorCount;
    private Slider strength;
    private Slider brightness;
    private Slider contrast;
    private Slider saturation;
    private Slider hue;
    private Slider gamma;
    private ComboBox<QuantizationMethod> quantizer;
    private ComboBox<DitherMethod> dither;
    private TextField widthField;
    private TextField heightField;
    private Spinner<Integer> seed;
    private CheckBox serpentine;
    private CheckBox lockPalette;
    private CheckBox invert;
    private CheckBox grayscale;
    private CheckBox gradient;
    private ColorPicker tint;
    private ColorPicker shadow;
    private ColorPicker highlight;
    private Future<?> latestTask;

    @Override
    public void start(Stage stage) {
        stage.setTitle("Pixel Lab");
        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color: #303030; -fx-font-family: 'Monospaced'; -fx-font-size: 11px;");
        sourcePreview = new PreviewPane("Original", viewState);
        outputPreview = new PreviewPane("Processed", viewState);
        root.setTop(createToolbar(stage));
        root.setCenter(createWorkspace());
        root.setBottom(createPaletteBar());
        root.getStylesheets().add(getClass().getResource("/com/pixellab/pixel-lab.css").toExternalForm());
        root.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) event.acceptTransferModes(TransferMode.COPY);
            event.consume();
        });
        root.setOnDragDropped(event -> dropImage(event));
        Scene scene = new Scene(root, 1280, 760);
        stage.setMinWidth(980);
        stage.setMinHeight(620);
        stage.setScene(scene);
        stage.show();
        setStatus("Open or drop an image to begin.");
    }

    private HBox createToolbar(Stage stage) {
        Button open = button("OPEN", () -> chooseImage(stage));
        Button save = button("EXPORT PNG", () -> exportImage(stage, false));
        Button indexed = button("INDEXED PNG", () -> exportImage(stage, true));
        Button gpl = button("GPL", () -> exportPalette(stage, false));
        Button loadGpl = button("LOAD GPL", () -> importPalette(stage));
        Button strip = button("PALETTE PNG", () -> exportPalette(stage, true));
        Button copy = button("COPY IMAGE", this::copyImage);
        Button resetView = button("RESET VIEW", viewState::reset);
        status = new Label("Ready");
        status.setTextFill(Color.LIGHTGRAY);
        HBox bar = new HBox(7, open, save, indexed, gpl, loadGpl, strip, copy, resetView, new Separator(Orientation.VERTICAL), status);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(8));
        bar.setStyle("-fx-background-color: #454545; -fx-border-color: #161616;");
        HBox.setHgrow(status, Priority.ALWAYS);
        return bar;
    }

    private HBox createWorkspace() {
        VBox originalColumn = previewColumn("ORIGINAL", sourcePreview);
        VBox outputColumn = previewColumn("OUTPUT", outputPreview);
        VBox controls = createControls();
        HBox workspace = new HBox(7, originalColumn, outputColumn, controls);
        workspace.setPadding(new Insets(8, 8, 4, 8));
        HBox.setHgrow(originalColumn, Priority.ALWAYS);
        HBox.setHgrow(outputColumn, Priority.ALWAYS);
        originalColumn.setMaxWidth(Double.MAX_VALUE);
        outputColumn.setMaxWidth(Double.MAX_VALUE);
        return workspace;
    }

    private VBox previewColumn(String title, PreviewPane preview) {
        Label label = new Label(title);
        label.setTextFill(Color.web("#d8d8d8"));
        VBox column = new VBox(4, label, preview);
        column.setMinWidth(220);
        VBox.setVgrow(preview, Priority.ALWAYS);
        return column;
    }

    private VBox createControls() {
        VBox content = new VBox(8);
        content.setPadding(new Insets(8));
        content.setMinWidth(255);
        content.setStyle("-fx-background-color: #414141;");
        Label title = new Label("PROCESSING");
        title.setStyle("-fx-text-fill: #f0c674; -fx-font-weight: bold;");
        content.getChildren().addAll(title, section("RESIZE"));
        widthField = new TextField("0");
        heightField = new TextField("0");
        widthField.setPrefColumnCount(5);
        heightField.setPrefColumnCount(5);
        widthField.setPromptText("auto");
        heightField.setPromptText("auto");
        widthField.setOnAction(e -> scheduleProcess());
        heightField.setOnAction(e -> scheduleProcess());
        widthField.focusedProperty().addListener((o, wasFocused, focused) -> {
            if (!focused) scheduleProcess();
        });
        heightField.focusedProperty().addListener((o, wasFocused, focused) -> {
            if (!focused) scheduleProcess();
        });
        content.getChildren().add(new HBox(5, new Label("W"), widthField, new Label("H"), heightField));

        content.getChildren().add(section("PALETTE"));
        quantizer = new ComboBox<>();
        quantizer.getItems().setAll(QuantizationMethod.values());
        quantizer.setValue(QuantizationMethod.MEDIAN_CUT);
        quantizer.setMaxWidth(Double.MAX_VALUE);
        colorCount = slider(content, "Colors", 2, 256, 16, 1, 0, true);
        lockPalette = new CheckBox("Lock palette");
        lockPalette.setTextFill(Color.WHITE);
        lockPalette.selectedProperty().addListener((o, a, b) -> scheduleProcess());
        seed = new Spinner<>(0, Integer.MAX_VALUE, 1);
        seed.setEditable(true);
        content.getChildren().addAll(quantizer, new HBox(6, new Label("Seed"), seed), lockPalette);
        quantizer.valueProperty().addListener((o, a, b) -> scheduleProcess());
        seed.valueProperty().addListener((o, a, b) -> scheduleProcess());

        content.getChildren().add(section("DITHER"));
        dither = new ComboBox<>();
        dither.getItems().setAll(DitherMethod.values());
        dither.setValue(DitherMethod.NONE);
        dither.setMaxWidth(Double.MAX_VALUE);
        strength = slider(content, "Strength", 0, 2, 1, 0.05, 2, false);
        serpentine = new CheckBox("Serpentine scan");
        serpentine.setTextFill(Color.WHITE);
        serpentine.selectedProperty().addListener((o, a, b) -> scheduleProcess());
        content.getChildren().addAll(dither, serpentine);
        dither.valueProperty().addListener((o, a, b) -> scheduleProcess());

        content.getChildren().add(section("COLOR"));
        brightness = slider(content, "Brightness", -100, 100, 0, 1, 0, false);
        contrast = slider(content, "Contrast", -0.9, 2, 0, 0.05, 2, false);
        saturation = slider(content, "Saturation", 0, 2, 1, 0.05, 2, false);
        hue = slider(content, "Hue", -180, 180, 0, 1, 0, false);
        gamma = slider(content, "Gamma", 0.1, 3, 1, 0.05, 2, false);
        tint = new ColorPicker(Color.WHITE);
        tint.setPrefWidth(110);
        tint.setOnAction(e -> scheduleProcess());
        invert = new CheckBox("Invert");
        grayscale = new CheckBox("Grayscale");
        gradient = new CheckBox("Gradient map");
        for (CheckBox check : List.of(invert, grayscale, gradient)) {
            check.setTextFill(Color.WHITE);
            check.selectedProperty().addListener((o, a, b) -> scheduleProcess());
        }
        shadow = new ColorPicker(Color.BLACK);
        highlight = new ColorPicker(Color.WHITE);
        shadow.setPrefWidth(85);
        highlight.setPrefWidth(85);
        shadow.setOnAction(e -> scheduleProcess());
        highlight.setOnAction(e -> scheduleProcess());
        content.getChildren().addAll(new HBox(6, new Label("Tint"), tint), invert, grayscale, gradient,
                new HBox(5, shadow, highlight));
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setPrefWidth(280);
        scroll.setMinWidth(255);
        scroll.setStyle("-fx-background: #414141; -fx-background-color: #414141;");
        VBox wrapper = new VBox(scroll);
        wrapper.setMinWidth(255);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        return wrapper;
    }

    private VBox createPaletteBar() {
        Label title = new Label("PALETTE");
        title.setTextFill(Color.web("#f0c674"));
        paletteView = new VBox(4, title);
        ScrollPane scroll = new ScrollPane(paletteView);
        scroll.setFitToHeight(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefHeight(102);
        scroll.setStyle("-fx-background: #393939; -fx-background-color: #393939;");
        paletteView.setPadding(new Insets(7));
        paletteView.setStyle("-fx-background-color: #393939;");
        return new VBox(scroll);
    }

    private Slider slider(VBox parent, String label, double min, double max, double value,
                          double step, int digits, boolean integer) {
        Label valueLabel = new Label();
        valueLabel.setTextFill(Color.LIGHTGRAY);
        Slider slider = new Slider(min, max, value);
        slider.setBlockIncrement(step);
        slider.setMajorTickUnit(step);
        slider.setSnapToTicks(integer);
        slider.valueProperty().addListener((o, oldValue, newValue) -> {
            double shown = integer ? Math.round(newValue.doubleValue()) : newValue.doubleValue();
            valueLabel.setText(integer ? Integer.toString((int) shown) : String.format("%." + digits + "f", shown));
            scheduleProcess();
        });
        valueLabel.setText(integer ? Integer.toString((int) value) : String.format("%." + digits + "f", value));
        HBox row = new HBox(5, new Label(label), slider, valueLabel);
        HBox.setHgrow(slider, Priority.ALWAYS);
        parent.getChildren().add(row);
        if (label.equals("Colors")) colorCount = slider;
        if (label.equals("Strength")) strength = slider;
        return slider;
    }

    private Label section(String name) {
        Label label = new Label("— " + name + " —");
        label.setTextFill(Color.web("#f0c674"));
        label.setPadding(new Insets(5, 0, 1, 0));
        return label;
    }

    private Button button(String text, Runnable action) {
        Button button = new Button(text);
        button.setOnAction(event -> action.run());
        button.setStyle("-fx-background-color: #626262; -fx-text-fill: white; -fx-background-radius: 2;");
        return button;
    }

    private void chooseImage(Stage stage) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Open image");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg", "*.bmp", "*.gif"));
        File file = chooser.showOpenDialog(stage);
        if (file != null) loadImage(file.toPath());
    }

    private void dropImage(DragEvent event) {
        Dragboard board = event.getDragboard();
        boolean accepted = false;
        if (board.hasFiles() && !board.getFiles().isEmpty()) {
            loadImage(board.getFiles().getFirst().toPath());
            accepted = true;
        }
        event.setDropCompleted(accepted);
        event.consume();
    }

    private void loadImage(Path path) {
        long id = loadId.incrementAndGet();
        processingId.incrementAndGet();
        if (latestTask != null) latestTask.cancel(true);
        setStatus("Loading " + path.getFileName() + "…");
        worker.submit(() -> {
            try {
                BufferedImage loaded = ImageIO.read(path.toFile());
                if (loaded == null) throw new IOException("Unsupported or unreadable image format");
                Platform.runLater(() -> {
                    if (id != loadId.get()) return;
                    original = loaded;
                    widthField.setText("0");
                    heightField.setText("0");
                    viewState.fit(original.getWidth(), original.getHeight(), sourcePreview.getWidth(), sourcePreview.getHeight());
                    sourcePreview.setImage(toFxImage(original));
                    scheduleProcess();
                    setStatus("Loaded %s · %d × %d".formatted(path.getFileName(), original.getWidth(), original.getHeight()));
                });
            } catch (IOException ex) {
                Platform.runLater(() -> {
                    if (id == loadId.get()) showError("Could not open image", ex);
                });
            }
        });
    }

    private void scheduleProcess() {
        if (original == null) return;
        processingId.incrementAndGet();
        if (latestTask != null) {
            latestTask.cancel(true);
            latestTask = null;
        }
        debounce.setOnFinished(event -> processNow());
        debounce.playFromStart();
    }

    private void processNow() {
        if (original == null) return;
        long id = processingId.incrementAndGet();
        if (latestTask != null) latestTask.cancel(true);
        BufferedImage source = original;
        ProcessingConfig config;
        try {
            config = currentConfig();
        } catch (RuntimeException ex) {
            setStatus("Invalid setting: " + ex.getMessage());
            return;
        }
        boolean globallyLocked = lockPalette.isSelected() || quantizer.getValue() == QuantizationMethod.CUSTOM;
        List<java.awt.Color> fixed = globallyLocked ? palette.stream().map(entry -> entry.color).toList() : null;
        List<java.awt.Color> fixedColors = fixed == null ? palette.stream().filter(entry -> entry.locked)
                .map(entry -> entry.color).toList() : List.of();
        setStatus("Processing…");
        latestTask = worker.submit(() -> {
            try {
                ProcessingResult result = processor.process(source, config, fixed, fixedColors);
                Platform.runLater(() -> {
                    if (id != processingId.get()) return;
                    processed = result.image();
                    if (!globallyLocked) {
                        List<PaletteEntry> merged = new ArrayList<>();
                        for (PaletteEntry entry : palette) if (entry.locked && merged.size() < config.colorCount()) merged.add(entry.copy());
                        for (java.awt.Color color : result.palette()) {
                            if (merged.size() >= config.colorCount()) break;
                            if (merged.stream().noneMatch(entry -> entry.color.equals(color))) merged.add(new PaletteEntry(color, false));
                        }
                        palette.clear();
                        palette.addAll(merged);
                    } else if (palette.isEmpty()) {
                        result.palette().forEach(color -> palette.add(new PaletteEntry(color, false)));
                    }
                    outputPreview.setImage(toFxImage(processed));
                    renderPalette();
                    setStatus("Done · %d × %d · %d colors".formatted(processed.getWidth(), processed.getHeight(), result.uniqueColors()));
                });
            } catch (RuntimeException ex) {
                if (!Thread.currentThread().isInterrupted()) Platform.runLater(() -> {
                    if (id == processingId.get()) showError("Processing failed", ex);
                });
            }
        });
    }

    private ProcessingConfig currentConfig() {
        int width = parseDimension(widthField.getText());
        int height = parseDimension(heightField.getText());
        return new ProcessingConfig(width, height, (int) Math.round(colorCount.getValue()), quantizer.getValue(),
                dither.getValue(), strength.getValue(), serpentine.isSelected(), seed.getValue(),
                brightness.getValue(), contrast.getValue(), saturation.getValue(), hue.getValue(), gamma.getValue(),
                toAwt(tint.getValue()), invert.isSelected(), grayscale.isSelected(), gradient.isSelected(),
                toAwt(shadow.getValue()), toAwt(highlight.getValue()));
    }

    private int parseDimension(String value) {
        if (value == null || value.isBlank()) return 0;
        int dimension = Integer.parseInt(value.trim());
        if (dimension < 0) throw new IllegalArgumentException("dimensions must be zero or greater");
        return dimension;
    }

    private void renderPalette() {
        paletteView.getChildren().clear();
        Label title = new Label("PALETTE");
        title.setTextFill(Color.web("#f0c674"));
        FlowPane swatches = new FlowPane(7, 5);
        for (int i = 0; i < palette.size(); i++) {
            PaletteEntry entry = palette.get(i);
            ColorPicker picker = new ColorPicker(toFx(entry.color));
            picker.setPrefWidth(88);
            picker.setOnAction(event -> {
                entry.color = toAwt(picker.getValue());
                lockPalette.setSelected(true);
                renderPalette();
                scheduleProcess();
            });
            CheckBox locked = new CheckBox("L");
            locked.setSelected(entry.locked);
            locked.setTextFill(Color.LIGHTGRAY);
            locked.setTooltip(new javafx.scene.control.Tooltip("Keep this color when regenerating the palette"));
            locked.selectedProperty().addListener((o, before, after) -> {
                entry.locked = after;
                scheduleProcess();
            });
            Button remove = button("×", () -> {
                palette.remove(entry);
                if (palette.isEmpty()) lockPalette.setSelected(false);
                renderPalette();
                scheduleProcess();
            });
            HBox swatch = new HBox(3, new Label("%02d".formatted(i + 1)), picker, locked, remove);
            swatch.setAlignment(Pos.CENTER_LEFT);
            swatches.getChildren().add(swatch);
        }
        Button add = button("+ ADD COLOR", this::addPaletteColor);
        paletteView.getChildren().addAll(title, swatches, add);
    }

    private void addPaletteColor() {
        Dialog<Color> dialog = new Dialog<>();
        dialog.setTitle("Add palette color");
        ColorPicker picker = new ColorPicker(Color.WHITE);
        dialog.getDialogPane().setContent(picker);
        dialog.getDialogPane().getButtonTypes().addAll(javafx.scene.control.ButtonType.OK, javafx.scene.control.ButtonType.CANCEL);
        dialog.setResultConverter(button -> button == javafx.scene.control.ButtonType.OK ? picker.getValue() : null);
        dialog.showAndWait().ifPresent(color -> {
            if (palette.size() >= 256) {
                showMessage("Palette limit", "A palette can contain at most 256 colors.");
                return;
            }
            palette.add(new PaletteEntry(toAwt(color), true));
            lockPalette.setSelected(true);
            renderPalette();
            scheduleProcess();
        });
    }

    private void exportImage(Stage stage, boolean indexed) {
        if (processed == null) {
            showMessage("No output", "Load an image before exporting.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(indexed ? "Export indexed PNG" : "Export PNG");
        chooser.setInitialFileName("pixel-lab-output.png");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG image", "*.png"));
        File file = chooser.showSaveDialog(stage);
        if (file == null) return;
        try {
            if (indexed) ImageExporter.writeIndexedPng(processed, palette.stream().map(entry -> entry.color).toList(), file.toPath());
            else ImageExporter.writePng(processed, file.toPath());
            setStatus("Exported " + file.getName());
        } catch (IOException ex) {
            showError("Export failed", ex);
        }
    }

    private void exportPalette(Stage stage, boolean png) {
        if (palette.isEmpty()) {
            showMessage("No palette", "Load an image to generate a palette.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(png ? "Export palette strip" : "Export GPL palette");
        chooser.setInitialFileName(png ? "pixel-lab-palette.png" : "pixel-lab-palette.gpl");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(png ? "PNG image" : "GIMP palette", png ? "*.png" : "*.gpl"));
        File file = chooser.showSaveDialog(stage);
        if (file == null) return;
        try {
            List<java.awt.Color> colors = palette.stream().map(entry -> entry.color).toList();
            if (png) ImageExporter.writePaletteStrip(colors, file.toPath());
            else ImageExporter.writeGpl(colors, file.toPath());
            setStatus("Exported " + file.getName());
        } catch (IOException ex) {
            showError("Palette export failed", ex);
        }
    }

    private void importPalette(Stage stage) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Load GPL palette");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("GIMP palette", "*.gpl"));
        File file = chooser.showOpenDialog(stage);
        if (file == null) return;
        try {
            List<java.awt.Color> loaded = ImageExporter.readGpl(file.toPath());
            palette.clear();
            loaded.forEach(color -> palette.add(new PaletteEntry(color, true)));
            lockPalette.setSelected(true);
            quantizer.setValue(QuantizationMethod.CUSTOM);
            renderPalette();
            scheduleProcess();
            setStatus("Loaded %d palette colors".formatted(palette.size()));
        } catch (IOException ex) {
            showError("Could not load palette", ex);
        }
    }

    private void copyImage() {
        if (processed == null) {
            showMessage("No output", "Load an image before copying.");
            return;
        }
        ClipboardContent content = new ClipboardContent();
        content.putImage(toFxImage(processed));
        Clipboard.getSystemClipboard().setContent(content);
        setStatus("Copied processed image to clipboard");
    }

    private WritableImage toFxImage(BufferedImage image) {
        WritableImage result = new WritableImage(image.getWidth(), image.getHeight());
        PixelWriter writer = result.getPixelWriter();
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) writer.setArgb(x, y, image.getRGB(x, y));
        }
        return result;
    }

    private java.awt.Color toAwt(Color color) {
        return new java.awt.Color((float) color.getRed(), (float) color.getGreen(), (float) color.getBlue(), (float) color.getOpacity());
    }

    private Color toFx(java.awt.Color color) {
        return Color.rgb(color.getRed(), color.getGreen(), color.getBlue(), color.getAlpha() / 255.0);
    }

    private void showError(String title, Exception error) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setHeaderText(error.getMessage());
        alert.setContentText(error.toString());
        alert.show();
        setStatus(title + ": " + error.getMessage());
    }

    private void showMessage(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, javafx.scene.control.ButtonType.OK);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.show();
    }

    private void setStatus(String text) {
        if (status != null) status.setText(text);
    }

    @Override
    public void stop() {
        debounce.stop();
        worker.shutdownNow();
    }

    private static final class PaletteEntry {
        private java.awt.Color color;
        private boolean locked;
        private PaletteEntry(java.awt.Color color, boolean locked) {
            this.color = color;
            this.locked = locked;
        }
        private PaletteEntry copy() {
            return new PaletteEntry(color, locked);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
