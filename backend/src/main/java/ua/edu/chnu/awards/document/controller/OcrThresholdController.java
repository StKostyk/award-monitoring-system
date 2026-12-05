package ua.edu.chnu.awards.document.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.edu.chnu.awards.award.controller.AwardPermissionConstants;
import ua.edu.chnu.awards.document.dto.OcrRiskBound;
import ua.edu.chnu.awards.document.dto.OcrRiskThreshold;
import ua.edu.chnu.awards.document.service.RiskThresholds;

import lombok.RequiredArgsConstructor;

/**
 * The document check threshold and its error guarantee (story 3.4.5, AC-5.5).
 */
@RestController
@RequestMapping("/api/v1/ocr/thresholds")
@RequiredArgsConstructor
public class OcrThresholdController {

    private static final String CAN_CONFIGURE = "@access.require('system:configure')";

    private final RiskThresholds thresholds;

    /**
     * The threshold in force with its source and the tested curve, for the system administrator.
     *
     * @return the threshold
     */
    @GetMapping
    @PreAuthorize(CAN_CONFIGURE)
    public OcrRiskThreshold current() {
        return thresholds.current();
    }

    /**
     * The bound a reviewer sees before approving matching awards together.
     *
     * @return the bound and whether it holds now
     */
    @GetMapping("/bound")
    @PreAuthorize(AwardPermissionConstants.CAN_REVIEW)
    public OcrRiskBound bound() {
        return thresholds.bound();
    }
}
