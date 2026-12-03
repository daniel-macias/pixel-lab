package com.pixellab.ui;

import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;

import java.util.ArrayList;
import java.util.List;

public final class PreviewPane extends StackPane {
    public static final class ViewState {
        private double zoom = 1;
        private double panX;
        private double panY;
        private final List<Runnable> listeners = new ArrayList<>();

        private void addListener(Runnable listener) {
            listeners.add(listener);
        }

        private void changed() {
            listeners.forEach(Runnable::run);
        }

        public void reset() {
            zoom = 1;
            panX = 0;
            panY = 0;
            changed();
        }

        public void fit(double imageWidth, double imageHeight, double viewportWidth, double viewportHeight) {
            double availableWidth = viewportWidth > 0 ? viewportWidth * 0.9 : 512;
            double availableHeight = viewportHeight > 0 ? viewportHeight * 0.9 : 512;
            zoom = Math.max(0.01, Math.min(32, Math.min(availableWidth / imageWidth, availableHeight / imageHeight)));
            panX = 0;
            panY = 0;
            changed();
        }
    }

    private final Canvas canvas = new Canvas();
    private final ViewState viewState;
    private Image image;

    public PreviewPane(String title, ViewState viewState) {
        this.viewState = viewState;
        viewState.addListener(this::draw);
        setMinSize(180, 160);
        setStyle("-fx-background-color: #242424; -fx-border-color: #535353;");
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());
        canvas.widthProperty().addListener((o, oldValue, newValue) -> draw());
        canvas.heightProperty().addListener((o, oldValue, newValue) -> draw());
        getChildren().add(canvas);
        setOnScroll(event -> {
            double factor = event.getDeltaY() > 0 ? 1.15 : 1 / 1.15;
            viewState.zoom = Math.max(0.01, Math.min(32, viewState.zoom * factor));
            viewState.changed();
            event.consume();
        });
        setOnMousePressed(event -> {
            if (event.getButton() == MouseButton.PRIMARY) {
                canvas.getProperties().put("dragX", event.getX());
                canvas.getProperties().put("dragY", event.getY());
            }
        });
        setOnMouseDragged(event -> {
            if (!canvas.getProperties().containsKey("dragX")) return;
            double oldX = (double) canvas.getProperties().get("dragX");
            double oldY = (double) canvas.getProperties().get("dragY");
            viewState.panX += event.getX() - oldX;
            viewState.panY += event.getY() - oldY;
            canvas.getProperties().put("dragX", event.getX());
            canvas.getProperties().put("dragY", event.getY());
            viewState.changed();
        });
        setOnMouseReleased(event -> {
            canvas.getProperties().remove("dragX");
            canvas.getProperties().remove("dragY");
        });
        draw();
    }

    public void setImage(Image image) {
        this.image = image;
        draw();
    }

    public void refresh() {
        draw();
    }

    private void draw() {
        double width = canvas.getWidth(), height = canvas.getHeight();
        if (width <= 0 || height <= 0) return;
        GraphicsContext graphics = canvas.getGraphicsContext2D();
        graphics.setFill(Color.rgb(38, 38, 38));
        graphics.fillRect(0, 0, width, height);
        int tile = 12;
        graphics.setFill(Color.rgb(49, 49, 49));
        for (int y = 0; y < height; y += tile) {
            for (int x = 0; x < width; x += tile) {
                if (((x / tile) + (y / tile)) % 2 == 0) graphics.fillRect(x, y, tile, tile);
            }
        }
        if (image == null) {
            graphics.setFill(Color.rgb(168, 168, 168));
            graphics.fillText("Drop an image here or open a file", 16, 24);
            return;
        }
        double drawWidth = image.getWidth() * viewState.zoom;
        double drawHeight = image.getHeight() * viewState.zoom;
        double x = (width - drawWidth) / 2 + viewState.panX;
        double y = (height - drawHeight) / 2 + viewState.panY;
        graphics.setImageSmoothing(false);
        graphics.drawImage(image, x, y, drawWidth, drawHeight);
    }
}
