package io.orrery.ui;

import io.orrery.db.SqliteDatabase;
import io.orrery.service.LibraryService;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class OrreryApp extends Application {
    private ExecutorService databaseWorker;
    private LibraryService service;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void init() throws Exception {
        Path home = Path.of(System.getProperty("orrery.home",
                Path.of(System.getProperty("user.home"), ".orrery").toString())).toAbsolutePath();
        SqliteDatabase database = new SqliteDatabase(home.resolve("orrery.db"));
        database.initialize();
        service = new LibraryService(database);
        if (Boolean.getBoolean("orrery.demo")) {
            service.seedDemoData();
        }
        databaseWorker = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "orrery-database");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public void start(Stage stage) {
        AppShell shell = new AppShell(stage, service, databaseWorker);
        Scene scene = new Scene(shell, 1280, 800);
        var stylesheet = getClass().getResource("/io/orrery/ui/orrery.css");
        if (stylesheet == null) {
            throw new IllegalStateException("Application stylesheet is missing");
        }
        scene.getStylesheets().add(stylesheet.toExternalForm());
        stage.setTitle("ORRERY — Library Observatory");
        stage.setMinWidth(900);
        stage.setMinHeight(620);
        stage.setScene(scene);
        var icon = getClass().getResource("/io/orrery/ui/orrery-logo.jpg");
        if (icon != null) {
            stage.getIcons().add(new Image(icon.toExternalForm()));
        }
        if (System.getProperty("orrery.screenshot.path") != null) {
            stage.setWidth(Double.parseDouble(System.getProperty("orrery.screenshot.width", "1440")));
            stage.setHeight(Double.parseDouble(System.getProperty("orrery.screenshot.height", "900")));
        }
        stage.show();
        shell.initialize();
        captureIfRequested(stage);
    }

    @Override
    public void stop() {
        if (databaseWorker != null) {
            databaseWorker.shutdown();
        }
        Platform.exit();
    }

    private void captureIfRequested(Stage stage) {
        String destination = System.getProperty("orrery.screenshot.path");
        if (destination == null || destination.isBlank()) {
            return;
        }
        PauseTransition delay = new PauseTransition(Duration.seconds(3));
        delay.setOnFinished(ignored -> {
            try {
                WritableImage snapshot = stage.getScene().snapshot(null);
                PixelReader pixels = snapshot.getPixelReader();
                BufferedImage image = new BufferedImage((int) snapshot.getWidth(),
                        (int) snapshot.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < image.getHeight(); y++) {
                    for (int x = 0; x < image.getWidth(); x++) {
                        image.setRGB(x, y, pixels.getArgb(x, y));
                    }
                }
                Path output = Path.of(destination).toAbsolutePath();
                Files.createDirectories(output.getParent());
                if (!ImageIO.write(image, "png", output.toFile())) {
                    throw new IOException("PNG screenshot writer is unavailable");
                }
                if (Boolean.getBoolean("orrery.screenshot.exit")) {
                    Platform.exit();
                }
            } catch (IOException exception) {
                exception.printStackTrace(System.err);
                Platform.exit();
            }
        });
        delay.play();
    }
}
