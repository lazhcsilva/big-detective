package br.com.bugdetective.stacktrace.infrastructure.config;

import br.com.bugdetective.stacktrace.application.ProjectFrameClassifiers;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(FrameClassificationConfiguration.Settings.class)
public class FrameClassificationConfiguration {
    @ConfigurationProperties("bugdetective.classification")
    public record Settings(Map<UUID, List<String>> projects) {
        @Override
        public String toString() {
            return "Settings[projects=" + (projects == null ? 0 : projects.size()) + "]";
        }
    }

    @Bean
    ProjectFrameClassifiers projectFrameClassifiers(Settings settings) {
        return new ProjectFrameClassifiers(settings.projects() == null ? Map.of() : settings.projects());
    }
}
