-- ============================================================================
-- V069: Unit analytics layout on the account (story 9.2.24)
-- ============================================================================
-- The layouts column also keeps the widget order and the hidden widgets of the
-- unit analytics page. Only the column comment changes: the JSON shape and the
-- validation in the service stay as they are.
-- ============================================================================

COMMENT ON COLUMN dashboard_preferences.layouts IS
    'Per dashboard (MY_AWARDS, HALL_OF_FAME, COMMAND_CENTRE, UNIT_ANALYTICS): {"order": [widget...], '
    '"hidden": [widget...]}; a missing dashboard keeps its default';
