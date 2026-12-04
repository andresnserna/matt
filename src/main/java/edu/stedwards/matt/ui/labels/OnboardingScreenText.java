package edu.stedwards.matt.ui.labels;

import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid;

public class OnboardingScreenText {
   public static final String ERR_MSG_RESUME_READ = "We couldn't read your résumé. Please try again or continue with manual entry.";
   public static final String ERR_MSG_RESUME_CHOOSER = "The résumé file chooser could not be opened.";
   public static final String ERR_MSG_ONBOARDING_SAVE = "Your onboarding information could not be saved.";
   public static final String ERR_MSG_INVALID_EMAIL = "Please enter a valid email address (e.g., name@domain.com).";
   // GLOBAL
   public static final String CONFIRM_MESSAGE_1 = "Does this all look right? Click on a field to edit it.";
   public static final String PLACEHOLDER_TITLE = "PLACEHOLDER";
   public static final String PLACEHOLDER_MESSAGE = "This is placeholder text for the screen this text is in. the actual content will differ.";
   public static final FontAwesomeSolid CONTENT_CARD_ADD_ICON = FontAwesomeSolid.PLUS;
   public static final FontAwesomeSolid CONTENT_CARD_DELETE_ICON = FontAwesomeSolid.TRASH;
   public static final FontAwesomeSolid CONTENT_CARD_EDIT_ICON = FontAwesomeSolid.PEN;
   public static final FontAwesomeSolid ATTACHED_FILE_ICON = FontAwesomeSolid.PAPERCLIP;
   public static final FontAwesomeSolid TRY_AGAIN_ICON = FontAwesomeSolid.SYNC;

   // Button Labels
   public static final String BUTTON_NEXT = "Next";
   public static final String BUTTON_BACK = "Back";
   public static final String UPLOAD_BUTTON = "Upload";
   public static final String UPLOAD_BUTTON_SUBTITLE = "Supported Format: .docx .pdf .txt .rtf";
   public static final FontAwesomeSolid BUTTON_NEXT_ICON = FontAwesomeSolid.CHEVRON_RIGHT;
   public static final FontAwesomeSolid BUTTON_BACK_ICON = FontAwesomeSolid.CHEVRON_LEFT;
   public static final FontAwesomeSolid BUTTON_FINISH_ICON = FontAwesomeSolid.CHEVRON_RIGHT;
   public static final FontAwesomeSolid RESUME_UPLOAD_ICON = FontAwesomeSolid.UPLOAD;

   // onboarding - welcome
   public static final String WELC_TITLE = "Welcome to ";
   public static final String WELC_MESSAGE = "Let's get you setup so you can start generating application materials. Have your resume file ready and make sure Ollama is installed on this device.";

   // onboarding - setup
   public static final String SETUP_MODEL_HEADING = "Select which language model to use for generating application materials.";
   public static final String SETUP_DOWNLOADS_HEADING = "Specify the download location for application materials.";

   // onboarding - resume upload
   public static final String UPLOAD_TITLE = "Upload Your Résumé";
   public static final String UPLOAD_MESSAGE_1 = "Upload your resume here, we'll go through and fill in the fields you've already written.";
   public static final String UPLOAD_API_KEY_PLACEHOLDER = "XXXXX - XXXXX - XXXXX - XXXXX";
   public static final String UPLOAD_MESSAGE_2 = "Got your Ollama API Key ready? Enter it here, or later in settings.";

   // onboarding - personal info
   public static final String PI_TITLE = "Personal Information";
   public static final String PI_LABEL_FIRST = "First";
   public static final String PI_LABEL_LAST = "Last";
   public static final String LABEL_FIRST_PLACEHOLDER = "Jane";
   public static final String LABEL_LAST_PLACEHOLDER = "Doe";

   public static final String PI_LABEL_ADDY1 = "Address Line 1";
   public static final String PI_LABEL_ADDY2 = "Address Line 2";
   public static final String PI_LABEL_CITY = "City";
   public static final String PI_LABEL_STATE = "State";
   public static final String PI_LABEL_ZIP = "ZIP Code";
   public static final String LABEL_ADDY1_PLACEHOLDER = "123 Main St";
   public static final String LABEL_ADDY2_PLACEHOLDER = "Apt 512";
   public static final String LABEL_CITY_PLACEHOLDER = "Austin";
   public static final String LABEL_STATE_PLACEHOLDER = "TX";
   public static final String LABEL_ZIP_PLACEHOLDER = "12345";

   public static final String PI_LABEL_PHONE = "Phone";
   public static final String PI_LABEL_EMAIL = "Email";
   public static final String PI_LABEL_SUMMARY = "Professional Summary";
   public static final String LABEL_PHONE_PLACEHOLDER = "123-456-7890";
   public static final String LABEL_EMAIL_PLACEHOLDER = "email@example.com";
   public static final String LABEL_SUMMARY_PLACEHOLDER = "Briefly describe your professional background";
   public static final String PI_EXAMPLE_FIRST = "Matthew";
   public static final String PI_EXAMPLE_LAST = "McConaughey";
   public static final String PI_EXAMPLE_STATE = "\"TX\" or TEXAS";

   // onboarding - education EDU_
   public static final String EDU_TITLE = "Education";
   public static final String EDU_CARD_PREFIX = "Education ";
   public static final String EDU_LABEL_INSTITUTION = "Institution";
   public static final String EDU_LABEL_DEGREE = "Degree";
   public static final String EDU_LABEL_START_DATE = "Start Date";
   public static final String EDU_LABEL_END_DATE = "End Date";
   public static final String EDU_LABEL_GPA = "GPA";
   public static final String EDU_LABEL_GRADUATION = "Graduation";
   public static final String LABEL_INSTITUTION_PLACEHOLDER = "University of Texas at Austin";
   public static final String LABEL_DEGREE_PLACEHOLDER = "B.S. Computer Science";
   public static final String LABEL_DATE_PLACEHOLDER = "MM / DD / YYYY";
   public static final String LABEL_GPA_PLACEHOLDER = "3.8";

   // onboarding - experiance EXP_
   public static final String EXP_TITLE = "Job Experience";
   public static final String EXP_CARD_PREFIX = "Experience ";
   public static final String EXP_LABEL_JOB_TITLE = "Job Title";
   public static final String EXP_LABEL_COMPANY_NAME = "Company Name";
   public static final String EXP_LABEL_START_DATE = "Start Date";
   public static final String EXP_LABEL_END_DATE = "End Date";
   public static final String EXP_LABEL_DESCRIPTION = "Role Description";
   public static final String DATE_MONTH_PLACEHOLDER = "MM";
   public static final String DATE_DAY_PLACEHOLDER = "DD";
   public static final String DATE_YEAR_PLACEHOLDER = "YYYY";
   public static final String LABEL_JOB_TITLE_PLACEHOLDER = "Software Engineer";
   public static final String LABEL_COMPANY_NAME_PLACEHOLDER = "Acme Corporation";
   public static final String LABEL_EXPERIENCE_DESCRIPTION_PLACEHOLDER = "Describe your responsibilities and achievements";
   public static final String LABEL_EXPERIENCE_JOB_TITLE_EXAMPLE = "McConaughey";
   public static final String LABEL_EXPERIENCE_COMPANY_EXAMPLE = "McConaughey";
   public static final String LABEL_EXPERIENCE_DESCRIPTION_EXAMPLE = "What you achieved in this role";

   // onboarding - projects PROJ_
   public static final String PROJ_TITLE = "Projects";
   public static final String PROJ_CARD_PREFIX = "Project ";
   public static final String PROJ_LABEL_TITLE = "Project Name";
   public static final String PROJ_LABEL_ROLE = "Your Role";
   public static final String PROJ_LABEL_LOCATION = "Location";
   public static final String PROJ_LABEL_DESCRIPTION = "Description";
   public static final String PROJ_LABEL_URL = "Project URL";
   public static final String PROJ_LABEL_START_DATE = "Start Date";
   public static final String PROJ_LABEL_END_DATE = "End Date";
   public static final String LABEL_PROJECT_TITLE_PLACEHOLDER = "Portfolio Website";
   public static final String LABEL_PROJECT_DESCRIPTION_PLACEHOLDER = "Briefly describe your project";
   public static final String LABEL_PROJECT_URL_PLACEHOLDER = "https://example.com/project";

   // onboarding - skills SKL_
   public static final String SKL_TITLE = "Skills";
   public static final String SKL_CONFIRM_MESSAGE = "Does this all look right? Click on a skill to delete it.";
   public static final String SKL_ADD_PROMPT = "Enter a new skill...";
   public static final String SKL_ADD_PLACEHOLDER = "Organized";
   // public static final String SKL_LABEL_NAME = "Skill";
   // public static final String SKL_LABEL_PROFICIENCY_LEVEL = "Proficiency Level";
   public static final String LABEL_SKILL_NAME_PLACEHOLDER = "Java";
   // public static final String LABEL_PROFICIENCY_LEVEL_PLACEHOLDER = "Intermediate";
   // public static final String SKL_CARD_PREFIX = "Skill ";

   // onboarding - awards/certs AWDCT
   public static final String AWDCT_TITLE = "Awards/Certifications";
   public static final String AWDCT_CARD_PREFIX = "Award ";
   public static final String AWDCT_LABEL_TITLE = "Award or Certification";
   public static final String AWDCT_LABEL_ISSUER = "Issuer";
   public static final String AWDCT_LABEL_DATE_ISSUED = "Date Issued";
   public static final String AWDCT_LABEL_DESCRIPTION = "Description";
   public static final String LABEL_AWARD_TITLE_PLACEHOLDER = "Dean's List";
   public static final String LABEL_ISSUER_PLACEHOLDER = "St. Edward's University";
   public static final String LABEL_DATE_ISSUED_PLACEHOLDER = "MM / DD / YYYY";
   public static final String LABEL_AWARD_DESCRIPTION_PLACEHOLDER = "Briefly describe the award or certification";

   // onboarding - websites WEB_
   public static final String WEB_TITLE = "Websites";
   public static final String WEB_CONFIRM_MESSAGE = "Does this all look right? Click on a website to delete it.";
   public static final String WEB_ADD_PROMPT = "Enter a new website...";
   public static final String WEB_LABEL_URL = "URL";
   public static final String LABEL_PLATFORM_PLACEHOLDER = "LinkedIn";
   public static final String LABEL_WEBSITE_URL_PLACEHOLDER = "https://www.linkedin.com/in/yourname";

   // onboarding - final overview FIN_
   public static final String FIN_TITLE = "Overview";
   // public static final String FIN_PERSONAL_HEADER = "Personal Information";
   // public static final String FIN_EDUCATION_HEADER = "";
   // public static final String FIN_EXPERIENCE_HEADER= "";
   // public static final String FIN_PROJECTS_HEADER = "";
   // public static final String FIN_SKILLS_HEADER = "";
   // public static final String FIN_AWARDS_CERTS_HEADER = "";
   // public static final String FIN_WEBSITES_HEADER = "";

}
