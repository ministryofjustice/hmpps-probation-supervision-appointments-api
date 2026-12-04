package uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.message

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

@Component
class OutlookCalendarEventHandler {
  companion object {
    private val log = LoggerFactory.getLogger(this::class.java)
  }

  fun handle(event: HmppsDomainEvent) {
    // TODO: Implement in next subtask:
    //  1. Extract supervisionAppointmentUrn and Outlook request details from event.additionalInformation
    //  2. Check OutlookCalendarEventMapping 
    //  3. Create the Outlook calendar event 
    log.info("Received Outlook calendar event {}", event.eventType)
  }
}