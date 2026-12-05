package ua.edu.chnu.awards.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class RecipientNameUtilsTest {

    @Test
    void ac42_a_declined_surname_names_the_recipient() {
        assertThat(RecipientNameUtils.named("Петренко", List.of("Нагороджується ПЕТРЕНКА Анастасію"))).contains(true);
        assertThat(RecipientNameUtils.named("Ковальчук", List.of("вручено Ковальчуку І. В."))).contains(true);
    }

    @Test
    void ac42_the_stem_must_start_a_word() {
        assertThat(RecipientNameUtils.named("Ленко", List.of("Голенко Марія"))).contains(false);
        assertThat(RecipientNameUtils.named("Ленко", List.of("пані Ленко"))).contains(true);
    }

    @Test
    void ac42_another_name_answers_false_and_no_text_answers_empty() {
        assertThat(RecipientNameUtils.named("Петренко", List.of("Нагороджується Іваненко"))).contains(false);
        assertThat(RecipientNameUtils.named("Петренко", Arrays.asList(null, " "))).isEmpty();
        assertThat(RecipientNameUtils.named(null, List.of("Петренко"))).isEmpty();
    }

    @Test
    void ac42_the_stem_keeps_at_least_four_letters() {
        assertThat(RecipientNameUtils.stem("петренко")).isEqualTo("петрен");
        assertThat(RecipientNameUtils.stem("ленко")).isEqualTo("ленк");
        assertThat(RecipientNameUtils.stem("лі")).isEqualTo("лі");
    }
}
