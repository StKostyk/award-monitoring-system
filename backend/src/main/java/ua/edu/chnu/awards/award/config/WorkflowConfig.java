package ua.edu.chnu.awards.award.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Binds the approval workflow settings, those of people without an account and of the duplicate check.
 */
@Configuration
@EnableConfigurationProperties({WorkflowProperties.class, PeopleProperties.class, AwardImportProperties.class,
    DuplicateProperties.class})
public class WorkflowConfig {
}
