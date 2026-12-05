package ua.edu.chnu.awards.user.controller;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ua.edu.chnu.awards.authz.AccessScope;
import ua.edu.chnu.awards.user.dto.DashboardPreferences;
import ua.edu.chnu.awards.user.service.DashboardPreferenceService;

import lombok.RequiredArgsConstructor;

/**
 * The caller's colour scheme and dashboard layouts.
 */
@RestController
@RequestMapping("/api/v1/users/me/dashboard-preferences")
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class DashboardPreferenceController {

    private final DashboardPreferenceService preferences;
    private final AccessScope access;

    /**
     * The scheme and the layouts; the system scheme and the defaults until a choice was saved.
     *
     * @return the choice
     */
    @GetMapping
    public ResponseEntity<DashboardPreferences> get() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(preferences.preferences(access.callerId()));
    }

    /**
     * Replaces the whole choice.
     *
     * @param request the scheme and the layouts
     * @return the stored choice
     */
    @PutMapping
    public ResponseEntity<DashboardPreferences> update(@RequestBody DashboardPreferences request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(preferences.update(access.callerId(), request));
    }

    /**
     * Changes only the scheme or the dashboards the request names and keeps the rest.
     *
     * @param request the scheme or none, and the layouts to replace (null to restore a default)
     * @return the stored choice after the change
     */
    @PatchMapping
    public ResponseEntity<DashboardPreferences> change(@RequestBody DashboardPreferences request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .body(preferences.change(access.callerId(), request));
    }
}
