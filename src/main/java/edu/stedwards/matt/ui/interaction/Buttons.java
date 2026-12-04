package edu.stedwards.matt.ui.interaction;

import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid;
import org.kordamp.ikonli.javafx.FontIcon;
import edu.stedwards.matt.ui.labels.OnboardingScreenText;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Pos;
// import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.image.Image;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;

public class Buttons {

   /**
    * text only button
    */
	public static Button button(String text, EventHandler<ActionEvent> onAction, double width, String... styleClasses) {
		Button button = new Button(text);

		if (onAction != null) {
			button.setOnAction(onAction);
		}

      button.setPrefWidth(width);
      button.setMinWidth(width);
      button.setMaxWidth(width);

		button.getStyleClass().addAll(styleClasses);
		return button;
	}

   /**
    * text and icon button
    */
   public static Button button(FontAwesomeSolid iconType, String text, EventHandler<ActionEvent> onAction, double width, String... styleClasses) {
      Button button = new Button(text);

      if (onAction != null) {
         button.setOnAction(onAction);
      }

      FontIcon icon = new FontIcon(iconType);
      // icon.setIconSize(16);
      // icon.setIconColor(Color.web("#006D77")); // < decided in the styleclass
      icon.getStyleClass().addAll(styleClasses);

      button.setGraphic(icon);
      button.setPrefWidth(width);
      button.setMinWidth(width);
      button.setMaxWidth(width);

      button.getStyleClass().addAll(styleClasses);
      return button;
   }

   /**
    * icon only button
    */
   public static Button button(FontAwesomeSolid iconType, EventHandler<ActionEvent> onAction, String... styleClasses) {
      Button button = new Button();

      if (onAction != null) {
         button.setOnAction(onAction);
      }

      FontIcon icon = new FontIcon(iconType);
      // icon.setIconSize(16);
      // icon.setIconColor(Color.web("#006D77")); // < decided in the styleclass
      icon.getStyleClass().addAll(styleClasses);
      button.setGraphic(icon);

      button.getStyleClass().addAll(styleClasses);
      return button;
   }

	public HBox buildNextButton() {
      Button next = Buttons.button(
            OnboardingScreenText.BUTTON_NEXT_ICON,
            OnboardingScreenText.BUTTON_NEXT,
            null,
            Region.USE_COMPUTED_SIZE,
            "onboarding-next-button");
      HBox footer = new HBox(next);
      footer.setAlignment(Pos.CENTER_RIGHT);
      return footer;
   }

   /** Builds the onboarding Back button with the same visual style as the Next button. */
   public HBox buildBackButton() {
      Button back = Buttons.button(
            OnboardingScreenText.BUTTON_BACK_ICON,
            OnboardingScreenText.BUTTON_BACK,
            null,
            Region.USE_COMPUTED_SIZE,
            "onboarding-back-button");
      back.setContentDisplay(ContentDisplay.LEFT);
      HBox footer = new HBox(back);
      footer.setAlignment(Pos.CENTER_LEFT);
      return footer;
   }

   public HBox buildUploadButton(int width, int spacing, EventHandler<ActionEvent> onUpload) {
      Button upload = Buttons.button("Upload", onUpload, width, "resume-upload-button");
      upload.setMinWidth(0);
      upload.setPrefWidth(width);

      FontIcon uploadIcon = new FontIcon(FontAwesomeSolid.UPLOAD);
      uploadIcon.setIconSize(10);
      uploadIcon.setIconColor(Color.web("#668A8C"));
      upload.setGraphic(uploadIcon);
      upload.setContentDisplay(ContentDisplay.LEFT);
      upload.setGraphicTextGap(8);
      upload.setMaxWidth(Double.MAX_VALUE);

      Label supportedFormats = new Label(OnboardingScreenText.UPLOAD_BUTTON_SUBTITLE);
      supportedFormats.getStyleClass().add("onboarding-wizard-supported-formats");
      supportedFormats.setTextAlignment(TextAlignment.CENTER);

      VBox controls = new VBox(spacing, upload, supportedFormats);
      controls.setAlignment(Pos.CENTER);
      controls.setMaxWidth(Double.MAX_VALUE);

      HBox group = new HBox(controls);
      group.setAlignment(Pos.CENTER);
      group.setMaxWidth(Double.MAX_VALUE);
      HBox.setHgrow(controls, Priority.ALWAYS);
      return group;
   }

   /** Builds a clickable template tile with a wrapped title and caller-selected size and style variant. */
   public static Button buildTemplatePickerCard(String templateName, EventHandler<ActionEvent> onSelect,
         double width, double height, String... styleClasses) {
      Button card = new Button(templateName);
      card.setOnAction(onSelect);
      card.setPrefSize(width, height);
      card.setMinSize(width, height);
      card.setMaxSize(width, height);
      card.setWrapText(true);
      card.setAlignment(Pos.TOP_LEFT);
      card.getStyleClass().add("template-picker-card");
      card.getStyleClass().addAll(styleClasses);
      return card;
   }
}
