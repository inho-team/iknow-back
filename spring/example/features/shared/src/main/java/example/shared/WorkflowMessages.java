package example.shared;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Properties;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

/** 업무 오류의 detail만 번역하며 지원하지 않는 언어에는 영어를 사용한다. */
record WorkflowMessages(Properties english, Properties korean) {
    WorkflowMessages() {
        this(load("en"), load("ko"));
    }

    WorkflowMessages {
        if (english.isEmpty() || !english.stringPropertyNames().equals(korean.stringPropertyNames())) {
            throw new IllegalStateException("Workflow message catalogs must have identical non-empty keys");
        }
        for (String code : english.stringPropertyNames()) {
            if (english.getProperty(code).isBlank() || korean.getProperty(code).isBlank()) {
                throw new IllegalStateException("Empty workflow message for " + code);
            }
        }
    }

    private static Properties load(String language) {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("messages/" + language + ".yml"));
        yaml.afterPropertiesSet();
        return Objects.requireNonNull(yaml.getObject());
    }

    Locale language(@Nullable String header) {
        if (header == null) return Locale.ENGLISH;
        try {
            var ranges = Locale.LanguageRange.parse(header);
            var selected = Locale.lookup(ranges, List.of(Locale.ENGLISH, Locale.KOREAN));
            return selected == null ? Locale.ENGLISH : selected;
        } catch (IllegalArgumentException malformed) {
            return Locale.ENGLISH;
        }
    }

    String detail(Locale locale, WorkflowFailure failure) {
        var catalog = Locale.KOREAN.equals(locale) ? korean : english;
        return catalog.getProperty(failure.code(), failure.error().detail());
    }
}
