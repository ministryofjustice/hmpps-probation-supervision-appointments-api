package uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.message

import com.fasterxml.jackson.databind.ObjectMapper
import io.awspring.cloud.sqs.annotation.SqsListener
import io.sentry.Sentry
import org.slf4j.LoggerFactory
import org.springframework.messaging.handler.annotation.Header
import org.springframework.stereotype.Service
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.service.TelemetryService
import uk.gov.justice.hmpps.sqs.HmppsQueueService

// Placeholder for the queue ID used by the Outlook Calendar Event listener
private const val QUEUE_ID = "outlookcalendarevent"

// Follows NotifyStatusListener
private const val FALLBACK_MAX_RECEIVE_COUNT = 3

@Service
class OutlookCalendarEventListener(
  private val handler: OutlookCalendarEventHandler,
  private val objectMapper: ObjectMapper,
  private val telemetryService: TelemetryService,
  private val hmppsQueueService: HmppsQueueService,
) {
  companion object {
    private val log = LoggerFactory.getLogger(this::class.java)
  }

  @SqsListener(QUEUE_ID, factory = "hmppsQueueContainerFactoryProxy")
  fun handleCalendarEvent(
    rawSnsEnvelope: String,
    @Header("Sqs_Msa_ApproximateReceiveCount") receiveCount: Int,
  ) {
    try {
      val messageJson = objectMapper.readTree(rawSnsEnvelope).get("Message").asText()
      val event = objectMapper.readValue(messageJson, HmppsDomainEvent::class.java)
      telemetryService.trackEvent(
        "OutlookCalendarEventMessageReceived",
        mapOf("eventType" to event.eventType),
      )
      handler.handle(event)
    } catch (e: Exception) {
      val maxReceiveCount = hmppsQueueService.findByQueueId(QUEUE_ID)?.maxReceiveCount ?: FALLBACK_MAX_RECEIVE_COUNT
      if (receiveCount >= maxReceiveCount) {
        telemetryService.trackException(e)
        Sentry.captureException(e)
      } else {
        log.warn("Error handling outlook calendar event message, attempt {}/{}", receiveCount, maxReceiveCount, e)
      }

      throw e // rethrow: SQS redelivers per the queue's redrive policy, or DLQs on the final attempt
    }
  }
}