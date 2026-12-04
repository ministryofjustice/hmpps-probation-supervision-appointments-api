package uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.integration

import org.junit.jupiter.api.Test
import uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.integrations.NotificationMapping
import java.time.Instant
import java.util.UUID
import kotlin.test.assertEquals

/**
 * Exercises NotificationMappingRepository.updateStatus directly against real Postgres, proving the
 * conditional WHERE clause stops a delayed/duplicate SQS delivery from overwriting an already-terminal
 * status (see NotifyStatusCheckHandler, which relies on the affected row count to decide whether it
 * "won" the race and should emit telemetry).
 */
class NotificationMappingRepositoryIntegrationTest : IntegrationTestBase() {

  private fun saveMapping(notificationId: UUID, crn: String? = null) = notificationMappingRepository.save(
    NotificationMapping(
      deliusExternalReference = "delius-ref-1",
      notificationId = notificationId,
      templateId = UUID.randomUUID(),
      message = "body",
      status = null,
      crn = crn,
    ),
  )

  @Test
  fun `updateStatus transitions an unresolved row and reports one row affected`() {
    val notificationId = UUID.randomUUID()
    saveMapping(notificationId)

    val rowsUpdated = notificationMappingRepository.updateStatus(
      notificationId = notificationId,
      status = "delivered",
      updatedAt = Instant.now(),
      crn = null,
    )

    assertEquals(1, rowsUpdated)
    assertEquals("delivered", notificationMappingRepository.findByNotificationId(notificationId)?.status)
  }

  // Proves: updateStatus does not overwrite an existing terminal status with a stale non-terminal update.
  @Test
  fun `a late sending update after permanent-failure is recorded leaves the status unchanged and reports zero rows affected`() {
    val notificationId = UUID.randomUUID()
    saveMapping(notificationId)

    // The "winning" handler records the terminal status first.
    val winner = notificationMappingRepository.updateStatus(
      notificationId = notificationId,
      status = "permanent-failure",
      updatedAt = Instant.now(),
      crn = null,
    )
    assertEquals(1, winner)

    // A delayed, duplicate SQS delivery for the same notification then tries to record a stale,
    // non-terminal status — this must not overwrite the terminal result already persisted.
    val loser = notificationMappingRepository.updateStatus(
      notificationId = notificationId,
      status = "sending",
      updatedAt = Instant.now(),
      crn = null,
    )

    assertEquals(0, loser)
    assertEquals("permanent-failure", notificationMappingRepository.findByNotificationId(notificationId)?.status)
  }

  // Proves: updateStatus backfills a null stored crn with the crn recovered from Notify's reference,
  // self-healing historical rows that predate the crn column (see NotifyStatusCheckHandler).
  @Test
  fun `updateStatus backfills a null stored crn with the recovered crn`() {
    val notificationId = UUID.randomUUID()
    saveMapping(notificationId, crn = null)

    notificationMappingRepository.updateStatus(
      notificationId = notificationId,
      status = "delivered",
      updatedAt = Instant.now(),
      crn = "X123456",
    )

    assertEquals("X123456", notificationMappingRepository.findByNotificationId(notificationId)?.crn)
  }

  // Proves: findUnresolved excludes final statuses and picks never-checked rows before previously
  // checked pending rows, so pending cases cannot hog the polling batch.
  @Test
  fun `findUnresolved returns never-checked rows before previously checked pending rows and excludes final ones`() {
    notificationMappingRepository.deleteAll()
    fun save(status: String?, statusUpdatedAt: Instant?) = notificationMappingRepository.save(
      NotificationMapping(
        deliusExternalReference = "delius-ref-order",
        notificationId = UUID.randomUUID(),
        templateId = UUID.randomUUID(),
        message = "body",
        status = status,
        statusUpdatedAt = statusUpdatedAt,
      ),
    )

    val checkedPending = save("sending", Instant.now().minusSeconds(3600))
    save("delivered", Instant.now().minusSeconds(60))
    // Saved after checkedPending (later createdAt) but checked longer ago, so it must sort first.
    val olderChecked = save("pending", Instant.now().minusSeconds(7200))
    val newFirst = save(null, null)
    val newSecond = save("created", null)

    val limited = notificationMappingRepository.findUnresolved(limit = 2)
    assertEquals(listOf(newFirst.id, newSecond.id), limited.map { it.id })

    val all = notificationMappingRepository.findUnresolved(limit = 10)
    assertEquals(listOf(newFirst.id, newSecond.id, olderChecked.id, checkedPending.id), all.map { it.id })
  }

  // Proves: markContactEventPublished is an atomic "claim" - only the first caller for a given
  // notification can successfully flip the column from NULL, guarding against the send-time and
  // delivery-time paths both publishing a contact event when the feature flag flips in between.
  @Test
  fun `markContactEventPublished only lets the first caller claim the row`() {
    val notificationId = UUID.randomUUID()
    saveMapping(notificationId)

    val first = notificationMappingRepository.markContactEventPublished(notificationId, Instant.now())
    val second = notificationMappingRepository.markContactEventPublished(notificationId, Instant.now())

    assertEquals(1, first)
    assertEquals(0, second)
    assertEquals(
      true,
      notificationMappingRepository.findByNotificationId(notificationId)?.contactEventPublishedAt != null,
    )
  }
}
