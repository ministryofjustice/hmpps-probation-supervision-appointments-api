package uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.integration.api

import com.github.tomakehurst.wiremock.client.WireMock.anyRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlMatching
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.web.server.servlet.WebListenerRegistry
import org.springframework.http.MediaType
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.controller.model.response.EventResponse
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.controller.model.response.SmsResponse
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.integration.IntegrationTestBase
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.integration.wiremock.MsGraphApiExtension.Companion.msGraph
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.integrations.OutlookCalendarEventMappingRepository
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.service.DomainEventService
import uk.gov.service.notify.NotificationClient
import uk.gov.service.notify.SendSmsResponse
import uk.gov.service.notify.Template
import java.util.UUID
import org.mockito.kotlin.any as ktAny

class SaveEventIntegrationTest(
  @Autowired private val webListenerRegistry: WebListenerRegistry,
  @Autowired private val outlookCalendarEventMappingRepository: OutlookCalendarEventMappingRepository,
) : IntegrationTestBase() {

  @MockitoBean
  lateinit var notificationTestClient: NotificationClient
  lateinit var templateId: String
  lateinit var notificationId: String

  @MockitoSpyBean
  lateinit var domainEventService: DomainEventService

  @BeforeEach
  fun setup() {
    templateId = "7a3c8a69-30fb-4361-8a3b-125be59aeddf"
    notificationId = UUID.randomUUID().toString()

    whenever(notificationTestClient.getTemplateById(templateId)).thenReturn(
      Template(
        """
        {
          "id": "$templateId",
          "name": "Appointment reminder - abc",
          "type": "sms",
          "created_at": "2024-01-01T10:00:00Z",
          "updated_at": null,
          "version": 1,
          "body": "Reminder: Dear ((FIRST_NAME)). Appointment on ((APPOINTMENT_DATE)) at ((APPOINTMENT_TIME)).",
          "subject": null,
          "letter_contact_block": null,
          "personalisation": null
        }
        """.trimIndent(),
      ),
    )

    whenever(notificationTestClient.sendSms(any(), any(), any(), any())).thenReturn(
      SendSmsResponse(
        """
        {
          "id": "$notificationId",
          "reference": "X123456",
          "content": {
            "body": "Reminder: Dear John Doe. Appointment on Saturday 16 September at 10am.",
            "from_number": "447700900000"
          },
          "uri": "https://api.notifications.service.gov.uk/v2/notifications/$notificationId",
          "template": {
            "id": "$templateId",
            "version": 1,
            "uri": "https://api.notifications.service.gov.uk/v2/templates/$templateId"
          }
        }
        """.trimIndent(),
      ),
    )
  }

  @Test
  fun `unauthorized status returned`() {
    webTestClient.post().uri("/calendar/event")
      .exchange()
      .expectStatus().isUnauthorized
  }

  @Test
  fun `test successful creation of event with outlook id`() {
    runTest(
      start = "2044-09-16T10:00:00Z",
      end = "2044-09-16T10:30:00Z",
      outlookId = "mock-event-id-123",
      supervisionAppointmentUrn =
      "urn:uk:gov:hmpps:manage-supervision-service:appointment:8afbd895-c8e7-4a49-8eaa-3149243e7932",

      expected = EventResponse(
        "mock-event-id-123",
        "3 Way Meeting (Non NS) with Jon Smith",
        "2044-09-16T10:00:00Z",
        "2044-09-16T10:30:00Z",
        listOf("test@test.com"),
        smsResponse = SmsResponse(
          englishNotificationId = UUID.fromString(notificationId),
          welshNotificationId = null,
        ),
      ),
    )
  }

  @Test
  fun `test successful creation of event without outlook id`() {
    runTest(
      start = "2025-09-16T10:00Z",
      end = "2025-09-16T10:30Z",
      outlookId = null,
      supervisionAppointmentUrn =
      "urn:uk:gov:hmpps:manage-supervision-service:appointment:8afbd895-c8e7-4a49-8eaa-3149243e7932",
      expected = EventResponse(
        null,
        "3 Way Meeting (Non NS) with Jon Smith",
        "2025-09-16T10:00Z",
        "2025-09-16T10:30Z",
        listOf("test@test.com"),
        smsResponse = null,
      ),
    )
  }

  @Test
  fun `test successful creation of SMS without outlook id via v2`() {
    val newTemplateId = "7a4c49af-70f2-4050-b856-7016193c9ec1"
    val newTemplate = mock<Template>()
    whenever(newTemplate.id).thenReturn(UUID.fromString(newTemplateId))
    whenever(notificationTestClient.getTemplateById(newTemplateId)).thenReturn(newTemplate)
    val notifyResponse = mock<SendSmsResponse>()
    whenever(notifyResponse.notificationId).thenReturn(UUID.fromString(notificationId))
    whenever(notifyResponse.templateId).thenReturn(UUID.fromString(newTemplateId))
    whenever(notifyResponse.body).thenReturn("Reminder: Dear John Doe. Appointment with Sam on Friday 16 September at 10am.")
    whenever(notificationTestClient.sendSms(eq(newTemplateId), any(), any(), any())).thenReturn(notifyResponse)
    val supervisionAppointmentUrn = "urn:uk:gov:hmpps:manage-supervision-service:appointment:${UUID.randomUUID()}"
    webTestClient.post().uri("/v2/calendar/event")
      .headers(setAuthorisation())
      .contentType(MediaType.APPLICATION_JSON)
      .bodyValue(v2EventRequest("2044-09-16T10:00Z", supervisionAppointmentUrn))
      .exchange()
      .expectStatus().isCreated
      .expectBody(EventResponse::class.java)
      .isEqualTo(
        EventResponse(
          null,
          "3 Way Meeting (Non NS) with Jon Smith",
          "2044-09-16T10:00Z",
          "2044-09-16T10:30Z",
          listOf("test@test.com"),
          smsResponse = SmsResponse(
            englishNotificationId = UUID.fromString(notificationId),
            welshNotificationId = null,
          ),
        ),
      )

    verify(notificationTestClient).sendSms(eq(newTemplateId), eq("07700900000"), any(), eq("X123456"))
    assertEquals(
      supervisionAppointmentUrn,
      notificationMappingRepository.findByNotificationId(UUID.fromString(notificationId))?.deliusExternalReference,
    )
    assertEquals(
      UUID.fromString(newTemplateId),
      notificationMappingRepository.findByNotificationId(UUID.fromString(notificationId))?.templateId,
    )
    assertNull(deliusOutlookMappingRepository.findBySupervisionAppointmentUrn(supervisionAppointmentUrn))
    msGraph.verify(0, anyRequestedFor(urlMatching(".*")))
    val savedEventMapping = outlookCalendarEventMappingRepository.findBySupervisionAppointmentUrn(supervisionAppointmentUrn)!!
    assertEquals("3 Way Meeting (Non NS) with Jon Smith", savedEventMapping.subject)
    assertEquals("Meeting with Jon", savedEventMapping.message)
    assertEquals(30L, savedEventMapping.durationInMinutes)
    assertEquals(false, savedEventMapping.processed)
  }

  @Test
  fun `rolls back outlook calendar event mapping when SNS publication fails`() {
    val supervisionAppointmentUrn = "urn:uk:gov:hmpps:manage-supervision-service:appointment:${UUID.randomUUID()}"
    val requestBody = v2EventRequest("2044-09-16T10:00Z", supervisionAppointmentUrn)

    doThrow(RuntimeException("SNS publication failed"))
      .whenever(domainEventService)
      .buildAndPublishOutlookCalendarRequest(ktAny())

    webTestClient.post().uri("/v2/calendar/event")
      .headers(setAuthorisation())
      .contentType(MediaType.APPLICATION_JSON)
      .bodyValue(requestBody)
      .exchange()
      .expectStatus().is5xxServerError

    assertNull(outlookCalendarEventMappingRepository.findBySupervisionAppointmentUrn(supervisionAppointmentUrn))
    verify(notificationTestClient, never()).sendSms(any(), any(), any(), any())
  }

  @Test
  fun `unauthorized status returned for v2`() {
    webTestClient.post().uri("/v2/calendar/event")
      .exchange()
      .expectStatus().isUnauthorized

    verify(notificationTestClient, never()).sendSms(any(), any(), any(), any())
    msGraph.verify(0, anyRequestedFor(urlMatching(".*")))
  }

  private fun runTest(start: String, end: String, outlookId: String?, supervisionAppointmentUrn: String?, expected: EventResponse?) {
    val email = "test@test.com"
    stubGraphCreateEvent(email)

    val durationMinutes: Long = 30

    val smsRequest = mapOf(
      "smsOptIn" to true,
      "firstName" to "John Doe",
      "personTelephoneNumber" to "07123456789",
      "crn" to "X123456",
    )

    val body = mapOf(
      "fromEmail" to email,
      "recipients" to listOf(mapOf("emailAddress" to "test@test.com", "name" to "Attendee")),
      "message" to "Meeting with Jon",
      "subject" to "3 Way Meeting (Non NS) with Jon Smith",
      "start" to start,
      "durationInMinutes" to durationMinutes,
      "supervisionAppointmentUrn" to supervisionAppointmentUrn,
      "smsEventRequest" to smsRequest,
    )
    webTestClient.post().uri("/calendar/event")
      .headers(setAuthorisation())
      .contentType(MediaType.APPLICATION_JSON)
      .bodyValue(body)
      .exchange()
      .expectStatus().isCreated
      .expectBody(EventResponse::class.java)
      .isEqualTo(expected)
  }

  private fun v2EventRequest(start: String, supervisionAppointmentUrn: String?) = mapOf(
    "fromEmail" to "test@test.com",
    "recipients" to listOf(mapOf("emailAddress" to "test@test.com", "name" to "Attendee")),
    "message" to "Meeting with Jon",
    "subject" to "3 Way Meeting (Non NS) with Jon Smith",
    "start" to start,
    "durationInMinutes" to 30,
    "supervisionAppointmentUrn" to supervisionAppointmentUrn,
    "smsEventRequest" to mapOf(
      "smsOptIn" to true,
      "firstName" to "John Doe",
      "mobileNumber" to "07700900000",
      "crn" to "X123456",
      "practitionerFirstName" to "Sam",
    ),
  )
}
