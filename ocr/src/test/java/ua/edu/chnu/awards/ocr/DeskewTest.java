package ua.edu.chnu.awards.ocr;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ua.edu.chnu.awards.ocr.fixture.PageFixture;

class DeskewTest {

    private final Deskew deskew = new Deskew();

    @ParameterizedTest
    @ValueSource(doubles = {-15, -10, -3.5, 1, 5, 10, 15})
    void ac11_finds_the_skew_of_a_page_rotated_by_up_to_15_degrees(double degrees) {
        BufferedImage skewed = PageFixture.rotated(PageFixture.lines(1240, 1754, 7), degrees);

        assertThat(deskew.angle(skewed)).isCloseTo(degrees, within(0.5));
    }

    @Test
    void ac11_a_large_page_is_measured_on_a_downscaled_copy_and_rotated_straight() {
        BufferedImage skewed = PageFixture.rotated(PageFixture.lines(2480, 3508, 3), 10);

        double skew = deskew.angle(skewed);
        BufferedImage straight = deskew.rotate(skewed, skew);

        assertThat(skew).isCloseTo(10, within(0.5));
        assertThat(straight.getWidth()).isEqualTo(2480);
        assertThat(deskew.angle(straight)).isZero();
    }

    @Test
    void ac11_a_straight_page_has_no_skew() {
        assertThat(deskew.angle(PageFixture.lines(1240, 1754, 11))).isZero();
    }

    @Test
    void ac11_a_page_skewed_beyond_15_degrees_or_upside_down_is_left_as_it_came() {
        BufferedImage page = PageFixture.lines(1240, 1754, 5);

        assertThat(deskew.angle(PageFixture.rotated(page, 30))).isZero();
        assertThat(deskew.angle(PageFixture.rotated(page, 180))).isZero();
    }

    @Test
    void ac11_a_blank_uniform_or_tiny_page_has_no_skew() {
        assertThat(deskew.angle(PageFixture.blank(800, 1000, 255))).isZero();
        assertThat(deskew.angle(PageFixture.blank(800, 1000, 120))).isZero();
        assertThat(deskew.angle(PageFixture.blank(1, 1, 0))).isZero();
    }

    @Test
    void ac11_rotation_fills_the_uncovered_corners_with_white() {
        BufferedImage straight = deskew.rotate(PageFixture.blank(400, 400, 0), 10);

        assertThat(PageFixture.pixels(straight)[0] & 0xFF).isEqualTo(255);
        assertThat(PageFixture.pixels(straight)[200 * 400 + 200] & 0xFF).isZero();
    }
}
