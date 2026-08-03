package com.farmerxential.agri.infra.storage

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
    var stagingTtlHours: Long = 24

    class Local {
        var basePath: String = "./data/uploads"
    }
}
