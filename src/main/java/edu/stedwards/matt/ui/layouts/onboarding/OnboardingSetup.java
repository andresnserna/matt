package edu.stedwards.matt.ui.layouts.onboarding;

import edu.stedwards.matt.ui.layouts.other.SettingsLayout;

/** Onboarding step for selecting Ollama and download preferences. */
public class OnboardingSetup extends SettingsLayout {

   public OnboardingSetup() {
      super(true);
   }

   @Override
   protected void onboardingSettingsSaved() {
      if (getScene() != null) {
         getScene().setRoot(new OnboardingUploadStep());
      }
   }
}
