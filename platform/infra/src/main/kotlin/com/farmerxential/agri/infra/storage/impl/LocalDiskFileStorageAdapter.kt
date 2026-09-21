package com.farmerxential.agri.infra.storage.impl

import com.farmerxential.agri.infra.storage.FileStoragePort
import com.farmerxential.agri.core.config.FileStorageProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * On-disk [FileStoragePort]: `<base>/staging/<key>` for freshly uploaded files, `<base>/permanent/<key>`
 * once promoted. All filesystem work runs on the IO dispatcher so it never blocks the WebFlux event loop.
 * The single-node and development implementation. GcsFileStorageAdapter replaces it in production
 * without touching a single caller — which is what FileStoragePort was for.
 *
 * matchIfMissing: with app.storage.provider unset this is what you get, so a fresh checkout, a test
 * and a CI run all work with no cloud credentials and no network.
 */
@Component
@ConditionalOnProperty(name = ["app.storage.provider"], havingValue = "local", matchIfMissing = true)
class LocalDiskFileStorageAdapter(
    private val props: FileStorageProperties
) : FileStoragePort {

    private val stagingRoot: Path get() = Path.of(props.local.basePath, "staging")
    private val permanentRoot: Path get() = Path.of(props.local.basePath, "permanent")

    override suspend fun putStaging(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = stagingRoot.resolve(sanitize(key))
        Files.createDirectories(target.parent)
        Files.write(target, bytes)
        Unit
    }

    override suspend fun promote(key: String) = withContext(Dispatchers.IO) {
        val safe = sanitize(key)
        val from = stagingRoot.resolve(safe)
        val to = permanentRoot.resolve(safe)
        if (Files.exists(from)) {
            Files.createDirectories(to.parent)
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
        }
        Unit
    }

    override suspend fun read(key: String): ByteArray? = withContext(Dispatchers.IO) {
        val safe = sanitize(key)
        val hit = permanentRoot.resolve(safe).takeIf { Files.exists(it) }
            ?: stagingRoot.resolve(safe).takeIf { Files.exists(it) }
        hit?.let { Files.readAllBytes(it) }
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        val safe = sanitize(key)
        Files.deleteIfExists(permanentRoot.resolve(safe))
        Files.deleteIfExists(stagingRoot.resolve(safe))
        Unit
    }

    override fun newKey(extension: String): String = "${UUID.randomUUID()}.${extension.trimStart('.')}"

    /** Keys are server-generated UUIDs, but never let a traversal sequence reach the filesystem. */
    private fun sanitize(key: String): String {
        require(key.isNotBlank() && !key.contains('/') && !key.contains('\\') && !key.contains("..")) {
            "Illegal storage key: $key"
        }
        return key
    }
}
