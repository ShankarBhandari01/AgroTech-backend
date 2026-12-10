package com.farmerxential.agri.infra.storage.impl

import com.farmerxential.agri.core.config.FileStorageProperties
import com.farmerxential.agri.infra.storage.FileStoragePort
import com.google.cloud.storage.Blob
import com.google.cloud.storage.BlobId
import com.google.cloud.storage.BlobInfo
import com.google.cloud.storage.Storage
import com.google.cloud.storage.StorageOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * Google Cloud Storage [FileStoragePort]: `staging/<key>` until an entity save adopts a file,
 * `permanent/<key>` afterwards.
 *
 * ## Why this exists
 *
 * The on-disk adapter keeps farmer photos and verification documents on the VM's own disk. That
 * fails twice: the files do not survive losing the machine, and a second machine cannot serve them,
 * so the app can never run on more than one box. Neither is a problem you notice until the day it
 * matters.
 *
 * ## Why it changed nothing else
 *
 * Every caller depends on [FileStoragePort], so this is a bean swap. MediaService, the cleanup
 * sweep and the fingerprint backfill are untouched — which is the whole point of the port having
 * been written before there was a second implementation to justify it.
 *
 * ## Authentication
 *
 * Application Default Credentials. On a GCE VM that resolves to the instance's own service account
 * via the metadata server, so **no key file exists on the machine** and nothing needs rotating. It
 * needs `roles/storage.objectAdmin` on the one bucket, and nothing wider.
 *
 * ## Keys are unchanged
 *
 * The same `<uuid>.<ext>` keys, and the same two prefixes as the disk layout. That is deliberate:
 * migrating is `gcloud storage rsync` of the two directories, and every key already stored in
 * `uploaded_media` and on `farms.farm_photo` keeps working without a data migration.
 */
@Component
@ConditionalOnProperty(name = ["app.storage.provider"], havingValue = "gcs")
class GcsFileStorageAdapter(
    private val props: FileStorageProperties,
    // Injectable so a test can supply a fake, defaulted so production wires itself.
    private val storage: Storage = StorageOptions.getDefaultInstance().service
) : FileStoragePort {

    private val logger = LoggerFactory.getLogger(GcsFileStorageAdapter::class.java)

    init {
        // Fail at startup, not at the first upload. A blank bucket would otherwise surface as an
        // unhelpful GCS error the first time a field worker tried to save a photo.
        require(props.gcs.bucket.isNotBlank()) {
            "app.storage.provider=gcs requires app.storage.gcs.bucket (STORAGE_GCS_BUCKET)"
        }
        logger.info("File storage: GCS bucket '{}'", props.gcs.bucket)
    }

    private fun stagingId(key: String) = BlobId.of(props.gcs.bucket, props.gcs.stagingPrefix + sanitize(key))
    private fun permanentId(key: String) = BlobId.of(props.gcs.bucket, props.gcs.permanentPrefix + sanitize(key))

    override suspend fun putStaging(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        // The SDK is blocking, so every method here is fenced on the IO dispatcher rather than
        // parking a Netty thread — same rule the disk adapter follows.
        storage.create(BlobInfo.newBuilder(stagingId(key)).build(), bytes)
        Unit
    }

    override suspend fun promote(key: String) = withContext(Dispatchers.IO) {
        val from = stagingId(key)
        val staged: Blob? = storage.get(from)
        // Idempotent by contract: a key already promoted, or one that never existed, is a no-op.
        // Re-submitting a form must not fail because the file moved the first time.
        if (staged != null) {
            staged.copyTo(permanentId(key)).result
            storage.delete(from)
        }
        Unit
    }

    override suspend fun read(key: String): ByteArray? = withContext(Dispatchers.IO) {
        // Permanent first, then staging — the same order as the disk adapter, so a file being
        // reviewed before its entity was saved is still readable.
        (storage.get(permanentId(key)) ?: storage.get(stagingId(key)))?.getContent()
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        storage.delete(permanentId(key))
        storage.delete(stagingId(key))
        Unit
    }

    override fun newKey(extension: String): String = "${UUID.randomUUID()}.${extension.trimStart('.')}"

    /**
     * Keys are server-generated UUIDs, but a slash would silently create a nested object and a `..`
     * would be meaningless-but-storable in a bucket — both of which break the assumption that one
     * key is one file in one of two prefixes.
     */
    private fun sanitize(key: String): String {
        require(key.isNotBlank() && !key.contains('/') && !key.contains('\\') && !key.contains("..")) {
            "Illegal storage key: $key"
        }
        return key
    }
}
