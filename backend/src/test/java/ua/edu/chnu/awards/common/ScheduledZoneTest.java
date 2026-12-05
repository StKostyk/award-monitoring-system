package ua.edu.chnu.awards.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.ClassUtils;

class ScheduledZoneTest {

    private static final String KYIV = "Europe/Kyiv";

    @Test
    void ac3_every_cron_job_runs_in_kyiv_time() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));
        List<String> cronJobs = new ArrayList<>();
        List<String> otherZone = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("ua.edu.chnu.awards")) {
            Class<?> type = ClassUtils.resolveClassName(candidate.getBeanClassName(), getClass().getClassLoader());
            for (Method method : type.getDeclaredMethods()) {
                Scheduled scheduled = method.getAnnotation(Scheduled.class);
                if (scheduled == null || scheduled.cron().isEmpty()) {
                    continue;
                }
                String job = type.getSimpleName() + "." + method.getName();
                cronJobs.add(job);
                if (!KYIV.equals(scheduled.zone())) {
                    otherZone.add(job);
                }
            }
        }

        assertThat(cronJobs).contains("DocumentSweeper.sweep", "ErasureJob.run", "RetentionJob.run");
        assertThat(otherZone).isEmpty();
    }
}
