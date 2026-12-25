package io.orrery.ui;

import io.orrery.domain.Book;
import io.orrery.domain.BookDraft;
import io.orrery.domain.DashboardStats;
import io.orrery.domain.Loan;
import io.orrery.domain.Member;
import io.orrery.domain.MemberDraft;
import io.orrery.service.CsvExporter;
import io.orrery.service.LibraryService;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.print.PrinterJob;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.io.File;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.function.Consumer;
import java.util.function.Function;

public final class AppShell extends BorderPane {
    private static final String[] NAV_ITEMS = {
            "Observatory", "Catalogue", "Students", "Circulation", "Reports", "System"
    };
    private final Stage stage;
    private final LibraryService service;
    private final ExecutorService worker;
    private final VBox sidebar = new VBox(8);
    private final VBox navigation = new VBox(4);
    private final StackPane content = new StackPane();
    private final Label pageTitle = new Label();
    private final Label statusText = new Label("LOCAL DATABASE READY");
    private final Button collapseButton = new Button("‹");
    private String currentPage = "Observatory";
    private boolean sidebarCollapsed;
    private String appearance = "dark";
    private String accent = "crimson";
    private String deferredSearch = "";

    public AppShell(Stage stage, LibraryService service, ExecutorService worker) {
        this.stage = stage;
        this.service = service;
        this.worker = worker;
        getStyleClass().add("orrery-root");
        setLeft(buildSidebar());
        setTop(buildTopbar());
        content.setPadding(new Insets(24));
        setCenter(content);
        Label statusDot = new Label("●");
        statusDot.setStyle("-fx-text-fill: #74D8BD;");
        statusText.getStyleClass().add("status-ok");
        HBox status = new HBox(8, statusDot, statusText, spacer(),
                new Label("OFFLINE • LOCAL SQLITE"));
        status.getChildren().getLast().getStyleClass().add("subtle");
        status.setAlignment(Pos.CENTER_LEFT);
        status.getStyleClass().add("status-bar");
        status.setMinHeight(32);
        status.setPrefHeight(32);
        status.setMaxHeight(32);
        setBottom(status);
    }

    public void initialize() {
        var scene = getScene();
        if (scene != null) {
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.K, KeyCombination.SHORTCUT_DOWN),
                    this::openCommandPalette);
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.N, KeyCombination.SHORTCUT_DOWN),
                    () -> {
                        if ("Catalogue".equals(currentPage)) {
                            openBookDialog(null, this::refreshCurrentPage);
                        } else if ("Students".equals(currentPage)) {
                            openMemberDialog(null, this::refreshCurrentPage);
                        } else {
                            showPage("Circulation");
                        }
                    });
            scene.getAccelerators().put(new KeyCodeCombination(KeyCode.ESCAPE), this::collapseSidebar);
        }
        runTask(service::settings, values -> {
            appearance = values.getOrDefault("theme", "dark");
            accent = values.getOrDefault("accent", "crimson");
            applyTheme();
        });
        String initialPage = System.getProperty("orrery.screenshot.page", "Observatory");
        showPage(List.of(NAV_ITEMS).contains(initialPage) ? initialPage : "Observatory");
    }

    private VBox buildSidebar() {
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPadding(new Insets(20, 12, 14, 12));
        sidebar.setPrefWidth(248);
        sidebar.setMinWidth(66);
        sidebar.setMaxWidth(248);
        HBox brand = new HBox(11);
        brand.setAlignment(Pos.CENTER_LEFT);
        StackPane mark = new StackPane();
        mark.getStyleClass().add("brand-mark");
        mark.setMinSize(44, 44);
        mark.setMaxSize(44, 44);
        var logoResource = getClass().getResource("/io/orrery/ui/orrery-logo.jpg");
        if (logoResource == null) {
            throw new IllegalStateException("ORRERY logo resource is missing");
        }
        ImageView logo = new ImageView(new Image(logoResource.toExternalForm(), 44, 44, true, true));
        logo.setSmooth(true);
        logo.setAccessibleText("ORRERY library logo");
        mark.getChildren().add(logo);
        VBox brandText = new VBox(2, label("ORRERY", "brand-name"), label("LIBRARY SYSTEM", "brand-caption"));
        brand.getChildren().addAll(mark, brandText);
        Label navLabel = label("WORKSPACE", "nav-caption");
        navLabel.setPadding(new Insets(22, 10, 4, 10));
        for (String item : NAV_ITEMS) {
            Button button = new Button();
            button.setGraphic(new NavGlyph(item));
            button.setText(item);
            button.setMaxWidth(Double.MAX_VALUE);
            button.setAlignment(Pos.CENTER_LEFT);
            button.setUserData(item);
            button.setAccessibleText(item);
            button.getStyleClass().add("nav-button");
            button.setOnAction(event -> showPage(item));
            navigation.getChildren().add(button);
        }
        Region grow = new Region();
        VBox.setVgrow(grow, Priority.ALWAYS);
        collapseButton.getStyleClass().add("nav-button");
        collapseButton.setMaxWidth(Double.MAX_VALUE);
        collapseButton.setOnAction(event -> collapseSidebar());
        VBox footer = new VBox(5,
                label("OBSERVATORY NODE", "nav-caption"),
                label("LOCAL • SINGLE DEVICE", "subtle"));
        footer.setPadding(new Insets(8, 10, 10, 10));
        sidebar.getChildren().addAll(brand, navLabel, navigation, grow, new Separator(), footer, collapseButton);
        return sidebar;
    }

    private Node buildTopbar() {
        HBox topbar = new HBox(16);
        topbar.setAlignment(Pos.CENTER_LEFT);
        topbar.setPadding(new Insets(8, 24, 8, 24));
        topbar.setMinHeight(64);
        topbar.setPrefHeight(64);
        topbar.setMaxHeight(64);
        topbar.getStyleClass().add("topbar");
        VBox titleBox = new VBox(3);
        pageTitle.getStyleClass().add("page-title");
        titleBox.getChildren().addAll(pageTitle, label("ORRERY / LOCAL COLLECTION", "subtle"));
        Button command = new Button("⌕   Search  ·  Ctrl K");
        command.setOnAction(event -> openCommandPalette());
        HBox.setHgrow(titleBox, Priority.ALWAYS);
        topbar.getChildren().addAll(titleBox, command, label(
                LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, dd MMM", Locale.ENGLISH)).toUpperCase(Locale.ROOT),
                "muted"));
        return topbar;
    }

    private void showPage(String page) {
        currentPage = page;
        pageTitle.setText(page);
        for (Node node : navigation.getChildren()) {
            if (node instanceof Button button) {
                button.getStyleClass().remove("nav-active");
                if (page.equals(button.getUserData())) {
                    button.getStyleClass().add("nav-active");
                }
            }
        }
        content.getChildren().setAll(label("Connecting to local library…", "muted"));
        switch (page) {
            case "Observatory" -> buildDashboard();
            case "Catalogue" -> buildCatalogue(deferredSearch);
            case "Students" -> buildMembers(deferredSearch);
            case "Circulation" -> buildCirculation(deferredSearch);
            case "Reports" -> buildReports();
            case "System" -> buildSystem();
            default -> showPage("Observatory");
        }
        deferredSearch = "";
    }

    private void refreshCurrentPage() {
        showPage(currentPage);
    }

    private void buildDashboard() {
        runTask(service::dashboard, stats -> {
            VBox page = new VBox(18);
            page.getChildren().add(new HBox(8, label("COLLECTION STATUS", "nav-caption"),
                    label("·", "subtle"), label(LocalDate.now().format(DateTimeFormatter.ofPattern("dd MMM yyyy")), "muted")));
            FlowPane metrics = new FlowPane(12, 12,
                    metric("TITLES", Integer.toString(stats.titles()), "Distinct catalogue records"),
                    metric("AVAILABLE COPIES", stats.availableCopies() + " / " + stats.totalCopies(), "Ready to circulate"),
                    metric("ACTIVE BORROWERS", Integer.toString(stats.activeBorrowers()), "Members with open loans"),
                    metric("OVERDUE LOANS", Integer.toString(stats.overdueLoans()), "Require return follow-up"),
                    metric("OUTSTANDING FINES", money(stats.outstandingFinePaise()), "Accrued + unpaid"));
            HBox analytics = new HBox(14);
            VBox trendPanel = panel("Circulation signal", "Issues and returns over the last 14 days");
            Node chart = stats.activityTrend().stream().allMatch(day -> day.issues() == 0 && day.returns() == 0)
                    ? label("No circulation recorded in the last 14 days", "muted")
                    : activityChart(stats.activityTrend());
            VBox.setVgrow(chart, Priority.ALWAYS);
            trendPanel.getChildren().add(chart);
            VBox popularPanel = panel("Most borrowed", "Ranked from recorded circulation");
            TableView<DashboardStats.PopularBook> popular = new TableView<>();
            configureTable(popular);
            popular.setPlaceholder(label("No circulation history yet", "muted"));
            popular.getColumns().add(column("TITLE", DashboardStats.PopularBook::title, 190));
            popular.getColumns().add(column("AUTHOR", DashboardStats.PopularBook::author, 130));
            popular.getColumns().add(column("LOANS", book -> Integer.toString(book.borrowCount()), 64));
            popular.getItems().setAll(stats.popularBooks());
            popular.setPrefHeight(180);
            popular.setMaxHeight(220);
            VBox.setVgrow(popular, Priority.ALWAYS);
            popularPanel.getChildren().add(popular);
            HBox.setHgrow(trendPanel, Priority.ALWAYS);
            analytics.getChildren().addAll(trendPanel, popularPanel);
            VBox activity = panel("Latest circulation", "The most recent issues and returns");
            TableView<Loan> table = new TableView<>();
            configureTable(table);
            table.setPlaceholder(label("No circulation recorded", "muted"));
            table.getColumns().add(column("STUDENT", Loan::memberName, 165));
            table.getColumns().add(column("CLASS", Loan::memberClass, 85));
            table.getColumns().add(column("SECTION", Loan::memberSection, 80));
            table.getColumns().add(column("TITLE", Loan::bookTitle, 220));
            table.getColumns().add(column("ISSUED", loan -> loan.issuedOn().toString(), 115));
            table.getColumns().add(column("DUE", loan -> loan.dueOn().toString(), 115));
            table.getColumns().add(column("STATE", loan -> loan.active()
                    ? loan.overdue(service.today()) ? "OVERDUE" : "ON LOAN" : "RETURNED", 100));
            table.getItems().setAll(stats.recentActivity());
            table.setPrefHeight(190);
            table.setMinHeight(150);
            activity.getChildren().add(table);
            page.getChildren().addAll(metrics, analytics, activity);
            content.getChildren().setAll(pageScroll(page));
        });
    }

    private Node activityChart(List<DashboardStats.DailyActivity> values) {
        CategoryAxis xAxis = new CategoryAxis();
        xAxis.setLabel("");
        NumberAxis yAxis = new NumberAxis();
        yAxis.setLabel("Copies");
        yAxis.setForceZeroInRange(true);
        LineChart<String, Number> chart = new LineChart<>(xAxis, yAxis);
        chart.setLegendVisible(true);
        chart.setAnimated(true);
        chart.setCreateSymbols(false);
        chart.setMinHeight(160);
        chart.setPrefHeight(185);
        XYChart.Series<String, Number> issues = new XYChart.Series<>();
        issues.setName("Issues");
        XYChart.Series<String, Number> returns = new XYChart.Series<>();
        returns.setName("Returns");
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);
        for (DashboardStats.DailyActivity day : values) {
            String label = day.date().format(formatter);
            issues.getData().add(new XYChart.Data<>(label, day.issues()));
            returns.getData().add(new XYChart.Data<>(label, day.returns()));
        }
        chart.getData().add(issues);
        chart.getData().add(returns);
        return chart;
    }

    private void buildCatalogue(String initialQuery) {
        TextField search = new TextField(initialQuery);
        search.setPromptText("Search title, author, ISBN, shelf…");
        search.setPrefWidth(250);
        ComboBox<String> category = new ComboBox<>();
        category.setPromptText("All categories");
        category.getItems().add("All categories");
        category.getSelectionModel().selectFirst();
        ComboBox<String> sort = new ComboBox<>(FXCollections.observableArrayList(
                "Title", "Author", "Category", "Availability"));
        sort.getSelectionModel().selectFirst();
        CheckBox archived = new CheckBox("Include archived");
        Button add = primaryButton("Add title");
        Button edit = new Button("Edit");
        Button archive = new Button("Archive");
        Button remove = dangerButton("Remove");
        FlowPane tools = new FlowPane(8, 8, search, category, sort, archived, edit, archive, remove, add);
        TableView<Book> table = new TableView<>();
        configureTable(table);
        table.setPlaceholder(label("No titles match this view", "muted"));
        table.getColumns().add(column("ISBN", Book::isbn, 130));
        table.getColumns().add(column("TITLE", Book::title, 230));
        table.getColumns().add(column("AUTHOR", Book::author, 165));
        table.getColumns().add(column("CATEGORY", Book::category, 115));
        table.getColumns().add(column("SHELF", Book::shelf, 90));
        table.getColumns().add(column("COPIES", book -> book.availableCopies() + " / " + book.totalCopies(), 90));
        table.getColumns().add(column("STATE", book -> book.archived() ? "ARCHIVED" : "ACTIVE", 86));
        VBox page = pageHeading("Catalogue", "A searchable register of titles, editions and copy locations", tools, table);
        Runnable refresh = () -> loadBooks(search, category, sort, archived, table);
        search.textProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        category.valueProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        sort.valueProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        archived.selectedProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        table.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, book) -> {
            edit.setDisable(book == null);
            archive.setDisable(book == null);
            remove.setDisable(book == null);
            if (book != null) {
                archive.setText(book.archived() ? "Restore" : "Archive");
            }
        });
        add.setOnAction(event -> openBookDialog(null, refresh));
        edit.setDisable(true);
        edit.setOnAction(event -> openBookDialog(table.getSelectionModel().getSelectedItem(), refresh));
        archive.setDisable(true);
        archive.setOnAction(event -> {
            Book selected = table.getSelectionModel().getSelectedItem();
            if (selected != null && confirm(selected.archived() ? "Restore title" : "Archive title",
                    selected.archived() ? "Restore this title to the active catalogue?" :
                            "Archive this title? Its circulation history will be preserved.")) {
                runWrite(() -> service.archiveBook(selected.id(), !selected.archived()), ignored -> refresh.run());
            }
        });
        remove.setDisable(true);
        remove.setOnAction(event -> {
            Book selected = table.getSelectionModel().getSelectedItem();
            if (selected != null && confirm("Permanently remove title",
                    "This action is irreversible. Titles with circulation history cannot be removed.")) {
                runWrite(() -> service.deleteBook(selected.id()), ignored -> refresh.run());
            }
        });
        runTask(service::categories, categories -> {
            String chosen = category.getValue();
            category.getItems().setAll("All categories");
            category.getItems().addAll(categories);
            category.getSelectionModel().select(categories.contains(chosen) ? chosen : "All categories");
            refresh.run();
        });
        refresh.run();
        content.getChildren().setAll(pageScroll(page));
    }

    private void loadBooks(TextField search, ComboBox<String> category, ComboBox<String> sort,
                           CheckBox archived, TableView<Book> table) {
        String query = search.getText();
        String filter = category.getValue() == null || category.getValue().equals("All categories")
                ? "" : category.getValue();
        String order = sort.getValue() == null ? "Title" : sort.getValue();
        runTask(() -> service.books(query, filter, archived.isSelected(), order), books ->
                table.getItems().setAll(books));
    }

    private void openBookDialog(Book selected, Runnable onSaved) {
        Dialog<BookDraft> dialog = new Dialog<>();
        dialog.setTitle(selected == null ? "Add catalogue title" : "Edit catalogue title");
        dialog.setHeaderText("Catalogue record");
        ButtonType save = new ButtonType(selected == null ? "Add title" : "Save changes", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        TextField isbn = input(selected == null ? "" : selected.isbn(), "ISBN-10 or ISBN-13");
        TextField title = input(selected == null ? "" : selected.title(), "Title");
        TextField author = input(selected == null ? "" : selected.author(), "Author");
        TextField publisher = input(selected == null ? "" : selected.publisher(), "Publisher");
        TextField category = input(selected == null ? "" : selected.category(), "Category");
        TextField shelf = input(selected == null ? "" : selected.shelf(), "Shelf location");
        TextField copies = input(selected == null ? "1" : Integer.toString(selected.totalCopies()), "Number of copies");
        TextField cover = input(selected == null ? "" : selected.coverPath(), "Local image path (optional)");
        Button browse = new Button("Browse…");
        browse.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Choose a local cover image");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "Image files", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.webp"));
            File file = chooser.showOpenDialog(stage);
            if (file != null) {
                cover.setText(file.toPath().toAbsolutePath().toString());
            }
        });
        GridPane form = formGrid();
        form.addRow(0, label("ISBN", "muted"), isbn);
        form.addRow(1, label("TITLE", "muted"), title);
        form.addRow(2, label("AUTHOR", "muted"), author);
        form.addRow(3, label("PUBLISHER", "muted"), publisher);
        form.addRow(4, label("CATEGORY", "muted"), category);
        form.addRow(5, label("SHELF", "muted"), shelf);
        form.addRow(6, label("COPIES", "muted"), copies);
        form.addRow(7, label("COVER", "muted"), new HBox(7, cover, browse));
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setPrefWidth(550);
        dialog.setResultConverter(button -> {
            if (button != save) {
                return null;
            }
            try {
                int count = Integer.parseInt(copies.getText().trim());
                return new BookDraft(selected == null ? 0 : selected.id(), isbn.getText(), title.getText(),
                        author.getText(), publisher.getText(), category.getText(), shelf.getText(),
                        count, cover.getText());
            } catch (NumberFormatException exception) {
                showError("Copy count must be a whole number.");
                return null;
            }
        });
        dialog.showAndWait().ifPresent(draft ->
                runWrite(() -> service.saveBook(draft), ignored -> {
                    notifySuccess(selected == null ? "Title added" : "Title updated");
                    onSaved.run();
                }));
    }

    private void buildMembers(String initialQuery) {
        TextField search = new TextField(initialQuery);
        search.setPromptText("Search student ID, name, class or section…");
        search.setPrefWidth(300);
        CheckBox inactive = new CheckBox("Include inactive");
        Button history = new Button("History");
        Button remove = dangerButton("Remove");
        Button archive = new Button("Archive");
        Button edit = new Button("Edit");
        Button add = primaryButton("Register student");
        FlowPane tools = new FlowPane(8, 8, search, inactive, history, edit, archive, remove, add);
        TableView<Member> table = new TableView<>();
        configureTable(table);
        table.setPlaceholder(label("No members match this view", "muted"));
        table.getColumns().add(column("STUDENT ID", Member::memberCode, 125));
        table.getColumns().add(column("STUDENT NAME", Member::fullName, 185));
        table.getColumns().add(column("CLASS", Member::className, 90));
        table.getColumns().add(column("SECTION", Member::section, 85));
        table.getColumns().add(column("EMAIL", Member::email, 165));
        table.getColumns().add(column("PHONE", Member::phone, 110));
        table.getColumns().add(column("ACTIVE LOANS", member -> Integer.toString(member.activeLoans()), 100));
        table.getColumns().add(column("STATUS", member -> member.active() ? "ACTIVE" : "INACTIVE", 86));
        VBox page = pageHeading("Students", "Student register, class placement and library activity", tools, table);
        Runnable refresh = () -> loadMembers(search, inactive, table);
        search.textProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        inactive.selectedProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        table.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, member) -> {
            history.setDisable(member == null);
            edit.setDisable(member == null);
            archive.setDisable(member == null);
            remove.setDisable(member == null);
            if (member != null) {
                archive.setText(member.active() ? "Archive" : "Restore");
            }
        });
        history.setDisable(true);
        history.setOnAction(event -> showMemberHistory(table.getSelectionModel().getSelectedItem()));
        edit.setDisable(true);
        edit.setOnAction(event -> openMemberDialog(table.getSelectionModel().getSelectedItem(), refresh));
        archive.setDisable(true);
        archive.setOnAction(event -> {
            Member member = table.getSelectionModel().getSelectedItem();
            if (member != null && confirm(member.active() ? "Archive member" : "Restore member",
                    member.active() ? "Archive this member? Borrowing history remains available." :
                            "Restore this member to active status?")) {
                runWrite(() -> service.setMemberActive(member.id(), !member.active()), ignored -> refresh.run());
            }
        });
        remove.setDisable(true);
        remove.setOnAction(event -> {
            Member member = table.getSelectionModel().getSelectedItem();
            if (member != null && confirm("Permanently remove member",
                    "This action is irreversible. Members with circulation history cannot be removed.")) {
                runWrite(() -> service.deleteMember(member.id()), ignored -> refresh.run());
            }
        });
        add.setOnAction(event -> openMemberDialog(null, refresh));
        refresh.run();
        content.getChildren().setAll(pageScroll(page));
    }

    private void loadMembers(TextField search, CheckBox inactive, TableView<Member> table) {
        runTask(() -> service.members(search.getText(), inactive.isSelected()), members ->
                table.getItems().setAll(members));
    }

    private void openMemberDialog(Member selected, Runnable onSaved) {
        Dialog<MemberDraft> dialog = new Dialog<>();
        dialog.setTitle(selected == null ? "Register student" : "Edit student");
        dialog.setHeaderText("Student profile · class and section are required");
        ButtonType save = new ButtonType(selected == null ? "Register" : "Save changes", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        TextField code = input(selected == null ? "" : selected.memberCode(), "Unique member ID");
        TextField name = input(selected == null ? "" : selected.fullName(), "Student full name");
        TextField className = input(selected == null ? "" : selected.className(), "e.g. Class 8, Nursery, XI");
        TextField section = input(selected == null ? "" : selected.section(), "e.g. A, B, Science");
        TextField email = input(selected == null ? "" : selected.email(), "Email address (optional)");
        TextField phone = input(selected == null ? "" : selected.phone(), "Phone (optional)");
        TextArea details = new TextArea(selected == null ? "" : selected.studentDetails());
        details.setPromptText("Student number, programme or department");
        details.setPrefRowCount(3);
        GridPane form = formGrid();
        form.addRow(0, label("MEMBER ID", "muted"), code);
        form.addRow(1, label("STUDENT NAME", "muted"), name);
        form.addRow(2, label("CLASS", "muted"), className);
        form.addRow(3, label("SECTION", "muted"), section);
        form.addRow(4, label("EMAIL", "muted"), email);
        form.addRow(5, label("PHONE", "muted"), phone);
        form.addRow(6, label("OTHER DETAILS", "muted"), details);
        dialog.getDialogPane().setContent(form);
        dialog.getDialogPane().setPrefWidth(520);
        dialog.setResultConverter(button -> button == save
                ? new MemberDraft(selected == null ? 0 : selected.id(), code.getText(), name.getText(),
                email.getText(), phone.getText(), details.getText(), className.getText(), section.getText()) : null);
        dialog.showAndWait().ifPresent(draft ->
                runWrite(() -> service.saveMember(draft), ignored -> {
                    notifySuccess(selected == null ? "Member registered" : "Member updated");
                    onSaved.run();
                }));
    }

    private void showMemberHistory(Member member) {
        if (member == null) {
            return;
        }
        runTask(() -> service.memberLoans(member.id()), loans -> {
            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle("Student borrowing history");
            dialog.setHeaderText(member.memberCode() + "  /  " + member.fullName()
                    + "  /  " + member.className() + " - " + member.section());
            dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            TableView<Loan> table = new TableView<>();
            configureTable(table);
            table.setPlaceholder(label("No borrowing history", "muted"));
            table.getColumns().add(column("TITLE", Loan::bookTitle, 190));
            table.getColumns().add(column("CLASS", Loan::memberClass, 85));
            table.getColumns().add(column("SECTION", Loan::memberSection, 85));
            table.getColumns().add(column("ISSUED", loan -> loan.issuedOn().toString(), 110));
            table.getColumns().add(column("DUE", loan -> loan.dueOn().toString(), 110));
            table.getColumns().add(column("RETURNED", loan -> loan.returnedOn() == null ? "—" : loan.returnedOn().toString(), 110));
            table.getColumns().add(column("FINE", loan -> money(loan.finePaise()), 85));
            table.getItems().setAll(loans);
            table.setPrefSize(650, 400);
            dialog.getDialogPane().setContent(table);
            dialog.showAndWait();
        });
    }

    private void buildCirculation(String initialQuery) {
        TextField search = new TextField(initialQuery);
        search.setPromptText("Search title, student, student ID, class or section…");
        search.setPrefWidth(270);
        ComboBox<String> filter = new ComboBox<>(FXCollections.observableArrayList(
                "All", "Active", "Overdue", "Returned"));
        filter.getSelectionModel().selectFirst();
        Button renew = new Button("Renew");
        Button returnBook = primaryButton("Return");
        Button pay = new Button("Settle fine");
        Button issue = primaryButton("Issue a book");
        FlowPane tools = new FlowPane(8, 8, search, filter, pay, renew, returnBook, issue);
        TableView<Loan> table = new TableView<>();
        configureTable(table);
        table.setPlaceholder(label("No circulation records match this view", "muted"));
        table.getColumns().add(column("LOAN", loan -> "#" + loan.id(), 74));
        table.getColumns().add(column("TITLE", Loan::bookTitle, 220));
        table.getColumns().add(column("STUDENT", Loan::memberName, 170));
        table.getColumns().add(column("CLASS", Loan::memberClass, 85));
        table.getColumns().add(column("SECTION", Loan::memberSection, 80));
        table.getColumns().add(column("ISSUED", loan -> loan.issuedOn().toString(), 105));
        table.getColumns().add(column("DUE", loan -> loan.dueOn().toString(), 105));
        table.getColumns().add(column("RETURNED", loan -> loan.returnedOn() == null ? "—" : loan.returnedOn().toString(), 105));
        table.getColumns().add(column("FINE", loan -> money(loan.active() ? loan.outstandingFinePaise() : loan.finePaise()), 82));
        table.getColumns().add(column("STATE", loan -> loan.active()
                ? loan.overdue(service.today()) ? "OVERDUE" : "ON LOAN" : "RETURNED", 100));
        VBox page = pageHeading("Circulation", "Issue, renew and return books with automatic due dates and fines", tools, table);
        HBox circulationSummary = new HBox(8);
        circulationSummary.setAlignment(Pos.CENTER_RIGHT);
        Label onLoanChip = circulationChip("0 On loan", "status-chip-brass");
        Label overdueChip = circulationChip("0 Overdue", "status-chip-alert");
        Label finesChip = circulationChip("₹0.00 Fines", "status-chip-neutral");
        circulationSummary.getChildren().addAll(onLoanChip, overdueChip, finesChip);
        page.getChildren().add(1, circulationSummary);
        runTask(() -> service.loans("All", ""), allLoans -> {
            LocalDate today = service.today();
            long overdueCount = allLoans.stream().filter(loan -> loan.overdue(today)).count();
            long activeCount = allLoans.stream().filter(Loan::active).count();
            long fineTotal = allLoans.stream().mapToLong(Loan::outstandingFinePaise).sum();
            onLoanChip.setText((activeCount - overdueCount) + " On loan");
            overdueChip.setText(overdueCount + " Overdue");
            finesChip.setText(money(fineTotal) + " Fines");
        });
        Runnable refresh = () -> loadLoans(search, filter, table);
        search.textProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        filter.valueProperty().addListener((observable, oldValue, newValue) -> refresh.run());
        table.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, loan) -> {
            boolean active = loan != null && loan.active();
            renew.setDisable(!active);
            returnBook.setDisable(!active);
            pay.setDisable(loan == null || loan.active() || loan.outstandingFinePaise() <= 0);
        });
        renew.setDisable(true);
        returnBook.setDisable(true);
        pay.setDisable(true);
        renew.setOnAction(event -> {
            Loan loan = table.getSelectionModel().getSelectedItem();
            if (loan != null) {
                runTask(() -> service.renewLoan(loan.id()), updated -> {
                    notifySuccess("Renewed through " + updated.dueOn());
                    refresh.run();
                });
            }
        });
        returnBook.setOnAction(event -> {
            Loan loan = table.getSelectionModel().getSelectedItem();
            if (loan != null && confirm("Return book", "Record the return of “" + loan.bookTitle() + "”?")) {
                runTask(() -> service.returnLoan(loan.id()), updated -> {
                    notifySuccess(updated.finePaise() == 0 ? "Book returned" :
                            "Book returned · fine " + money(updated.finePaise()));
                    refresh.run();
                });
            }
        });
        pay.setOnAction(event -> openFineDialog(table.getSelectionModel().getSelectedItem(), refresh));
        issue.setOnAction(event -> openIssueDialog(refresh));
        refresh.run();
        content.getChildren().setAll(pageScroll(page));
    }

    private void loadLoans(TextField search, ComboBox<String> filter, TableView<Loan> table) {
        String selection = filter.getValue() == null ? "All" : filter.getValue();
        runTask(() -> service.loans(selection, search.getText()), loans -> table.getItems().setAll(loans));
    }

    private void openIssueDialog(Runnable onIssued) {
        runTask(() -> new IssueOptions(
                service.books("", "", false, "Title").stream().filter(book -> book.availableCopies() > 0).toList(),
                service.members("", false).stream()
                        .filter(student -> !student.className().isBlank() && !student.section().isBlank()).toList()), options -> {
            if (options.books().isEmpty()) {
                showError("There are no available books to issue.");
                return;
            }
            if (options.members().isEmpty()) {
                showError("Register or update an active student with a class and section before issuing a book.");
                return;
            }
            Dialog<IssueSelection> dialog = new Dialog<>();
            dialog.setTitle("Issue a book");
            dialog.setHeaderText("Create a new circulation record");
            ButtonType issue = new ButtonType("Issue book", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(issue, ButtonType.CANCEL);
            ComboBox<Book> book = new ComboBox<>(FXCollections.observableArrayList(options.books()));
            book.setMaxWidth(Double.MAX_VALUE);
            book.setConverter(new StringConverter<>() {
                @Override public String toString(Book value) {
                    return value == null ? "" : value.title() + "  ·  " + value.author() + "  ·  " +
                            value.availableCopies() + " available";
                }
                @Override public Book fromString(String value) { return null; }
            });
            book.setCellFactory(list -> new ListCell<>() {
                @Override protected void updateItem(Book value, boolean empty) {
                    super.updateItem(value, empty);
                    setText(empty || value == null ? null : value.title() + "  ·  " + value.author() +
                            "  ·  " + value.availableCopies() + " available");
                }
            });
            book.getSelectionModel().selectFirst();
            ComboBox<Member> member = new ComboBox<>(FXCollections.observableArrayList(options.members()));
            member.setMaxWidth(Double.MAX_VALUE);
            member.setConverter(new StringConverter<>() {
                @Override public String toString(Member value) {
                    return value == null ? "" : value.memberCode() + "  ·  " + value.fullName()
                            + "  ·  " + value.className() + " / " + value.section();
                }
                @Override public Member fromString(String value) { return null; }
            });
            member.setCellFactory(list -> new ListCell<>() {
                @Override protected void updateItem(Member value, boolean empty) {
                    super.updateItem(value, empty);
                    setText(empty || value == null ? null : value.memberCode() + "  ·  " + value.fullName()
                            + "  ·  " + value.className() + " / " + value.section());
                }
            });
            member.getSelectionModel().selectFirst();
            GridPane form = formGrid();
            form.addRow(0, label("TITLE", "muted"), book);
            form.addRow(1, label("STUDENT", "muted"), member);
            dialog.getDialogPane().setContent(form);
            dialog.setResultConverter(button -> button == issue && book.getValue() != null && member.getValue() != null
                    ? new IssueSelection(book.getValue().id(), member.getValue().id()) : null);
            dialog.showAndWait().ifPresent(selection ->
                    runTask(() -> service.issue(selection.bookId(), selection.memberId()), loan -> {
                        notifySuccess("Issued to " + loan.memberName() + " · " + loan.memberClass()
                                + " / " + loan.memberSection() + " · due " + loan.dueOn());
                        onIssued.run();
                    }));
        });
    }

    private void openFineDialog(Loan loan, Runnable onSettled) {
        if (loan == null) {
            return;
        }
        runTask(() -> service.outstandingFine(loan.id()), outstanding -> {
            if (outstanding <= 0) {
                showError("There is no outstanding fine for this loan.");
                return;
            }
            Dialog<FinePayment> dialog = new Dialog<>();
            dialog.setTitle("Settle fine");
            dialog.setHeaderText(loan.memberName() + "  /  " + loan.bookTitle() + "  /  " + money(outstanding) + " outstanding");
            ButtonType save = new ButtonType("Record payment", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
            TextField amount = input(String.format(Locale.ROOT, "%.2f", outstanding / 100.0), "Amount in INR");
            TextField note = input("", "Note (optional)");
            GridPane form = formGrid();
            form.addRow(0, label("AMOUNT", "muted"), amount);
            form.addRow(1, label("NOTE", "muted"), note);
            dialog.getDialogPane().setContent(form);
            dialog.setResultConverter(button -> button == save ? new FinePayment(amount.getText(), note.getText()) : null);
            dialog.showAndWait().ifPresent(payment ->
                    runTask(() -> service.payFine(loan.id(), payment.amount(), payment.note()), remaining -> {
                        notifySuccess(remaining == 0 ? "Fine settled" : "Payment recorded · " + money(remaining) + " remains");
                        onSettled.run();
                    }));
        });
    }

    private record IssueOptions(List<Book> books, List<Member> members) {}
    private record IssueSelection(long bookId, long memberId) {}
    private record FinePayment(String amount, String note) {}

    private void buildReports() {
        buildReports("Inventory");
    }

    private void buildReports(String initialReport) {
        ComboBox<String> report = new ComboBox<>(FXCollections.observableArrayList(
                "Inventory", "Borrowing", "Overdue", "Fines", "Member activity", "Audit history"));
        report.getSelectionModel().select(initialReport);
        Button export = primaryButton("Export CSV");
        Button print = new Button("Print");
        HBox tools = new HBox(8, report, spacer(), print, export);
        tools.setAlignment(Pos.CENTER_LEFT);
        TableView<String[]> table = new TableView<>();
        configureTable(table);
        table.setPlaceholder(label("No report rows to display", "muted"));
        VBox page = pageHeading("Reports", "Live operational reports · exportable as UTF-8 CSV", tools, table);
        Consumer<String> load = name -> runTask(() -> service.report(name), rows -> {
            table.getColumns().clear();
            table.getItems().clear();
            if (rows.isEmpty()) {
                return;
            }
            String[] headings = rows.getFirst();
            for (int index = 0; index < headings.length; index++) {
                final int position = index;
                table.getColumns().add(column(headings[index].toUpperCase(Locale.ROOT),
                        values -> position < values.length ? values[position] : "", 125));
            }
            table.getItems().setAll(rows.subList(1, rows.size()));
        });
        report.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (newValue != null) {
                load.accept(newValue);
            }
        });
        export.setOnAction(event -> {
            String selected = report.getValue();
            if (selected == null) {
                return;
            }
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Export " + selected + " report");
            chooser.setInitialFileName("orrery-" + selected.toLowerCase(Locale.ROOT).replace(' ', '-') +
                    "-" + LocalDate.now() + ".csv");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
            File file = chooser.showSaveDialog(stage);
            if (file != null) {
                runTask(() -> {
                    CsvExporter.write(file.toPath(), service.report(selected));
                    return file.toPath();
                }, path -> notifySuccess("Report exported to " + path.getFileName()));
            }
        });
        print.setOnAction(event -> {
            PrinterJob job = PrinterJob.createPrinterJob();
            if (job == null) {
                showError("No compatible printer is available.");
            } else if (job.showPrintDialog(stage)) {
                if (job.printPage(table)) {
                    job.endJob();
                    notifySuccess("Report sent to printer");
                } else {
                    showError("The report could not be sent to the printer.");
                }
            }
        });
        load.accept(report.getValue());
        content.getChildren().setAll(pageScroll(page));
    }

    private void buildSystem() {
        VBox page = new VBox(16);
        page.getChildren().add(new VBox(4,
                label("System management", "section-title"),
                label("Local database, circulation policy and application appearance", "muted")));
        VBox settingsPanel = panel("Circulation policy", "Applied to new issues and future fine accrual");
        GridPane form = formGrid();
        TextField loanDays = input("14", "Days");
        TextField fine = input("5.00", "INR per overdue day");
        TextField renewals = input("1", "Renewals per loan");
        ComboBox<String> theme = new ComboBox<>(FXCollections.observableArrayList("dark", "light"));
        theme.setMaxWidth(Double.MAX_VALUE);
        ComboBox<String> accentChoice = new ComboBox<>(FXCollections.observableArrayList("crimson", "teal", "cyan", "amber", "rose"));
        accentChoice.setMaxWidth(Double.MAX_VALUE);
        Button save = primaryButton("Save settings");
        form.addRow(0, label("BORROWING PERIOD", "muted"), loanDays);
        form.addRow(1, label("LATE FINE", "muted"), fine);
        form.addRow(2, label("RENEWAL LIMIT", "muted"), renewals);
        form.addRow(3, label("APPEARANCE", "muted"), theme);
        form.addRow(4, label("ACCENT COLOUR", "muted"), accentChoice);
        settingsPanel.getChildren().addAll(form, save);
        save.setOnAction(event -> {
            try {
                int days = Integer.parseInt(loanDays.getText().trim());
                int renewalLimit = Integer.parseInt(renewals.getText().trim());
                String chosenTheme = theme.getValue() == null ? "dark" : theme.getValue();
                String chosenAccent = accentChoice.getValue() == null ? "crimson" : accentChoice.getValue();
                runTask(() -> {
                    service.saveSettings(days, fine.getText(), renewalLimit, chosenTheme, chosenAccent);
                    return new String[]{chosenTheme, chosenAccent};
                }, value -> {
                    appearance = value[0];
                    accent = value[1];
                    applyTheme();
                    notifySuccess("Settings saved");
                });
            } catch (NumberFormatException exception) {
                showError("Loan period and renewal limit must be whole numbers.");
            }
        });
        runTask(service::settings, values -> {
            loanDays.setText(values.getOrDefault("loan_days", "14"));
            fine.setText(String.format(Locale.ROOT, "%.2f",
                    Long.parseLong(values.getOrDefault("fine_per_day_paise", "500")) / 100.0));
            renewals.setText(values.getOrDefault("max_renewals", "1"));
            appearance = values.getOrDefault("theme", "dark");
            accent = values.getOrDefault("accent", "crimson");
            theme.getSelectionModel().select(appearance);
            accentChoice.getSelectionModel().select(accent);
            applyTheme();
        });

        VBox dataPanel = panel("Database operations", "Create a consistent local backup or restore a verified database");
        Label databasePath = label("Application data · " +
                Path.of(System.getProperty("orrery.home",
                        Path.of(System.getProperty("user.home"), ".orrery").toString())).resolve("orrery.db"),
                "muted");
        databasePath.setWrapText(true);
        HBox actions = new HBox(8);
        Button backup = primaryButton("Create backup");
        Button restore = new Button("Restore backup…");
        Button audit = new Button("View audit history");
        Button demo = new Button("Load demonstration data");
        demo.setVisible(false);
        demo.setManaged(false);
        actions.getChildren().addAll(backup, restore, audit, demo);
        backup.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Save ORRERY database backup");
            chooser.setInitialFileName("orrery-backup-" + LocalDate.now() + ".db");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SQLite database", "*.db"));
            File file = chooser.showSaveDialog(stage);
            if (file != null) {
                runTask(() -> {
                    service.backup(file.toPath());
                    return file.toPath();
                }, path -> notifySuccess("Backup created · " + path.getFileName()));
            }
        });
        restore.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Select an ORRERY database backup");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("SQLite database", "*.db"));
            File file = chooser.showOpenDialog(stage);
            if (file != null && confirm("Replace local database",
                    "Restoring this backup replaces all current local data. Export a backup first if needed.")) {
                runTask(() -> {
                    service.restore(file.toPath());
                    return null;
                }, ignored -> {
                    notifySuccess("Database restored and verified");
                    showPage("Observatory");
                });
            }
        });
        audit.setOnAction(event -> {
            showPage("Reports");
            buildReports("Audit history");
        });
        demo.setOnAction(event -> {
            if (confirm("Load demonstration data",
                    "Add sample books, members and circulation history? This is available only in an empty library.")) {
                runWrite(service::seedDemoData, ignored -> {
                    notifySuccess("Demonstration library added");
                    showPage("Observatory");
                });
            }
        });
        runTask(() -> service.dashboard().titles() == 0 && service.members("", true).isEmpty(),
                (Boolean empty) -> {
            demo.setVisible(empty);
            demo.setManaged(empty);
        });
        dataPanel.getChildren().addAll(databasePath, actions);
        page.getChildren().addAll(settingsPanel, dataPanel,
                panelText("Privacy", "ORRERY runs entirely on this device. The library database and cover files are stored locally; no account or network connection is required."));
        content.getChildren().setAll(pageScroll(page));
    }

    private void openCommandPalette() {
        Dialog<CommandTarget> dialog = new Dialog<>();
        dialog.setTitle("Command palette");
        dialog.setHeaderText("Navigate or search your local library");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CANCEL);
        TextField query = input("", "Search books, members or destinations…");
        ListView<CommandTarget> results = new ListView<>();
        results.setPrefHeight(340);
        results.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(CommandTarget item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.label());
            }
        });
        VBox box = new VBox(10, query, results);
        box.setPadding(new Insets(10));
        dialog.getDialogPane().setContent(box);
        dialog.getDialogPane().setPrefWidth(560);
        Runnable suggestions = () -> {
            String text = query.getText().trim();
            if (text.isEmpty()) {
                results.getItems().setAll(List.of(
                        new CommandTarget("Open Observatory", "Observatory", ""),
                        new CommandTarget("Open Catalogue", "Catalogue", ""),
                        new CommandTarget("Open Members", "Students", ""),
                        new CommandTarget("Open Circulation", "Circulation", ""),
                        new CommandTarget("Open Reports", "Reports", ""),
                        new CommandTarget("Open System settings", "System", "")));
            } else {
                runTask(() -> {
                    List<CommandTarget> found = new ArrayList<>();
                    for (String item : NAV_ITEMS) {
                        if (item.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT))) {
                            found.add(new CommandTarget("Open " + item, item, ""));
                        }
                    }
                    for (Book book : service.books(text, "", false, "Title").stream().limit(8).toList()) {
                        found.add(new CommandTarget("Book  ·  " + book.title() + "  /  " + book.author(),
                                "Catalogue", book.title()));
                    }
                    for (Member member : service.members(text, true).stream().limit(8).toList()) {
                        found.add(new CommandTarget("Member  ·  " + member.memberCode() + "  /  " + member.fullName(),
                                "Students", member.fullName()));
                    }
                    return found;
                }, results.getItems()::setAll);
            }
        };
        query.textProperty().addListener((observable, oldValue, newValue) -> suggestions.run());
        dialog.setOnShown(event -> Platform.runLater(query::requestFocus));
        results.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2 && results.getSelectionModel().getSelectedItem() != null) {
                dialog.setResult(results.getSelectionModel().getSelectedItem());
                dialog.close();
            }
        });
        results.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER && results.getSelectionModel().getSelectedItem() != null) {
                dialog.setResult(results.getSelectionModel().getSelectedItem());
                dialog.close();
            }
        });
        dialog.setResultConverter(button -> null);
        suggestions.run();
        dialog.showAndWait().ifPresent(target -> {
            deferredSearch = target.query();
            showPage(target.page());
        });
    }

    private record CommandTarget(String label, String page, String query) {}

    private void collapseSidebar() {
        sidebarCollapsed = !sidebarCollapsed;
        sidebar.setPrefWidth(sidebarCollapsed ? 66 : 248);
        VBox brand = (VBox) sidebar.getChildren().getFirst();
        Node brandText = brand.getChildren().get(1);
        brandText.setVisible(!sidebarCollapsed);
        brandText.setManaged(!sidebarCollapsed);
        for (Node node : navigation.getChildren()) {
            if (node instanceof Button button) {
                button.setText(sidebarCollapsed ? "" : NAV_ITEMS[navigation.getChildren().indexOf(node)]);
                button.setTooltip(new javafx.scene.control.Tooltip(NAV_ITEMS[navigation.getChildren().indexOf(node)]));
            }
        }
        Node navLabel = sidebar.getChildren().get(1);
        navLabel.setVisible(!sidebarCollapsed);
        navLabel.setManaged(!sidebarCollapsed);
        VBox footer = (VBox) sidebar.getChildren().get(sidebar.getChildren().size() - 2);
        footer.setVisible(!sidebarCollapsed);
        footer.setManaged(!sidebarCollapsed);
        collapseButton.setText(sidebarCollapsed ? "›" : "‹");
        collapseButton.setTooltip(new javafx.scene.control.Tooltip(sidebarCollapsed ? "Expand navigation" : "Collapse navigation"));
    }

    private void applyTheme() {
        getStyleClass().removeAll("light-theme", "accent-crimson", "accent-teal", "accent-cyan", "accent-amber", "accent-rose");
        if ("light".equals(appearance)) getStyleClass().add("light-theme");
        if (!List.of("crimson", "teal", "cyan", "amber", "rose").contains(accent)) accent = "crimson";
        getStyleClass().add("accent-" + accent);
    }

    private <T> void runTask(DbOperation<T> operation, Consumer<T> consumer) {
        statusText.setText("WORKING…");
        statusText.getStyleClass().removeAll("status-error");
        statusText.getStyleClass().add("status-ok");
        worker.submit(() -> {
            try {
                T value = operation.run();
                Platform.runLater(() -> {
                    statusText.setText("LOCAL DATABASE READY");
                    consumer.accept(value);
                });
            } catch (Exception exception) {
                Platform.runLater(() -> {
                    statusText.setText("OPERATION FAILED");
                    statusText.getStyleClass().removeAll("status-ok");
                    statusText.getStyleClass().add("status-error");
                    showError(message(exception));
                });
            }
        });
    }

    private void runWrite(DbWork operation, Consumer<Void> onComplete) {
        statusText.setText("WORKING…");
        statusText.getStyleClass().removeAll("status-error");
        statusText.getStyleClass().add("status-ok");
        worker.submit(() -> {
            try {
                operation.run();
                Platform.runLater(() -> {
                    statusText.setText("LOCAL DATABASE READY");
                    onComplete.accept(null);
                });
            } catch (Exception exception) {
                Platform.runLater(() -> {
                    statusText.setText("OPERATION FAILED");
                    statusText.getStyleClass().removeAll("status-ok");
                    statusText.getStyleClass().add("status-error");
                    showError(message(exception));
                });
            }
        });
    }

    @FunctionalInterface
    private interface DbWork {
        void run() throws Exception;
    }

    @FunctionalInterface
    private interface DbOperation<T> {
        T run() throws Exception;
    }

    private static String message(Throwable exception) {
        Throwable cause = exception;
        while (cause.getCause() != null &&
                (cause.getMessage() == null || cause.getMessage().isBlank() ||
                        cause.getMessage().startsWith("io.orrery."))) {
            cause = cause.getCause();
        }
        String text = cause.getMessage();
        if (text == null || text.isBlank()) {
            return "The operation failed. No changes were reported as successful.";
        }
        if (cause instanceof SQLException && text.toLowerCase(Locale.ROOT).contains("unique")) {
            return "That ISBN or member ID already exists. Choose a unique identifier.";
        }
        return text;
    }

    private void showError(String message) {
        statusText.setText("ACTION REQUIRED");
        statusText.getStyleClass().removeAll("status-ok");
        statusText.getStyleClass().add("status-error");
        Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
        alert.initOwner(stage);
        alert.setTitle("ORRERY");
        alert.setHeaderText("The operation could not be completed");
        alert.show();
    }

    private void notifySuccess(String message) {
        statusText.setText(message.toUpperCase(Locale.ROOT));
        statusText.getStyleClass().removeAll("status-error");
        statusText.getStyleClass().add("status-ok");
    }

    private boolean confirm(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.CANCEL, ButtonType.OK);
        alert.initOwner(stage);
        alert.setTitle("ORRERY · Confirmation");
        alert.setHeaderText(title);
        return alert.showAndWait().filter(ButtonType.OK::equals).isPresent();
    }

    private VBox pageHeading(String heading, String description, Node toolbar, Node body) {
        VBox page = new VBox(16);
        page.getChildren().add(new VBox(4, label(heading, "section-title"), label(description, "muted")));
        page.getChildren().add(toolbar);
        page.getChildren().add(body);
        VBox.setVgrow(body, Priority.ALWAYS);
        return page;
    }

    private static Label circulationChip(String text, String semanticClass) {
        Label chip = new Label(text);
        chip.getStyleClass().addAll("status-chip", semanticClass);
        return chip;
    }

    private VBox panel(String heading, String description) {
        VBox panel = new VBox(12);
        panel.getStyleClass().add("surface");
        panel.getChildren().addAll(label(heading, "section-title"), label(description, "muted"));
        return panel;
    }

    private VBox panelText(String heading, String text) {
        VBox panel = panel(heading, "");
        Label body = label(text, "muted");
        body.setWrapText(true);
        panel.getChildren().add(body);
        return panel;
    }

    private VBox metric(String heading, String value, String detail) {
        VBox tile = new VBox(8);
        tile.getStyleClass().add("metric-tile");
        Label label = label(heading, "metric-label");
        Label metric = label(value, "metric-value");
        metric.setWrapText(true);
        Label sub = label(detail, "metric-detail");
        sub.setWrapText(true);
        tile.getChildren().addAll(label, metric, sub);
        return tile;
    }

    private static ScrollPane pageScroll(Node page) {
        ScrollPane scroll = new ScrollPane(page);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        scroll.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        return scroll;
    }

    private static GridPane formGrid() {
        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(12);
        grid.setPadding(new Insets(8));
        ColumnConstraints labels = new ColumnConstraints();
        labels.setPercentWidth(30);
        ColumnConstraints fields = new ColumnConstraints();
        fields.setPercentWidth(70);
        fields.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labels, fields);
        return grid;
    }

    private static TextField input(String value, String prompt) {
        TextField field = new TextField(value);
        field.setPromptText(prompt);
        field.setMaxWidth(Double.MAX_VALUE);
        return field;
    }

    private static <T> TableColumn<T, String> column(String heading, Function<T, String> value, double width) {
        TableColumn<T, String> column = new TableColumn<>(heading);
        column.setCellValueFactory(cell -> new javafx.beans.property.ReadOnlyStringWrapper(
                value.apply(cell.getValue())));
        boolean monoColumn = List.of("ISBN", "LOAN", "STUDENT ID", "ID", "ISSUED", "DUE", "RETURNED",
                "FINE", "PAID", "BALANCE", "DATE").contains(heading);
        boolean stateColumn = List.of("STATE", "STATUS").contains(heading);
        boolean fineColumn = "FINE".equals(heading);
        if (monoColumn || stateColumn) {
            column.setCellFactory(ignored -> new javafx.scene.control.TableCell<>() {
                {
                    if (monoColumn) getStyleClass().add("mono-cell");
                }
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    getStyleClass().removeAll("status-warning", "status-ok", "status-error");
                    if (!empty && item != null) {
                        if (stateColumn) {
                            String state = item.toUpperCase(Locale.ROOT);
                            if (state.contains("OVERDUE") || state.contains("DUE") || state.contains("UNPAID")) {
                                getStyleClass().add("status-warning");
                            } else if (state.contains("RETURNED") || state.contains("AVAILABLE") ||
                                    state.equals("ACTIVE") || state.equals("PAID")) {
                                getStyleClass().add("status-ok");
                            }
                        } else if (fineColumn) {
                            String amount = item.replaceAll("[^0-9.]", "");
                            try {
                                if (!amount.isBlank() && Double.parseDouble(amount) > 0) {
                                    getStyleClass().add("status-warning");
                                }
                            } catch (NumberFormatException ignoredAmount) {
                                // Keep an unparseable display value neutral instead of hiding it.
                            }
                        }
                    }
                    setText(empty ? null : item);
                }
            });
        }
        column.setPrefWidth(width);
        column.setMinWidth(Math.min(64, width));
        column.setSortable(false);
        return column;
    }

    private static void configureTable(TableView<?> table) {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
    }

    private static Label label(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().add(styleClass);
        return label;
    }

    private static Button primaryButton(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("primary");
        return button;
    }

    private static Button dangerButton(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("danger");
        return button;
    }

    private static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }

    private static String money(long paise) {
        return String.format(Locale.ROOT, "₹%,.2f", paise / 100.0);
    }

    private static final class NavGlyph extends Canvas {
        private NavGlyph(String item) {
            setWidth(20);
            setHeight(20);
            setMouseTransparent(true);
            GraphicsContext g = getGraphicsContext2D();
            g.setStroke(javafx.scene.paint.Color.web("#ADAAAD"));
            g.setLineWidth(1.35);
            switch (item) {
                case "Observatory" -> {
                    g.strokeOval(2, 2, 16, 16);
                    g.strokeLine(10, 10, 15, 5);
                    g.strokeLine(3, 10, 6, 10);
                }
                case "Catalogue" -> {
                    g.strokeRect(3, 2, 13, 16);
                    g.strokeLine(6, 6, 13, 6);
                    g.strokeLine(6, 10, 13, 10);
                    g.strokeLine(6, 14, 11, 14);
                }
                case "Students" -> {
                    g.strokeOval(6, 2, 8, 8);
                    g.strokeArc(2, 9, 16, 10, 0, 180, javafx.scene.shape.ArcType.OPEN);
                }
                case "Circulation" -> {
                    g.strokeLine(4, 6, 15, 6);
                    g.strokeLine(12, 3, 15, 6);
                    g.strokeLine(15, 6, 12, 9);
                    g.strokeLine(16, 14, 5, 14);
                    g.strokeLine(8, 11, 5, 14);
                    g.strokeLine(5, 14, 8, 17);
                }
                case "Reports" -> {
                    g.strokeLine(3, 17, 3, 10);
                    g.strokeLine(8, 17, 8, 5);
                    g.strokeLine(13, 17, 13, 8);
                    g.strokeLine(18, 17, 18, 2);
                    g.strokeLine(2, 18, 19, 18);
                }
                default -> {
                    g.strokeOval(4, 4, 12, 12);
                    g.strokeOval(8, 8, 4, 4);
                    g.strokeLine(10, 1, 10, 4);
                    g.strokeLine(10, 16, 10, 19);
                    g.strokeLine(1, 10, 4, 10);
                    g.strokeLine(16, 10, 19, 10);
                }
            }
        }
    }
}
