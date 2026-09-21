package com.farmerxential.agri.core.config

import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.context.annotation.Configuration

/**
 * File-storage config (application.yml `app.storage`). The `local` sub-block backs the current
 * on-disk adapter; an S3 adapter would read its own sub-block and be selected by profile/condition,
 * with the rest of the app depending only on [FileStoragePort].
 */
@Configuration
@ConfigurationProperties(prefix = "app.storage")
class FileStorageProperties {
    /**
     * Which [com.farmerxential.agri.infra.storage.FileStoragePort] implementation runs: `local` or `gcs`.
     *
     * Defaults to local so a developer checkout, a test and a CI run all work with no cloud
     * credentials and no network. Production sets `gcs`, at which point uploads stop living on the
     * VM's disk — where they neither survive losing the machine nor allow a second one to serve the
     * same files.
     */
    var provider: String = "local"

    var local: Local = Local()
    var gcs: Gcs = Gcs()
    var maxFileSizeBytes: Long = 8_388_608          // 8 MB
    var maxImageDimension: Int = 6000               // px per side — guards decompression bombs
    var allowedContentTypes: List<String> = listOf("image/jpeg", "image/png")

    /**
     * What a VERIFICATION_DOCUMENT upload may be, on top of the image types above.
     *
     * A separate list rather than widening [allowedContentTypes], because a PDF must not be
     * accepted as a profile picture: it would pass the type check, fail the image inspection, and
     * the caller would get "not a readable image" for a file the server said it allowed. Keeping
     * the lists apart makes the refusal happen at the type check, where the message is true.
     */
    var allowedDocumentContentTypes: List<String> = listOf("image/jpeg", "image/png", "application/pdf")
    var stagingTtlHours: Long = 24

    class Local {
        var basePath: String = "./data/uploads"
    }

    class Gcs {
        /** Bucket holding both prefixes. Required when provider=gcs. */
        var bucket: String = ""

        /**
         * Key prefixes, mirroring the on-disk layout so a key means the same thing in both adapters
         * and a migration is a copy rather than a rename.
         */
        var stagingPrefix: String = "staging/"
        var permanentPrefix: String = "permanent/"
    }
}
