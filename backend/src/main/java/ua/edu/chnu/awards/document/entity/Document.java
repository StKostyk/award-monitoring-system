package ua.edu.chnu.awards.document.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import ua.edu.chnu.awards.award.entity.Award;
import ua.edu.chnu.awards.user.entity.User;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * A file attached to an award: metadata here, content in the object storage under {@link #getStorageKey()}.
 */
@Entity
@Table(name = "documents")
@SuppressWarnings("PMD.TooManyFields")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@ToString(exclude = {"award", "uploadedBy", "parsedMetadata"})
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "document_id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "award_id", nullable = false, updatable = false)
    private Award award;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Enumerated(EnumType.STRING)
    @Column(name = "file_type", nullable = false, length = 50)
    private DocumentFormat format;

    @Column(name = "mime_type", length = 100)
    private String mimeType;

    @Column(name = "file_size", nullable = false)
    private long size;

    @Column(name = "storage_bucket", nullable = false, length = 100)
    private String storageBucket;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(name = "checksum_sha256", length = 64)
    private String checksum;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", nullable = false, length = 30)
    private DocumentType type;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "shown_to_colleagues", nullable = false)
    private boolean shownToColleagues;

    @Column(name = "audit_sample", nullable = false, updatable = false)
    private boolean auditSample;

    @CreationTimestamp
    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private Instant uploadedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "uploaded_by", nullable = false, updatable = false)
    private User uploadedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 20)
    @Builder.Default
    private DocumentProcessingStatus processingStatus = DocumentProcessingStatus.SKIPPED;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "confidence_score", precision = 5, scale = 4)
    private BigDecimal confidenceScore;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "parsed_metadata")
    @Getter(AccessLevel.NONE)
    private Map<String, Object> parsedMetadata;

    /**
     * Records the owner's choice to show the document to colleagues.
     *
     * @param shown true to show it on the shared award
     */
    public void showToColleagues(boolean shown) {
        shownToColleagues = shown;
    }

    /**
     * Records that a reviewer checked the read document against its award and approved it as verified.
     *
     * @return true when the status changed: only a reading that completed or needs review becomes verified
     */
    public boolean verify() {
        if (processingStatus != DocumentProcessingStatus.COMPLETED
            && processingStatus != DocumentProcessingStatus.MANUAL_REVIEW) {
            return false;
        }
        processingStatus = DocumentProcessingStatus.VERIFIED;
        return true;
    }

    /**
     * The metadata of the reading: engine, source, attempts, pages, time, recognised text and fields.
     *
     * @return a read-only view, empty before the first attempt
     */
    public Map<String, Object> getParsedMetadata() {
        return parsedMetadata == null ? Map.of() : Collections.unmodifiableMap(parsedMetadata);
    }

    /**
     * Starts a reading attempt.
     *
     * @param metadata the metadata with the attempt count
     */
    public void startReading(Map<String, Object> metadata) {
        processingStatus = DocumentProcessingStatus.PROCESSING;
        parsedMetadata = new LinkedHashMap<>(metadata);
    }

    /**
     * Stores the outcome of a reading.
     *
     * @param status     {@link DocumentProcessingStatus#COMPLETED}, {@link DocumentProcessingStatus#MANUAL_REVIEW}
     *                   or {@link DocumentProcessingStatus#FAILED}
     * @param confidence the confidence, null for a failure
     * @param metadata   what the engine returned
     * @param at         when the reading finished
     */
    public void finishReading(DocumentProcessingStatus status, BigDecimal confidence, Map<String, Object> metadata,
                              Instant at) {
        processingStatus = status;
        confidenceScore = confidence;
        parsedMetadata = new LinkedHashMap<>(metadata);
        processedAt = at;
    }

    /**
     * Adds one entry to the metadata of the reading, keeping the rest.
     *
     * @param key   the key
     * @param value the value
     */
    public void addToMetadata(String key, Object value) {
        Map<String, Object> metadata = parsedMetadata == null ? new LinkedHashMap<>()
            : new LinkedHashMap<>(parsedMetadata);
        metadata.put(key, value);
        parsedMetadata = metadata;
    }

    /**
     * Whether a signed-in colleague may open the document: it is shown and its award is shared with colleagues.
     *
     * @return true when open to colleagues
     */
    public boolean isOpenToColleagues() {
        return shownToColleagues && award.isSharedWithColleagues();
    }
}
