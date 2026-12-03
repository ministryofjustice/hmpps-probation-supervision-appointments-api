package uk.gov.justice.digital.hmpps.probationsupervisionappointmentsapi.integrations

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EntityListeners
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.springframework.data.annotation.CreatedDate
import org.springframework.data.annotation.LastModifiedDate
import org.springframework.data.jpa.domain.support.AuditingEntityListener
import org.springframework.data.jpa.repository.JpaRepository
import java.time.Instant

@Entity
@Table(name = "outlook_calendar_event_mapping")
@EntityListeners(AuditingEntityListener::class)
class OutlookCalendarEventMapping(
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  val id: Long = 0,

  @Column(nullable = false, unique = true)
  val supervisionAppointmentUrn: String,

  @Column(nullable = false)
  val recipients: String,

  @Column(nullable = false)
  val subject: String,

  @Column(nullable = false)
  val message: String,

  @Column(nullable = false)
  val startDateTime: Instant,

  @Column(nullable = false)
  val durationInMinutes: Long,

  @Column(nullable = false)
  var processed: Boolean = false,
) {
  @CreatedDate
  @Column(nullable = false)
  var createdAt: Instant = Instant.now()

  @LastModifiedDate
  @Column(nullable = false)
  var updatedAt: Instant = Instant.now()
}

interface OutlookCalendarEventMappingRepository : JpaRepository<OutlookCalendarEventMapping, Long> {
  fun findBySupervisionAppointmentUrn(supervisionAppointmentUrn: String): OutlookCalendarEventMapping?
}
