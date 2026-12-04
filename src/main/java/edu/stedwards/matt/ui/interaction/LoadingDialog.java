package edu.stedwards.matt.ui.interaction;

import java.net.URL;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;
import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.ui.jfx.FXSVGCanvas;

/** Reusable, branded modal loading window. Call show/close on the JavaFX thread. */
public class LoadingDialog {
   private Stage stage;
   private Label messageLabel;
   private javafx.scene.Node blurredRoot;
   private javafx.scene.effect.Effect previousEffect;

   public void show(Window owner, String message) {
      if (stage != null) close();
      if (owner == null) throw new IllegalArgumentException("A window owner is required");
      if (owner.getScene() == null || owner.getScene().getRoot() == null) {
         throw new IllegalArgumentException("The owner window must have a scene");
      }

      blurredRoot = owner.getScene().getRoot();
      previousEffect = blurredRoot.getEffect();
      GaussianBlur blur = new GaussianBlur(10);
      blurredRoot.setEffect(blur);

      stage = new Stage(StageStyle.TRANSPARENT);
      stage.initOwner(owner);
      stage.initModality(Modality.WINDOW_MODAL);
      stage.setResizable(false);

      FXSVGCanvas logo = loadMattLogo();
      logo.setPrefSize(116, 82);
      logo.setMinSize(116, 82);
      logo.setMaxSize(116, 82);

      messageLabel = new Label(message == null ? "" : message);
      messageLabel.setWrapText(true);
      messageLabel.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
      messageLabel.setAlignment(Pos.CENTER);
      messageLabel.setMaxWidth(330);
      messageLabel.getStyleClass().add("loading-dialog-message");

      ProgressIndicator spinner = new ProgressIndicator(ProgressIndicator.INDETERMINATE_PROGRESS);
      spinner.setPrefSize(48, 48);
      spinner.getStyleClass().add("loading-dialog-spinner");

      VBox card = new VBox(24, logo, messageLabel, spinner);
      card.setAlignment(Pos.CENTER);
      card.setPadding(new Insets(28, 34, 34, 34));
      card.setPrefSize(380, 320);
      card.getStyleClass().add("loading-dialog-card");

      Scene scene = new Scene(card, 380, 320);
      scene.setFill(javafx.scene.paint.Color.TRANSPARENT);
      URL stylesheet = LoadingDialog.class.getResource("/styles/other.css");
      if (stylesheet != null) scene.getStylesheets().add(stylesheet.toExternalForm());
      stage.setScene(scene);
      stage.setOnHidden(event -> restoreOwner());
      stage.show();
      stage.setX(owner.getX() + (owner.getWidth() - 380) / 2);
      stage.setY(owner.getY() + (owner.getHeight() - 320) / 2);
   }

   public void setMessage(String message) {
      if (messageLabel != null) messageLabel.setText(message == null ? "" : message);
   }

   public void close() {
      if (stage != null) {
         Stage closingStage = stage;
         stage = null;
         closingStage.close();
      }
      restoreOwner();
   }

   private void restoreOwner() {
      if (blurredRoot != null) blurredRoot.setEffect(previousEffect);
      blurredRoot = null;
      previousEffect = null;
      messageLabel = null;
   }

   private FXSVGCanvas loadMattLogo() {
      URL logoResource = LoadingDialog.class.getResource("/images/matt-logo-1.svg");
      if (logoResource == null) throw new IllegalStateException("Matt logo resource not found");
      SVGDocument document = new SVGLoader().load(logoResource);
      if (document == null) throw new IllegalStateException("JSVG returned no document for the Matt logo");
      FXSVGCanvas logo = new FXSVGCanvas();
      logo.setRenderBackend(FXSVGCanvas.RenderBackend.AWT);
      logo.setDocument(document);
      logo.setShowTransparentPattern(false);
      return logo;
   }
}
