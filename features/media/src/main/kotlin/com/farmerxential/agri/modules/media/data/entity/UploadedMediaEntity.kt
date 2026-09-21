package com.farmerxential.agri.modules.media.data.entity

import com.fasterxml.jackson.annotation.JsonIgnore
import io.r2dbc.postgresql.codec.Json
import org.springframework.data.annotation.Id
import org.springframework.data.annotation.Transient
import org.springframework.data.domain.Persistable
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

/**
 * Ingest record for one uploaded file (see V19, extended by V53). The storage_key is a
 * client-assigned natural key, so this follows the Persistable pattern (like UserSessionEntity) to
 * force an INSERT on first save. exif_lat/exif_lng are the authoritative photo GPS, extracted
 * server-side at upload; sha256/phash are the authenticity fingerprints, computed from the same
 * bytes at the same moment and for the same reason — nothing a client sends is trusted here.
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
    val retainUntil: LocalDateTime? = null,

    @Column("sha256")
    val sha256: ByteArray? = null,

    @Column("phash")
    val phash: Long? = null,

    // Json, not String, for the reason R2dbcCustomConversionsConfig documents at length: a global
    // String->Json converter breaks every other query in the app.
    @Column("exif")
    val exif: Json? = null,

    @Column("entity_type")
    val entityType: String? = null,

    @Column("entity_id")
    val entityId: UUID? = null,

    @Column("authenticity")
    val authenticity: String? = null,

    @Column("authenticity_reasons")
    val authenticityReasons: Json? = null,

    @Column("document_type")
    val documentType: String? = null,

    @Column("authenticity_checked_at")
    val authenticityCheckedAt: LocalDateTime? = null
) : Persistable<String> {
    @Transient
    @JsonIgnore
    var isNewRecord: Boolean = false

    @JsonIgnore
    override fun getId(): String = storageKey

    @JsonIgnore
    override fun isNew(): Boolean = isNewRecord

    /** ByteArray again — see UploadedMedia. The generated equals would compare array identity. */
    override fun equals(other: Any?): Boolean =
        this === other || (other is UploadedMediaEntity && storageKey == other.storageKey)

    override fun hashCode(): Int = storageKey.hashCode()
}
