package edu.stedwards.matt.services;

import java.util.List;

import edu.stedwards.matt.dao.AwardsCertsDAO;
import edu.stedwards.matt.dao.EducationDAO;
import edu.stedwards.matt.dao.ExperienceDAO;
import edu.stedwards.matt.dao.ProjectsDAO;
import edu.stedwards.matt.dao.SkillDAO;
import edu.stedwards.matt.dao.UserDAO;
import edu.stedwards.matt.dao.WebsitesDAO;
import edu.stedwards.matt.models.entity.AwardsCerts;
import edu.stedwards.matt.models.entity.Education;
import edu.stedwards.matt.models.entity.Experience;
import edu.stedwards.matt.models.entity.Projects;
import edu.stedwards.matt.models.entity.Skill;
import edu.stedwards.matt.models.entity.User;
import edu.stedwards.matt.models.entity.Websites;

public class OnboardingService {

    /**
     * Persists all onboarding sections for an existing userId and marks the user as onboarded.
     */
    public boolean saveCompleteOnboarding(
            int userId,
            List<Education> education,
            List<Experience> experiences,
            List<Projects> projects,
            List<Skill> skills,
            List<AwardsCerts> awards,
            List<Websites> websites) {

        if (userId <= 0) {
            System.err.println("Invalid userId (" + userId + ") for onboarding save.");
            return false;
        }

        UserDAO userDAO = new UserDAO();
        if (userDAO.getUserById(userId) == null) {
            System.err.println("No user_profile row found for userId=" + userId);
            return false;
        }

        if (education != null) {
            EducationDAO eduDAO = new EducationDAO();
            for (Education edu : education) {
                edu.setUserID(userId);
                eduDAO.save(edu);
            }
        }

        if (experiences != null) {
            ExperienceDAO expDAO = new ExperienceDAO();
            for (Experience exp : experiences) {
                exp.setUserID(userId);
                expDAO.save(exp);
            }
        }

        if (projects != null) {
            ProjectsDAO projDAO = new ProjectsDAO();
            for (Projects proj : projects) {
                proj.setUserID(userId);
                projDAO.save(proj);
            }
        }

        if (skills != null) {
            SkillDAO skillDAO = new SkillDAO();
            for (Skill skill : skills) {
                skill.setUserID(userId);
                skillDAO.save(skill);
            }
        }

        if (awards != null) {
            AwardsCertsDAO awardDAO = new AwardsCertsDAO();
            for (AwardsCerts award : awards) {
                award.setUserID(userId);
                awardDAO.save(award);
            }
        }

        if (websites != null) {
            WebsitesDAO webDAO = new WebsitesDAO();
            for (Websites web : websites) {
                web.setUserID(userId);
                webDAO.save(web);
            }
        }

        return userDAO.markOnboarded(userId);
    }

    /**
     * Convenience overload that creates a new user record if needed before saving sections.
     */
    public boolean saveCompleteOnboarding(
            User user,
            List<Education> education,
            List<Experience> experiences,
            List<Projects> projects,
            List<Skill> skills,
            List<AwardsCerts> awards,
            List<Websites> websites) {

        UserDAO userDAO = new UserDAO();
        User targetUser = (user != null) ? user : new User();
        targetUser.setOnboarded(true);

        int userId = targetUser.getUserID();
        if (userId > 0 && userDAO.getUserById(userId) != null) {
            if (!userDAO.updateUserProfile(targetUser)) {
                return false;
            }
        } else {
            userId = userDAO.saveAndGetId(targetUser);
            if (userId <= 0) {
                return false;
            }
        }

        return saveCompleteOnboarding(userId, education, experiences, projects, skills, awards, websites);
    }
}
