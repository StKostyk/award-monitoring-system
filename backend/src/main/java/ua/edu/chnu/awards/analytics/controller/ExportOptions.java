package ua.edu.chnu.awards.analytics.controller;

/**
 * The file options of a unit export as the query sends them.
 *
 * @param format {@code csv}, {@code xlsx} or {@code pdf}, or null for the default
 * @param lang   the language of the labels, {@code uk} or {@code en}; {@code uk} when absent
 */
public record ExportOptions(String format, String lang) {
}
