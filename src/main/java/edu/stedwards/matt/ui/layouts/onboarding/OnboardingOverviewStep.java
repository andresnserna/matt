package edu.stedwards.matt.ui.layouts.onboarding;

import java.util.List;

import edu.stedwards.matt.models.entity.AwardsCerts;
import edu.stedwards.matt.models.entity.Education;
import edu.stedwards.matt.models.entity.Experience;
import edu.stedwards.matt.models.entity.Projects;
import edu.stedwards.matt.models.entity.Skill;
import edu.stedwards.matt.models.entity.Websites;
import edu.stedwards.matt.services.OnboardingService;
import edu.stedwards.matt.services.ProfileService;
import edu.stedwards.matt.services.UserService;
import edu.stedwards.matt.models.OnboardingSession;
import edu.stedwards.matt.ui.TextStyles;
import edu.stedwards.matt.ui.interaction.Buttons;
import edu.stedwards.matt.ui.interaction.Inputs;
import edu.stedwards.matt.ui.interaction.VisualElements;
import edu.stedwards.matt.ui.labels.OnboardingScreenText;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javax.swing.JOptionPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextFlow;

/** Read-only overview of the data collected in the editable onboarding steps. */
public class OnboardingOverviewStep extends BorderPane {

   // Data lists
   private final ObservableList<Education> education;
   private final ObservableList<Experience> experiences;
   private final ObservableList<Projects> projects;
   private final ObservableList<Skill> skills;
   private final ObservableList<AwardsCerts> awards;
   private final ObservableList<Websites> websites;
   public static final String PROJ_LABEL_URL = "Project URL";

   // Edit actions
   private final Runnable editEducation;
   private final Runnable editExperiences;
   private final Runnable editProjects;
   private final Runnable editSkills;
   private final Runnable editAwards;
   private final Runnable editWebsites;

   public OnboardingOverviewStep() {
      this(null, null, null, null, null, null, null, null, null, null, null, null);
   }

   public OnboardingOverviewStep(
         ObservableList<Education> education,
         ObservableList<Experience> experiences,
         ObservableList<Projects> projects,
         ObservableList<Skill> skills,
         ObservableList<AwardsCerts> awards,
         ObservableList<Websites> websites,
         Runnable editEducation,
         Runnable editExperiences,
         Runnable editProjects,
         Runnable editSkills,
         Runnable editAwards,
         Runnable editWebsites) {
             
      this.education = education;
      this.experiences = experiences;
      this.projects = projects;
      this.skills = skills;
      this.awards = awards;
      this.websites = websites;

      this.editEducation = editEducation;
      this.editExperiences = editExperiences;
      this.editProjects = editProjects;
      this.editSkills = editSkills;
      this.editAwards = editAwards;
      this.editWebsites = editWebsites;

      getStyleClass().addAll("wizard-background", "screen-padding");
      TextFlow title = TextStyles.buildTitle(OnboardingScreenText.FIN_TITLE, "onboarding-wizard-title");
      setTop(title);

      // Wire the "Next" / "Submit" button to handleNext()
      HBox bottomBar = new Buttons().buildNextButton();
      if (!bottomBar.getChildren().isEmpty() && bottomBar.getChildren().get(0) instanceof Button) {
          Button nextButton = (Button) bottomBar.getChildren().get(0);
          nextButton.setOnAction(event -> handleNext());
      }
      setBottom(bottomBar);

      // Build the UI for the first time
      populateOverviewCards();
   }

   /** Clears and rebuilds the overview UI to ensure any recent edits are displayed. */
   public void populateOverviewCards() {
      Node scrollContent = VisualElements.wizardScrollable(buildAllInfoContainers(
            education, experiences, projects, skills, awards, websites,
            editEducation, editExperiences, editProjects, editSkills, editAwards, editWebsites));
            
      setCenter(scrollContent);
      BorderPane.setMargin(scrollContent, new Insets(0, 0, 24, 0));
   }

   /** Pass data to the backend service, then navigate to Main - Applications - Home. */
   public void handleNext() {
      OnboardingService saveService = new OnboardingService();
      // Onboarding database-write failures are shown in an error dialog and block navigation.
      var user = OnboardingSession.getInstance().getUserProfile();
      System.out.println("[Debug][OnboardingOverviewStep] beforeSave user=" + (user == null ? "null"
            : "userId=" + user.getUserID()
                  + " | userRef=" + System.identityHashCode(user)
                  + " | first=" + user.getFirstName()
                  + " | last=" + user.getLastName()
                  + " | phone=" + user.getPhoneNumber()
                  + " | email=" + user.getEmail()
                  + " | addy1=" + user.getAddressLine1()
                  + " | addy2=" + user.getAddressLine2()
                  + " | city=" + user.getCity()
                  + " | state=" + user.getState()
                  + " | zip=" + user.getZip()));

      if (user == null || user.getUserID() <= 0) {
          VisualElements.showErrorPopup(this, JOptionPane.ERROR_MESSAGE,
                OnboardingScreenText.ERR_MSG_ONBOARDING_SAVE);
          return;
      }
      int userId = user.getUserID();
      user.setOnboarded(true);

      boolean saved;
      try {
          boolean profileSaved = new ProfileService().saveUserProfile(user);
          saved = profileSaved
              && saveService.saveCompleteOnboarding(
                  userId, education, experiences, projects, skills, awards, websites)
              && new UserService().isOnboarded(userId);
      } catch (RuntimeException error) {
          VisualElements.handleErrorPopup(this, error, JOptionPane.ERROR_MESSAGE,
                OnboardingScreenText.ERR_MSG_ONBOARDING_SAVE);
          return;
      }

      System.out.println("[Debug][OnboardingOverviewStep] afterSave saved=" + saved + " | userId=" + userId);

      if (saved) {
          // Navigate to the main app dashboard
          edu.stedwards.matt.ui.layouts.other.MainLayout mainLayout = new edu.stedwards.matt.ui.layouts.other.MainLayout();
          mainLayout.showStep(new edu.stedwards.matt.ui.layouts.application.ApplicationHome());
          getScene().setRoot(mainLayout);
      } else {
          System.err.println("Database save failed. Cannot proceed to dashboard.");
          VisualElements.showErrorPopup(this, JOptionPane.ERROR_MESSAGE,
                OnboardingScreenText.ERR_MSG_ONBOARDING_SAVE);
      }
   }

   private VBox buildAllInfoContainers(
         ObservableList<Education> education,
         ObservableList<Experience> experiences,
         ObservableList<Projects> projects,
         ObservableList<Skill> skills,
         ObservableList<AwardsCerts> awards,
         ObservableList<Websites> websites,
         Runnable editEducation,
         Runnable editExperiences,
         Runnable editProjects,
         Runnable editSkills,
         Runnable editAwards,
         Runnable editWebsites) {
      VBox allInfoContainers = new VBox(20);
      allInfoContainers.setFillWidth(true);
      allInfoContainers.setMaxWidth(Double.MAX_VALUE);
      if (education != null) {
         allInfoContainers.getChildren().addAll(buildViewOnlySections(education,
               (item, number) -> buildEducationCardViewOnly(item, number, editEducation)).getChildren());
      }
      if (experiences != null) {
         allInfoContainers.getChildren().addAll(buildViewOnlySections(experiences,
               (item, number) -> buildExperienceCardViewOnly(item, number, editExperiences)).getChildren());
      }
      if (projects != null) {
         allInfoContainers.getChildren().addAll(buildViewOnlySections(projects,
               (item, number) -> buildProjectsCardViewOnly(item, number, editProjects)).getChildren());
      }
      if (skills != null && !skills.isEmpty()) {
         allInfoContainers.getChildren().add(buildSkillsCardViewOnly(skills, editSkills));
      }
      if (awards != null) {
         allInfoContainers.getChildren().addAll(buildViewOnlySections(awards,
               (item, number) -> buildAwardsCertsCardViewOnly(item, number, editAwards)).getChildren());
      }
      if (websites != null && !websites.isEmpty()) {
         allInfoContainers.getChildren().add(buildWebsitesCardViewOnly(websites, editWebsites));
      }
      return allInfoContainers;
   }

   private <T> VBox buildViewOnlySections(ObservableList<T> items, ViewOnlySectionFactory<T> cardFactory) {
      VBox cards = new VBox(16);
      cards.setFillWidth(true);
      for (int i = 0; i < items.size(); i++) {
         cards.getChildren().add(cardFactory.build(items.get(i), i + 1));
      }
      return cards;
   }

   @FunctionalInterface
   private interface ViewOnlySectionFactory<T> {
      VBox build(T item, int sectionNumber);
   }

   private static VBox buildViewOnlySectionCard(String heading, Node fields, Runnable onEdit) {
      Button edit = Buttons.button(OnboardingScreenText.CONTENT_CARD_EDIT_ICON, event -> {
         if (onEdit != null) {
            onEdit.run();
         }
      }, "experience-icon-button");
      edit.setAccessibleText("Edit " + heading);
      return VisualElements.buildParsedInfoCard(heading, List.of(fields), edit);
   }

   public static VBox buildExperienceCardViewOnly(Experience experience, int sectionNumber, Runnable onEdit) {
      Region spacer = new Region();
      HBox dateRange = new HBox(8,
            value(experience.getStartDate()), new Label("–"), value(experience.getEndDate()));
      HBox firstRow = new HBox(16,
            value(experience.getJobTitle()), value(experience.getCompanyName()), spacer, dateRange);
      firstRow.setAlignment(Pos.CENTER_LEFT);
      HBox.setHgrow(spacer, Priority.ALWAYS);
      VBox content = new VBox(16, firstRow, descriptionValue(experience.getDescription()));
      return buildViewOnlySectionCard(OnboardingScreenText.EXP_CARD_PREFIX + sectionNumber, content, onEdit);
   }

   public static VBox buildProjectsCardViewOnly(Projects project, int sectionNumber, Runnable onEdit) {
      Region spacer = new Region();
      HBox firstRow = new HBox(16,
            value(project.getTitle()), spacer, value(project.getUrl()));
      firstRow.setAlignment(Pos.CENTER_LEFT);
      HBox.setHgrow(spacer, Priority.ALWAYS);

      VBox content = new VBox(16, firstRow, descriptionValue(project.getDescription()));
      return buildViewOnlySectionCard(OnboardingScreenText.PROJ_CARD_PREFIX + sectionNumber, content, onEdit);
   }

   public static VBox buildEducationCardViewOnly(Education education, int sectionNumber, Runnable onEdit) {
      Region firstSpacer = new Region();
      HBox firstRow = new HBox(16,
            value(education.getDegree()), value(education.getInstitution()), firstSpacer,
            value(formatMonthYear(education.getEndDate())));
      firstRow.setAlignment(Pos.CENTER_LEFT);
      HBox.setHgrow(firstSpacer, Priority.ALWAYS);
      Region secondSpacer = new Region();
      HBox secondRow = new HBox(16, secondSpacer, value(education.getGpa()));
      secondRow.setAlignment(Pos.CENTER_LEFT);
      HBox.setHgrow(secondSpacer, Priority.ALWAYS);
      VBox content = new VBox(16, firstRow, secondRow);
      return buildViewOnlySectionCard(OnboardingScreenText.EDU_CARD_PREFIX + sectionNumber, content, onEdit);
   }

   public static VBox buildSkillsCardViewOnly(ObservableList<Skill> skills, Runnable onEdit) {
      FlowPane chips = new FlowPane();
      chips.setHgap(16);
      chips.setVgap(12);
      for (Skill skill : skills) {
         Label chip = value(skill.getSkillName());
         chip.getStyleClass().add("onboarding-chiplet-button");
         chips.getChildren().add(chip);
      }
      return buildViewOnlySectionCard(OnboardingScreenText.SKL_TITLE, chips, onEdit);
   }

   public static VBox buildAwardsCertsCardViewOnly(AwardsCerts award, int sectionNumber, Runnable onEdit) {
      Region spacer = new Region();
      HBox row = new HBox(16,
            value(award.getTitle()), value(award.getIssuer()), spacer,
            value(formatMonthYear(award.getDateIssued())));
      row.setAlignment(Pos.CENTER_LEFT);
      HBox.setHgrow(spacer, Priority.ALWAYS);
      VBox content = new VBox(16, row, value(award.getDescription()));
      return buildViewOnlySectionCard(OnboardingScreenText.AWDCT_CARD_PREFIX + sectionNumber, content, onEdit);
   }

   public static VBox buildWebsitesCardViewOnly(ObservableList<Websites> websites, Runnable onEdit) {
      FlowPane chips = new FlowPane();
      chips.setHgap(16);
      chips.setVgap(12);
      for (Websites website : websites) {
         String platform = Inputs.nullToEmpty(website.getPlatform());
         String url = Inputs.nullToEmpty(website.getUrl());
         Label chip = value(platform.isBlank() ? url : url.isBlank() ? platform : platform + " · " + url);
         chip.getStyleClass().add("onboarding-chiplet-button");
         chips.getChildren().add(chip);
      }
      return buildViewOnlySectionCard(OnboardingScreenText.WEB_TITLE, chips, onEdit);
   }

   private static Label value(String text) {
      Label value = new Label(Inputs.nullToEmpty(text));
      value.getStyleClass().add("onboarding-overview-value");
      return value;
   }

   private static Label descriptionValue(String text) {
      Label description = value(text);
      description.setWrapText(true);
      description.setMaxWidth(Double.MAX_VALUE);
      return description;
   }

   private static String formatMonthYear(String date) {
      if (date == null || date.isBlank()) {
         return "";
      }
      String[] parts = date.trim().split("[/\\-.]", -1);
      if (parts.length == 3) {
         return parts[0].length() == 4 ? parts[1] + "/" + parts[0] : parts[0] + "/" + parts[2];
      }
      if (parts.length == 2) {
         return parts[0].length() == 4 ? parts[1] + "/" + parts[0] : parts[0] + "/" + parts[1];
      }
      return date;
   }
}
