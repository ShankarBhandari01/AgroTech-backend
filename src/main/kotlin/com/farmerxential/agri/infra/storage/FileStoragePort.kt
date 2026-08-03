package com.farmerxential.agri.infra.storage

/**
 * Physical file storage, abstracted so callers never know whether bytes live on local disk, S3, or
 * elsewhere. Keys are opaque, server-generated, slash-free tokens ("<uuid>.<ext>"); tenant isolation
 * is enforced logically at the service layer (via the uploaded_media record), not by the path.
 *
 * Lifecycle: [putStaging] on upload, [promote] when an entity save adopts the file, [delete] on
 * replace/cleanup. A staged file that is never promoted is swept by the GC job.
 */
interface FileStoragePort {
    /** Write bytes to the staging area under [key]. */
    suspend fun putStaging(key: String, bytes: ByteArray)

    /** Move a staged object into permanent storage. Idempotent; a no-op if already promoted/missing. */
    suspend fun promote(key: String)

    /** Read an object's bytes (permanent first, then staging), or null if it doesn't exist. */
    suspend fun read(key: String): ByteArray?

    /** Delete an object from both staging and permanent storage. Idempotent. */
    suspend fun delete(key: String)

    /** Generate a fresh opaque key with the given file extension (no leading dot required). */
    fun newKey(extension: String): String
}
