package edu.stedwards.matt.ui.layouts.onboarding;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import edu.stedwards.matt.controllers.OnboardingStepController;
import edu.stedwards.matt.controllers.ProfileController;
import edu.stedwards.matt.models.OnboardingSession;
import edu.stedwards.matt.models.entity.User;
import edu.stedwards.matt.ui.TextStyles;
import edu.stedwards.matt.ui.interaction.Buttons;
import edu.stedwards.matt.ui.interaction.Inputs;
import edu.stedwards.matt.ui.interaction.LoadingDialog;
import edu.stedwards.matt.ui.interaction.VisualElements;
import edu.stedwards.matt.ui.labels.OnboardingScreenText;
import javafx.event.ActionEvent;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextFlow;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javax.swing.JOptionPane;

public class OnboardingUploadStep extends BorderPane {
   private final LoadingDialog loadingDialog = new LoadingDialog();
   private Path selectedResume;
   private final TextField apiKeyField = Inputs.inputField(
         "XXXXX - XXXXX - XXXXX - XXXXX", 200, 200, "resume-upload-api-key");

   private Label buildInstruction(String text) {
      Label instruction = new Label(text);
      instruction.getStyleClass().add("onboarding-wizard-subtitle");
      instruction.setWrapText(true);
      instruction.setMaxWidth(Double.MAX_VALUE);
      instruction.setAlignment(Pos.CENTER_LEFT);
      return instruction;
   }

   private void chooseResume(ActionEvent event) {
      FileChooser chooser = new FileChooser();
      chooser.setTitle("Choose your résumé");
      chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
            "Supported résumé files", "*.docx", "*.pdf", "*.txt", "*.rtf"));

      Window owner = getScene() == null ? null : getScene().getWindow();
      File file;
      try {
         file = chooser.showOpenDialog(owner);
      } catch (RuntimeException error) {
         VisualElements.handleErrorPopup(this, error, JOptionPane.ERROR_MESSAGE,
               OnboardingScreenText.ERR_MSG_RESUME_CHOOSER);
         return;
      }
      if (file == null) {
         return;
      }

      selectedResume = file.toPath();
      Button uploadButton = (Button) event.getSource();
      uploadButton.setText(file.getName());
   }

   private VBox buildContent() {
      HBox uploadSection = new Buttons()
            .buildUploadButton(576, 8, this::chooseResume);
      VBox content = new VBox(
            30,
            buildInstruction(OnboardingScreenText.UPLOAD_MESSAGE_1),
            uploadSection,
            buildInstruction(OnboardingScreenText.UPLOAD_MESSAGE_2),
            apiKeyField);
      content.setAlignment(Pos.CENTER);
      content.setMaxWidth(Double.MAX_VALUE);
      return content;
   }

   public Optional<Path> getSelectedResume() {
      return Optional.ofNullable(selectedResume);
   }

   public String getOllamaApiKey() {
      return apiKeyField.getText();
   }

   public OnboardingUploadStep() {
      // getStyleClass().addAll("app-onboarding", "screen-padding", "resume-upload-screen");
      getStyleClass().addAll("wizard-background", "screen-padding");

      TextFlow title = TextStyles.buildTitle(OnboardingScreenText.UPLOAD_TITLE, "onboarding-wizard-title");
      setTop(title);
      BorderPane.setMargin(title, new Insets(0, 0, 48, 0));

      VBox content = buildContent();
      var scrollContent = VisualElements.wizardScrollable(content);
      setCenter(scrollContent);
      BorderPane.setMargin(scrollContent, new Insets(0, 0, 24, 0));

      // Wire the "Next" button to trigger parsing and navigation
      HBox bottomBar = new Buttons().buildNextButton();
      if (!bottomBar.getChildren().isEmpty() && bottomBar.getChildren().get(0) instanceof Button) {
         Button nextButton = (Button) bottomBar.getChildren().get(0);
         nextButton.setOnAction(event -> handleNext());
      }
      setBottom(bottomBar);
   }

   public void handleResumeUpload() {
      // Replaced by chooseResume() functionality
   }

   /** Parse the resume (if selected), store API key, and route to Personal Info before the wizard steps. */
   public void handleNext() {
      // Persist optional Ollama API key before parsing starts.
      String apiKey = getOllamaApiKey();
      if (apiKey != null && !apiKey.isBlank()) {
         User sessionUser = OnboardingSession.getInstance().getUserProfile();
         if (sessionUser != null) {
            sessionUser.setOllamaApiKey(apiKey.trim());
         }
      }

      if (selectedResume == null) {
         continueToPersonalInfo(null);
         return;
      }

      Path resume = selectedResume;
      Button nextButton = (Button) ((HBox) getBottom()).getChildren().get(0);
      nextButton.setDisable(true);
      loadingDialog.show(getScene().getWindow(), "Reading your résumé…");
      Task<Map<String, String>> task = new Task<>() {
         @Override protected Map<String, String> call() {
            Map<String, String> parsed = new ProfileController().uploadResumeFile(resume.toString());
            if (parsed == null || parsed.isEmpty()) {
               throw new IllegalStateException("No résumé data was returned by the parser.");
            }
            return parsed;
         }
      };
      task.setOnSucceeded(event -> {
         loadingDialog.close();
         nextButton.setDisable(false);
         continueToPersonalInfo(task.getValue());
      });
      // Resume parsing and extraction failures are shown as an error dialog; manual entry remains available.
      task.setOnFailed(event -> {
         loadingDialog.close();
         nextButton.setDisable(false);
         VisualElements.handleErrorPopup(this, task.getException(), JOptionPane.ERROR_MESSAGE,
               OnboardingScreenText.ERR_MSG_RESUME_READ);
      });
      new Thread(task, "resume-parser").start();
   }

   private void continueToPersonalInfo(Map<String, String> parsedData) {
      // Capture the Scene before detaching this screen so the callback can still swap the root.
      final javafx.scene.Scene activeScene = getScene();
      OnboardingEnterInfo personalInfoStep = new OnboardingEnterInfo(() -> {
         OnboardingStepController stepController = new OnboardingStepController();
         OnboardingStepLayout wizardLayout = new OnboardingStepLayout(stepController);

         if (parsedData != null && !parsedData.isEmpty()) {
            wizardLayout.populateAllFromParsedData(parsedData);
         }

         if (activeScene != null) {
            activeScene.setRoot(wizardLayout);
         }
      });

      personalInfoStep.populateFromParsedData();
      if (activeScene != null) {
         activeScene.setRoot(personalInfoStep);
      }
   }

   public void populateFromParsedData() {
      // Not needed on this screen since this is where the parsing originates
   }
}
