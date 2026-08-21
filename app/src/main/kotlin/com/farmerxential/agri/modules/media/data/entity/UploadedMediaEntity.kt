package com.farmerxential.agri.modules.media.data.entity

import com.fasterxml.jackson.annotation.JsonIgnore
import org.springframework.data.annotation.Id
import org.springframework.data.annotation.Transient
import org.springframework.data.domain.Persistable
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * Ingest record for one uploaded file (see V19). The storage_key is a client-assigned natural key,
 * so this follows the Persistable pattern (like UserSessionEntity) to force an INSERT on first save.
 * exif_lat/exif_lng are the authoritative photo GPS, extracted server-side at upload.
 */
@Table("uploaded_media")
data class UploadedMediaEntity(
    @Id
    @Column("storage_key")
    val storageKey: String,

    @Column("tenant_id")
    val tenantId: UUID,

    @Column("kind")
    val kind: String,

    @Column("content_type")
    val contentType: String,

    @Column("size_bytes")
    val sizeBytes: Long,

    @Column("original_name")
    val originalName: String? = null,

    @Column("exif_lat")
    val exifLat: Double? = null,

    @Column("exif_lng")
    val exifLng: Double? = null,

    @Column("taken_at")
    val takenAt: LocalDateTime? = null,

    @Column("promoted")
    val promoted: Boolean = false,

    @Column("created_by")
    val createdBy: UUID? = null,

    @Column("created_at")
    val createdAt: LocalDateTime = LocalDateTime.now(),

    /** Held back from the staging sweep until this instant (see V45). Null: ordinary staging TTL. */
    @Column("retain_until")
    val retainUntil: LocalDateTime? = null
) : Persistable<String> {
    @Transient
    @JsonIgnore
    var isNewRecord: Boolean = false

    @JsonIgnore
    override fun getId(): String = storageKey

    @JsonIgnore
    override fun isNew(): Boolean = isNewRecord
}
