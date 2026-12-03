package ua.edu.chnu.awards.document.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.edu.chnu.awards.award.controller.AwardPermissionConstants;
import ua.edu.chnu.awards.document.dto.DocumentCheckResponse;
import ua.edu.chnu.awards.document.dto.FieldFlags;
import ua.edu.chnu.awards.document.dto.FieldFlagsRequest;
import ua.edu.chnu.awards.document.service.DocumentCheckView;
import ua.edu.chnu.awards.document.service.FieldFlagging;

import lombok.RequiredArgsConstructor;

/**
 * The document check of an award in the review pane and the reviewer's marks on read fields (story 3.3.4).
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DocumentCheckController {

    private final DocumentCheckView view;
    private final FieldFlagging flagging;

    /**
     * Compares an award the caller may read with what its certificates and diplomas read.
     *
     * @param id the award
     * @return the check per field, without the recognised text
     */
    @GetMapping("/awards/{id}/document-check")
    @PreAuthorize(AwardPermissionConstants.CAN_READ_OWN)
    public DocumentCheckResponse check(@PathVariable long id) {
        return view.of(id);
    }

    /**
     * Replaces the marks on the fields a document read wrong.
     *
     * @param id   the document
     * @param body the fields read wrong
     * @return the document's flagged fields
     */
    @PutMapping("/documents/{id}/field-flags")
    @PreAuthorize(AwardPermissionConstants.CAN_READ_OWN)
    public FieldFlags flags(@PathVariable long id, @RequestBody(required = false) FieldFlagsRequest body) {
        return flagging.update(id, body);
    }
}
