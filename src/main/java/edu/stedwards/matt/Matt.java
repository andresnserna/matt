/**
 * Architecture layer: controller
 * Bootstrap class that starts the JavaFX application and coordinates the app flow.
 */
package edu.stedwards.matt;

import javafx.application.Application;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.scene.image.Image;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import javafx.collections.FXCollections;
import edu.stedwards.matt.dao.UserDAO;
import edu.stedwards.matt.models.OnboardingSession;
import edu.stedwards.matt.models.entity.AwardsCerts;
import edu.stedwards.matt.models.entity.Education;
import edu.stedwards.matt.models.entity.Experience;
import edu.stedwards.matt.models.entity.JobPosting;
import edu.stedwards.matt.models.entity.Projects;
import edu.stedwards.matt.models.entity.Skill;
import edu.stedwards.matt.models.entity.User;
import edu.stedwards.matt.models.entity.Websites;
import edu.stedwards.matt.services.UserService;
import edu.stedwards.matt.ui.layouts.application.ApplicationConfirmFields;
import edu.stedwards.matt.ui.layouts.application.ApplicationGenerateMaterials;
import edu.stedwards.matt.ui.layouts.application.ApplicationHome;
import edu.stedwards.matt.ui.layouts.application.ApplicationUploadJob;
import edu.stedwards.matt.ui.layouts.onboarding.OnboardingEnterInfo;
import edu.stedwards.matt.ui.layouts.onboarding.OnboardingOverviewStep;
import edu.stedwards.matt.ui.layouts.onboarding.OnboardingStepLayout;
import edu.stedwards.matt.ui.layouts.onboarding.OnboardingUploadStep;
import edu.stedwards.matt.ui.layouts.onboarding.OnboardingWelcome;
import edu.stedwards.matt.ui.layouts.onboarding.OnboardingSetup;
import edu.stedwards.matt.ui.layouts.other.LoginLayout;
import edu.stedwards.matt.ui.layouts.other.MainLayout;
import edu.stedwards.matt.ui.layouts.other.StartLayout;
import edu.stedwards.matt.ui.layouts.other.SettingsLayout;
import edu.stedwards.matt.ui.layouts.other.EverythingLayout;
import edu.stedwards.matt.ui.layouts.myinfo.MyInfoLayout;
import edu.stedwards.matt.ui.layouts.template.TemplatesHome;
import edu.stedwards.matt.ui.layouts.template.TemplatesEditor;
import edu.stedwards.matt.controllers.TemplateEditorController;
import edu.stedwards.matt.controllers.OnboardingStepController;
import edu.stedwards.matt.ui.layouts.template.TemplatesUploadOrNew;
import fr.brouillard.oss.cssfx.CSSFX;

public class Matt extends Application {
    private static final boolean PREVIEW_LAYOUTS = false;

    private record PreviewScreen(String name, Supplier<Node> factory) {
    }

    @Override
    public void start(Stage stage) {
        var windowIcon = Matt.class.getResource("/images/matt_icon.png");
        if (windowIcon != null) {
            stage.getIcons().add(new Image(windowIcon.toExternalForm()));
        }
        if (PREVIEW_LAYOUTS) {
            startLayoutPreview(stage);
        } else {
            startNormalApplication(stage);
        }
    }
    /**
     * set the custom popup icons for the app
     */
    // private void configureOptionPaneIcons() {
    //     SwingUtilities.invokeLater(() -> {
    //         Icon appIcon = new ImageIcon(Matt.class.getResource("/images/matt-icon.png"));

    //         UIManager.put("OptionPane.informationIcon", appIcon);
    //         UIManager.put("OptionPane.questionIcon", appIcon);
    //         UIManager.put("OptionPane.warningIcon", appIcon);
    //         UIManager.put("OptionPane.errorIcon", appIcon);
    //     });
    // }

    /**
     * Starts the app, auto-logging in a remembered user if one is saved.
     */
    private void startNormalApplication(Stage stage) {
        stage.setTitle("Matt");

        Parent root;
        User remembered = new UserDAO().findRememberedUser();
        if (remembered != null) {
            OnboardingSession.getInstance().setUserProfile(remembered);
            if (!new UserService().isOnboarded(remembered.getUserID())) {
                root = new OnboardingWelcome();
            } else {
                MainLayout mainLayout = new MainLayout();
                mainLayout.showStep(new ApplicationHome());
                root = mainLayout;
            }
        } else {
            root = new LoginLayout();
        }

        stage.setScene(new Scene(
                root,
                StyleConstants.WINDOW_WIDTH,
                StyleConstants.WINDOW_HEIGHT));
        AppStyle.apply(stage.getScene());

        stage.show();
        CSSFX.start();
    }

    private void startLayoutPreview(Stage stage) {
        List<PreviewScreen> screens = List.of(
                // new PreviewScreen("Startup", () -> new StartLayout("your workspace")),
                new PreviewScreen("Login", LoginLayout::new),
                new PreviewScreen("Onboarding - Welcome", OnboardingWelcome::new),
                new PreviewScreen("Onboarding - Setup", OnboardingSetup::new),
                new PreviewScreen("Onboarding - Resume Upload", OnboardingUploadStep::new),
                new PreviewScreen("Onboarding - Personal Info", OnboardingEnterInfo::new),
                new PreviewScreen("Onboarding - Education", () -> onboardingStep(
                        layout -> layout.showEducationStep(FXCollections.observableArrayList(new Education())))),
                new PreviewScreen("Onboarding - Experience", () -> onboardingStep(
                        layout -> layout.showExperienceStep(FXCollections.observableArrayList(new Experience())))),
                new PreviewScreen("Onboarding - Projects", () -> onboardingStep(
                        layout -> layout.showProjectsStep(FXCollections.observableArrayList(new Projects())))),
                new PreviewScreen("Onboarding - Skills", () -> onboardingStep(
                        layout -> layout.showSkillsStep(FXCollections.observableArrayList(new Skill())))),
                new PreviewScreen("Onboarding - Awards/Certs", () -> onboardingStep(
                        layout -> layout.showAwardsStep(FXCollections.observableArrayList(new AwardsCerts())))),
                new PreviewScreen("Onboarding - Websites", () -> onboardingStep(
                        layout -> layout.showWebsitesStep(FXCollections.observableArrayList(new Websites())))),
                new PreviewScreen("Onboarding - Final Overview", OnboardingOverviewStep::new),
                new PreviewScreen("Templates Home", () -> mainShell(() -> new TemplatesHome(previewTemplates()))),
                new PreviewScreen("Main - Templates - Upload or New",
                        () -> mainShell(TemplatesUploadOrNew::new)),
                new PreviewScreen("Main - Templates - Template Creator",
                        () -> mainShell(() -> new TemplatesEditor(new TemplateEditorController()))),
                new PreviewScreen("Main - Applications - Home", () -> mainShell(this::previewApplicationHome)),
                new PreviewScreen("Main - Applications - Upload", () -> mainShell(ApplicationUploadJob::new)),
                new PreviewScreen("Main - Applications - Confirm Fields",
                        () -> mainShell(ApplicationConfirmFields::new)),
                new PreviewScreen("Main - Applications - Final Overview / Application Page",
                        () -> mainShell(() -> new ApplicationGenerateMaterials(previewJob()))),
                new PreviewScreen("Main - My Info", () -> mainShell(MyInfoLayout::new)),
                new PreviewScreen("UI Components", EverythingLayout::new),
                new PreviewScreen("Main - Settings", () -> mainShell(SettingsLayout::new)));

        int[] currentIndex = { 0 };
        BorderPane preview = new BorderPane();
        Label screenCount = new Label();
        Button previous = new Button("←");
        Button next = new Button("→");
        previous.getStyleClass().add("layout-preview-arrow");
        next.getStyleClass().add("layout-preview-arrow");
        screenCount.getStyleClass().add("layout-preview-count");

        Runnable showCurrentScreen = () -> {
            PreviewScreen screen = screens.get(currentIndex[0]);
            preview.setCenter(screen.factory().get());
            screenCount.setText((currentIndex[0] + 1) + " / " + screens.size() + "  " + screen.name());
        };
        previous.setOnAction(event -> {
            currentIndex[0] = (currentIndex[0] - 1 + screens.size()) % screens.size();
            showCurrentScreen.run();
        });
        next.setOnAction(event -> {
            currentIndex[0] = (currentIndex[0] + 1) % screens.size();
            showCurrentScreen.run();
        });

        HBox navigation = new HBox(8, previous, next, screenCount);
        navigation.setAlignment(Pos.CENTER_LEFT);
        navigation.setPadding(new Insets(8));
        navigation.getStyleClass().add("layout-preview-controls");
        preview.setBottom(navigation);
        showCurrentScreen.run();

        stage.setTitle("Matt - Layout Preview");
        stage.setScene(new Scene(preview, StyleConstants.WINDOW_WIDTH, StyleConstants.WINDOW_HEIGHT));
        AppStyle.apply(stage.getScene());
        stage.show();
        CSSFX.start();
    }

    private List<TemplatesHome.TemplateCardData> previewTemplates() {
        return List.of(
                previewTemplate("Cover Letter - Academic Field"),
                previewTemplate("Resume - Software Engineering"),
                previewTemplate("Cover Letter - Product Roles"),
                previewTemplate("General Resume"));
    }

    private TemplatesHome.TemplateCardData previewTemplate(String name) {
        return new TemplatesHome.TemplateCardData(name, "Updated 3w ago");
    }

    private ApplicationHome previewApplicationHome() {
        return new ApplicationHome(
                List.of(
                        new ApplicationHome.ApplicationSummary("Software Engineer", "Acrisure", 4, "h", 2, 0),
                        new ApplicationHome.ApplicationSummary("Product Analyst", "Google", 1, "d", 1, 0)),
                List.of(new ApplicationHome.ApplicationSummary("Entry Level Developer", "Oracle", 1, "w", 1, 0)),
                List.of(), null, null);
    }

    private JobPosting previewJob() {
        JobPosting job = new JobPosting();
        job.setJobTitle("Software Engineer");
        job.setCompanyName("Acrisure");
        job.setLocation("Austin, TX");
        job.setResponsibilities("Build and maintain customer-facing software.");
        job.setRequirements("Java, SQL, and experience working on a team.");
        job.setNiceToHave("JavaFX experience.");
        job.setBenefits("Health insurance and paid time off.");
        job.setDateAdded(java.time.LocalDate.now().toString());
        return job;
    }

    private Node onboardingStep(Consumer<OnboardingStepLayout> setup) {
        OnboardingStepLayout layout = new OnboardingStepLayout(new OnboardingStepController());
        setup.accept(layout);
        return layout;
    }

    private Node mainShell(Supplier<Node> contentFactory) {
        MainLayout layout = new MainLayout();
        layout.showStep(contentFactory.get());
        return layout;
    }

    private Node placeholderScreen(String title) {
        Label label = new Label(title + " preview");
        label.getStyleClass().add("screen-title");
        StackPane placeholder = new StackPane(label);
        placeholder.getStyleClass().add("screen-padding");
        return placeholder;
    }

    public static void main(String[] args) {
        Application.launch(args);
    }
}
