package ua.edu.chnu.awards.analytics.export;

import static ua.edu.chnu.awards.analytics.export.ReportLabels.APPROVED;
import static ua.edu.chnu.awards.analytics.export.ReportLabels.AWARDED_PEOPLE;
import static ua.edu.chnu.awards.analytics.export.ReportLabels.MEMBERS;
import static ua.edu.chnu.awards.analytics.export.ReportLabels.PER_HUNDRED;
import static ua.edu.chnu.awards.analytics.export.ReportLabels.VERIFIED;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import ua.edu.chnu.awards.analytics.dto.TopPerformers;
import ua.edu.chnu.awards.analytics.dto.UnitComparisonRow;
import ua.edu.chnu.awards.analytics.dto.UnitHighlight;
import ua.edu.chnu.awards.organization.dto.OrganizationRef;

/**
 * The rows of the sections that compare departments and name people.
 */
final class UnitReportRowsHelper {

    private static final double SMALLEST_P = 0.001;
    private static final double LARGEST_POSTERIOR = 0.995;
    private static final Set<UnitHighlight.Type> STRENGTHS = EnumSet.of(UnitHighlight.Type.GROWTH,
        UnitHighlight.Type.ABOVE_AVERAGE);

    private UnitReportRowsHelper() {
    }

    static List<UnitReport.Row> departments(List<UnitComparisonRow> units, int firstYear, ReportLabels labels) {
        List<UnitReport.Row> rows = new ArrayList<>();
        for (UnitComparisonRow unit : units) {
            String code = code(unit.unit()) + ".";
            String name = unitName(unit, labels);
            rows.add(UnitReport.Row.count(code + MEMBERS, row(labels, name, MEMBERS), unit.members()));
            rows.add(UnitReport.Row.counts(code + APPROVED, row(labels, name, APPROVED), unit.approved().current(),
                unit.approved().previous()));
            rows.add(UnitReport.Row.count(code + AWARDED_PEOPLE, row(labels, name, AWARDED_PEOPLE),
                unit.awardedPeople()));
            rows.add(UnitReport.Row.figure(code + PER_HUNDRED, row(labels, name, PER_HUNDRED),
                unit.perHundredMembers()));
            rows.add(UnitReport.Row.count(code + VERIFIED, row(labels, name, VERIFIED), unit.verified()));
            String byYear = labels.text("departments.row", name, labels.text("departments.year"));
            for (int i = 0; i < unit.byYear().size(); i++) {
                rows.add(UnitReport.Row.inYear(code + "byYear", byYear, firstYear + i, unit.byYear().get(i)));
            }
        }
        return rows;
    }

    static List<UnitReport.Row> topPerformers(TopPerformers top, ReportLabels labels) {
        if (top.status() == TopPerformers.Status.GROUP_TOO_SMALL) {
            return List.of(UnitReport.Row.text("groupTooSmall", labels.text("top.groupTooSmall")));
        }
        if (top.people().isEmpty()) {
            return List.of(UnitReport.Row.text("empty", labels.text("top.empty")));
        }
        List<UnitReport.Row> rows = new ArrayList<>();
        for (int i = 0; i < top.people().size(); i++) {
            TopPerformers.Person person = top.people().get(i);
            StringBuilder label = new StringBuilder(person.lastName()).append(' ').append(person.firstName());
            if (person.department() != null) {
                label.append(", ").append(labels.name(person.department()));
            }
            if (person.highestLevel() != null) {
                label.append(", ").append(labels.text("top.highest")).append(": ")
                    .append(labels.level(person.highestLevel()));
            }
            rows.add(UnitReport.Row.count(String.valueOf(i + 1), label.toString(), person.count()));
        }
        return rows;
    }

    static List<UnitReport.Row> highlights(List<UnitHighlight> highlights, ReportLabels labels) {
        return highlights.stream().map(highlight -> {
            String type = highlight.type() == UnitHighlight.Type.NO_AWARDS && highlight.previous() == 0
                ? "NO_AWARDS_EVER" : highlight.type().name();
            String kind = labels.text(STRENGTHS.contains(highlight.type()) ? "highlights.strength" : "highlights.gap");
            String text = labels.text("highlights." + type, labels.name(highlight.unit()),
                String.valueOf(highlight.current()), String.valueOf(highlight.previous()),
                evidence(highlight, labels));
            return UnitReport.Row.counts(type, kind + ": " + text, highlight.current(), highlight.previous());
        }).toList();
    }

    /**
     * The figure a highlight rests on, for the {3} argument of its sentence.
     *
     * @param highlight the highlight
     * @param labels    the labels of the report language
     * @return its p-value, its posterior probability, or an empty text
     */
    static String evidence(UnitHighlight highlight, ReportLabels labels) {
        if (highlight.pValue() != null) {
            return highlight.pValue() < SMALLEST_P ? labels.text("evidence.pBelow")
                : labels.text("evidence.p", highlight.pValue());
        }
        if (highlight.posterior() == null) {
            return "";
        }
        return highlight.posterior() >= LARGEST_POSTERIOR ? labels.text("evidence.posteriorAbove")
            : labels.text("evidence.posterior", highlight.posterior());
    }

    private static String row(ReportLabels labels, String unit, String figure) {
        return labels.text("departments.row", unit, labels.figure(figure));
    }

    private static String unitName(UnitComparisonRow unit, ReportLabels labels) {
        if (unit.facultyLevel()) {
            return labels.text("departments.facultyLevel");
        }
        String name = labels.name(unit.unit());
        return unit.active() ? name : labels.text("departments.inactive", name);
    }

    private static String code(OrganizationRef unit) {
        return unit.code() == null || unit.code().isBlank() ? String.valueOf(unit.id()) : unit.code();
    }
}
