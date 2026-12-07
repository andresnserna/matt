/**
 * Architecture layer: view
 * JavaFX layout for the login screen.
 */
package edu.stedwards.matt.ui.layouts.other;

import javafx.event.ActionEvent;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import edu.stedwards.matt.dao.UserDAO;
import edu.stedwards.matt.models.OnboardingSession;
import edu.stedwards.matt.models.entity.User;
import edu.stedwards.matt.services.UserService;
import edu.stedwards.matt.ui.layouts.onboarding.OnboardingWelcome;
import edu.stedwards.matt.ui.interaction.VisualElements;

/**
 * Builds the login layout for user sign-in and authentication entry.
 * This layout is created by the app flow when navigation reaches the login view,
 * and it is handed to a BaseWindow to display in a stage.
 * It is not responsible for validating credentials against the database directly;
 * that belongs to the service and DAO layers.
 */
public class LoginLayout extends VBox {
    
    private final Label errorLabel = new Label();
    private boolean rememberMe = false;

    public LoginLayout() {
        setSpacing(12);
        setAlignment(Pos.CENTER);
        getStyleClass().add("login-background");

        errorLabel.setStyle("-fx-text-fill: #d32f2f; -fx-font-weight: bold;");

        // Pass extracted credentials to handleLogin, signup click to handleSignup, and Remember Me toggle to handleRememberMe
        getChildren().add(VisualElements.buildLoginBox(
            (username, password) -> handleLogin(username, password),
            event -> handleSignup(event),
            this::handleRememberMe,
            342, 206, 246
        ));

        getChildren().add(errorLabel);
    }

    /** Tracks the Remember Me checkbox state so it can be persisted on successful login. */
    public void handleRememberMe(boolean selected) {
        this.rememberMe = selected;
    }

    /** Log the user in and start an app session with that user's data from the database. */
    public void handleLogin(String username, String password) {
        errorLabel.setText("");
        
        UserService userService = new UserService();
        User user = userService.authenticate(username, password);

        if (user != null) {
            new UserDAO().setRememberMe(user.getUserID(), rememberMe);
            OnboardingSession.getInstance().setUserProfile(user);
            if (!userService.isOnboarded(user.getUserID())) {
                getScene().setRoot(new OnboardingWelcome());
                return;
            }

            MainLayout mainLayout = new MainLayout();
            mainLayout.showStep(new edu.stedwards.matt.ui.layouts.application.ApplicationHome());
            getScene().setRoot(mainLayout);
        } else {
            // 3. Failure: notify the user on the UI
            errorLabel.setText("Invalid username or password.");
        }
    }

    /** Open the sign-up popup dialog. */
    public void handleSignup(ActionEvent event) {
        VisualElements.showSignupDialog(event);
    }
}
