/**
 * Architecture layer: view
 * JavaFX layout for the onboarding welcome screen.
 */
package edu.stedwards.matt.ui.layouts.onboarding;

import edu.stedwards.matt.ui.interaction.Buttons;
import edu.stedwards.matt.ui.interaction.VisualElements;
import edu.stedwards.matt.ui.TextStyles;
import edu.stedwards.matt.ui.labels.OnboardingScreenText;
import javafx.geometry.Pos;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextFlow;
import javafx.scene.text.Text;

/**
 * Architecture layer: view
 * JavaFX layout for the onboarding welcome screen.
 */


public class OnboardingWelcome extends BorderPane {

   private TextFlow buildScreenTitle() {
      Text welcome = new Text(OnboardingScreenText.WELC_TITLE);
      welcome.getStyleClass().add("onboarding-wizard-title");

      Text brand = new Text("Matt");
      brand.getStyleClass().addAll("onboarding-wizard-title", "onboarding-wizard-title-split");

      return TextStyles.buildTitle(welcome, brand);
   }

   private VBox buildWelcomeMessage() {
      Label introduction = new Label(OnboardingScreenText.WELC_MESSAGE);
      introduction.getStyleClass().add("onboarding-wizard-subtitle");
      introduction.setWrapText(true);
      introduction.setMaxWidth(Double.MAX_VALUE);

      VBox message = new VBox(introduction);
      message.setMaxWidth(Double.MAX_VALUE);
      return message;
   }

   public OnboardingWelcome() {
      getStyleClass().addAll("wizard-background", "screen-padding");
      setTop(buildScreenTitle());
      var scrollContent = VisualElements.wizardScrollable(buildWelcomeMessage());
      setCenter(scrollContent);
      BorderPane.setMargin(scrollContent, new Insets(0, 0, 24, 0));
      
      // Wire the "Next" button to transition to setup.
      HBox bottomBar = new Buttons().buildNextButton();
      if (!bottomBar.getChildren().isEmpty() && bottomBar.getChildren().get(0) instanceof Button) {
          Button nextButton = (Button) bottomBar.getChildren().get(0);
          nextButton.setOnAction(event -> handleNext());
      }
      setBottom(bottomBar);
      
      BorderPane.setAlignment(getCenter(), Pos.CENTER_LEFT);
   }

   /** Navigate to the setup step. */
   public void handleNext() {
      if (getScene() != null) {
         getScene().setRoot(new OnboardingSetup());
      }
   }
}
