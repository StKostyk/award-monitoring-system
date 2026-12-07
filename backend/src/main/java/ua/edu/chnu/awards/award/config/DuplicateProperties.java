package ua.edu.chnu.awards.award.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The probabilistic duplicate check (story 3.4.6, AC-6.2, AC-6.3).
 *
 * @param minPairs    the candidate pairs needed before the weekly fit replaces the shipped parameters
 * @param probability the duplicate probability from which a pair is a possible duplicate
 */
@ConfigurationProperties(prefix = "app.duplicates")
public record DuplicateProperties(@DefaultValue("10000") int minPairs,
                                  @DefaultValue("0.5") double probability) {
}
