CREATE TABLE outlook_calendar_event_mapping
(
    supervision_appointment_urn TEXT PRIMARY KEY,
    recipients                  TEXT                     NOT NULL,
    subject                     TEXT                     NOT NULL,
    message                     TEXT                     NOT NULL,
    start_date_time             TIMESTAMP WITH TIME ZONE NOT NULL,
    duration_in_minutes         BIGINT                   NOT NULL,
    processed                   BOOLEAN                  NOT NULL DEFAULT FALSE,
    created_at                  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at                  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_outlook_req_urn_not_blank CHECK (length(trim(supervision_appointment_urn)) > 0)
);