package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import ua.edu.chnu.awards.ocr.fixture.PageFixture;

class ContrastStretchTest {

    private final ContrastStretch contrast = new ContrastStretch();

    @Test
    void ac12_a_narrow_gray_range_is_stretched_to_the_full_range() {
        BufferedImage page = PageFixture.faded(PageFixture.lines(600, 800, 1), 110, 190);

        boolean changed = contrast.apply(page);

        assertThat(changed).isTrue();
        assertThat(range(page)).containsExactly(0, 255);
    }

    @Test
    void ac12_a_page_already_using_the_full_range_is_unchanged() {
        BufferedImage page = PageFixture.lines(600, 800, 2);
        byte[] before = PageFixture.pixels(page).clone();

        assertThat(contrast.apply(page)).isFalse();
        assertThat(PageFixture.pixels(page)).isEqualTo(before);
    }

    @Test
    void ac12_a_uniform_page_is_unchanged() {
        BufferedImage page = PageFixture.blank(300, 300, 140);

        assertThat(contrast.apply(page)).isFalse();
        assertThat(range(page)).containsExactly(140, 140);
    }

    private static int[] range(BufferedImage page) {
        int min = 255;
        int max = 0;
        for (byte pixel : PageFixture.pixels(page)) {
            min = Math.min(min, pixel & 0xFF);
            max = Math.max(max, pixel & 0xFF);
        }
        return new int[] {min, max};
    }
}
