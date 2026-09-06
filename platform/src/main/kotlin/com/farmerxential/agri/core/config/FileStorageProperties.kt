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
    var local: Local = Local()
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
}
