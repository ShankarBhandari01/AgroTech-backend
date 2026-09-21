package com.farmerxential.agri.architecture

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll
import java.io.File

/**
 * The architecture ledger.
 *
 * Every rule below is asserted as an EXACT match against a baseline of today's violations, not as
 * "no more than N". That cuts both ways on purpose: adding a violation fails, and fixing one
 * without deleting its baseline entry also fails. A list that can only be edited downward is the
 * only kind that actually shrinks — a `<=` threshold silently tolerates a swap, and a plain
 * "forbidden" assert would leave the suite red for the months this migration takes.
 *
 * Written against the source text rather than pulling in an architecture-test library: every rule
 * here is a question about which types a file names, and the whole walker is shorter than the
 * dependency's configuration would be. See [sourceFiles] for why it reads more than imports.
 *
 * When a phase of the migration lands, delete the entries it fixed. When the last entry of a
 * baseline is gone, delete the baseline and the rule becomes an ordinary invariant.
 */
class ArchitectureRulesTest {

    // ---------------------------------------------------------------- rule 1

    /**
     * Foundation code must not know about features. `core`/`infra`/`shared`/`contracts` sit
     * underneath every module; a reference pointing up means the bottom of the stack cannot be
     * compiled, tested or extracted without the top.
     *
     * EMPTY, and the only rule here that has reached its target. It got there by moving each
     * implementation to the feature whose data it needed — PermissionChecker to auth, the tenant
     * resolver and platform-owner check to tenant, the audit filter to audit, the weather client to
     * weather, the prediction listener to machinelearning — and by giving the two that genuinely
     * belong in the foundation a contract to read through instead: NotificationDispatcher takes
     * UserDirectory and TenantDirectory, and the websocket handler takes UserPresence rather than
     * the whole session service.
     *
     * This is what a Gradle module split requires: `platform` cannot depend on `app`.
     */
    private val foundationToFeatureBaseline = emptySet<String>()

    @Test
    fun `foundation packages do not depend on feature modules`() {
        val actual = sourceFiles()
            .filter { it.component in FOUNDATION }
            .flatMap { f -> f.featureImports().map { "${f.relPath} -> $it" } }
            .toSortedSet()

        assertBaseline("core/infra/shared -> modules", actual, foundationToFeatureBaseline)
    }

    // ---------------------------------------------------------------- rule 2

    /**
     * The feature dependency graph. An edge is not automatically a defect — a cycle is. A one-way
     * edge just says one feature is built on another, which is what layering looks like.
     *
     * Cycles remaining: none.
     *
     * Fixed so far:
     *   roles <-> tenant   the roles side was an injected-but-never-called constructor parameter
     *   roles <-> auth     two role/permission use cases were living in `auth`, so the roles
     *                      controller had to import auth to manage its own permissions
     *   auth <-> tenant    the first one where both sides were real — see `contracts.tenant`
     *   auth <-> audit     audit resolved actor names through auth's user aggregate; a
     *                      cross-cutting sink must not depend on a feature — see
     *                      `contracts.identity`
     *   auth <-> users     RegisterUserUseCase creates a user AND its farmer/extension/office
     *                      profile, so it is user management, and it was living in `auth`. Every
     *                      caller was already in `users`. Moving it (with RegisterUserRequest and
     *                      OfficeUserProfileFields) removed all nine auth -> users references at
     *                      once, and with them the 3-hop
     *                      users -> auth -> machinelearning -> users — the ML enqueue travelled in
     *                      the same file and would have re-formed the cycle one hop shorter, so it
     *                      goes through `contracts.prediction` now.
     *
     * `tenant -> roles` and `auth -> roles` stay as honest one-way edges: provisioning a tenant has
     * to seed its roles, and logging a user in has to read theirs.
     *
     * Fix direction for the rest: where BOTH sides are real, the callee's needed surface moves to
     * `contracts`, which both depend on, turning `a -> b` and `b -> a` into `a -> contracts <- b`.
     * `tenant -> auth` survives that move and is now one-way: provisioning an organisation creates
     * its owner user, and nothing in auth names a tenant type any more.
     */
    private val featureEdgeBaseline = setOf(
        "auth -> audit",
        "auth -> roles",
        "dashboard -> alerts",
        "dashboard -> auth",
        "dashboard -> crops",
        "dashboard -> interventions",
        "dashboard -> machinelearning",
        "dashboard -> regions",
        "dashboard -> specialties",
        "dashboard -> users",
        "field -> audit",
        "machinelearning -> users",
        // users uploads farmer and farm photos through the media feature
        "users -> media",
        "tenant -> audit",
        "tenant -> auth",
        "tenant -> roles",
        "users -> auth",
        "users -> regions",
        "users -> roles",
        "users -> specialties",
        "users -> tenant",
    )

    @Test
    fun `feature modules only depend on the modules they already depend on`() {
        val actual = sourceFiles()
            .filter { it.component.startsWith("modules.") }
            .flatMap { f ->
                val from = f.component.removePrefix("modules.")
                f.featureImports()
                    .map { it.removePrefix("modules.") }
                    .filter { it != from }
                    .map { "$from -> $it" }
            }
            .toSortedSet()

        assertBaseline("feature -> feature edges", actual, featureEdgeBaseline)
    }

    // ---------------------------------------------------------------- rule 3

    /**
     * A module's `domain` must not name anything in its `data`. Domain code that references an
     * entity or a Spring Data repository is persistence code wearing a domain package name — it
     * cannot be unit tested without a database, and the port/adapter pair the module already
     * carries is bypassed.
     *
     * EMPTY. Each of the eight was closed the same way: a port in `domain/port` describing what the
     * use case actually needs, an adapter in `data` implementing it, and a domain model where the
     * entity had been leaking through. Three types (LocationRow, ShiftFilters, ShiftSummaryRow) and
     * one constants object (InviteTokenPurpose) needed no port at all — they were domain vocabulary
     * that happened to be filed under `data`, and simply moved.
     */
    private val domainImportsDataBaseline = emptySet<String>()

    @Test
    fun `domain layer does not import the data layer`() {
        val actual = sourceFiles()
            .filter { it.layer == "domain" }
            .filter { f -> f.agriImports().any { layerOf(it) == "data" } }
            .map { it.relPath }
            .toSortedSet()

        assertBaseline("domain -> data", actual, domainImportsDataBaseline)
    }

    // ---------------------------------------------------------------- rule 4

    /**
     * No module may reach into another module's persistence. Binding to a foreign entity means the
     * owner can no longer change its own table without breaking a module it has never heard of.
     *
     * EMPTY. The only case was `users` importing auth's InviteTokenPurpose — a two-constant object
     * describing what a token is FOR, which is domain vocabulary, not storage. Moving it to
     * auth/domain/model closed this and part of the rule above at once.
     */
    private val foreignDataBaseline = emptySet<String>()

    @Test
    fun `modules do not import another module's data layer`() {
        val actual = sourceFiles()
            .filter { it.component.startsWith("modules.") }
            .flatMap { f ->
                f.agriImports()
                    .filter { layerOf(it) == "data" && componentOf(it) != f.component }
                    .map { "${f.relPath} -> ${componentOf(it)}" }
            }
            .toSortedSet()

        assertBaseline("foreign data-layer imports", actual, foreignDataBaseline)
    }

    // ---------------------------------------------------------------- rule 5

    /**
     * One name per layer. This baseline is empty and must stay that way — it is the whole of what
     * the alias table used to work around.
     *
     * `usecase` is legal beneath `domain/` and `repository`/`entity` beneath `data/`, where they are
     * sub-layers. The same words as a SIBLING of a layer are the drift this removes — `auth` had
     * `service/` and `usecases/` next to `domain/`, all three meaning the same thing.
     */
    @Test
    fun `layers have one spelling each`() {
        val actual = sourceFiles()
            .filter { it.component.startsWith("modules.") }
            .flatMap { f ->
                val segments = f.relPath.split('/').dropLast(1)
                segments.withIndex().mapNotNull { (i, segment) ->
                    val parent = segments.getOrNull(i - 1)
                    val misplaced = when (segment) {
                        // never a layer name, whatever it is nested in
                        in BANNED_LAYER_NAMES -> true
                        // legal as a sub-layer, never as a sibling of one
                        "usecase" -> parent != "domain"
                        "repository", "entity" -> parent != "data"
                        else -> false
                    }
                    if (misplaced) "${f.relPath} (directory '$segment')" else null
                }
            }
            .toSortedSet()

        assertBaseline("non-canonical layer directories", actual, emptySet())
    }

    // ---------------------------------------------------------------- rule 6

    /**
     * One top-level type per file, and the file is named after it.
     *
     * An interface and its implementation in one file means you cannot open the contract without
     * the implementation, and a rename of either leaves a filename that lies. Bundled data classes
     * are worse: `CurrentUserResponse.kt` held nine of them, so nothing about the tree told you
     * where `RoleWithPermissions` lived.
     *
     * File-private types are the exception the rule does NOT make. `private` at the top level means
     * file-scoped, so such a type cannot be split without widening its visibility. Every one of them
     * was nested inside the class that used it instead — R2dbcJsonJacksonModule's serializer, the
     * queue consumer's payloads, the GIS client's response shapes. Nesting says "mine alone" more
     * precisely than a top-level private did.
     *
     * Top-level functions are not types and do not trigger this; a file of them is a normal Kotlin
     * idiom. They stay with the type the file is named after when one exists.
     *
     * Baseline empty and meant to stay that way.
     */
    @Test
    fun `one type per file, named after it`() {
        val declaration = Regex(
            """^(?:@[\w.]+(?:\([^\n]*\))?[ \t]*\n)*""" +
                """(?:public |internal |abstract |open |sealed |data |value |enum |annotation )*""" +
                """(?:class|interface|object)[ \t]+(\w+)""",
            RegexOption.MULTILINE,
        )
        val actual = SOURCE_ROOTS.flatMap { root ->
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.map { file ->
                val names = declaration.findAll(file.readText()).map { it.groupValues[1] }.toList()
                val rel = file.relativeTo(root).invariantSeparatorsPath
                when {
                    names.size > 1 -> "$rel declares ${names.size}: ${names.joinToString(", ")}"
                    names.size == 1 && names.single() != file.nameWithoutExtension ->
                        "$rel declares ${names.single()}"
                    else -> null
                }
            }.filterNotNull().toList()
        }.toSortedSet()

        assertBaseline("files declaring more than one type, or misnamed", actual, emptySet())
    }

    // ---------------------------------------------------------------- rule 7

    /**
     * The foundation may not declare HTTP endpoints or database tables.
     *
     * Every other rule here is about which types a file NAMES. None of them says what a module may
     * CONTAIN, and that blind spot hid a whole feature: `infra/storage` held FilesApi and
     * FilesController serving /files, an @Table("uploaded_media") entity with a tenant_id column,
     * its repository, a DTO, a scheduled sweep and the use case — eight files, in `platform`, with
     * all six preceding rules green. It even used the canonical layer names, `controller/impl` and
     * `dto`, which is the tell: those belong to features.
     *
     * That mattered beyond tidiness. uploaded_media is under row-level security, so the foundation
     * owned tenant-scoped persistence, and MediaCleanupJob needed the platform-scope escape hatch
     * because the data it sweeps lived on the wrong side of the boundary.
     *
     * `platform` keeps FileStoragePort and its local-disk adapter, which is what infrastructure
     * actually means here: a port and an implementation with no table and no route.
     */
    @Test
    fun `the foundation declares no endpoints and no tables`() {
        // Word-boundary matching: @RestControllerAdvice is a global exception handler and belongs
        // in the foundation, so a plain substring test would flag exactly the wrong thing.
        val forbidden = mapOf(
            Regex("""@RestController\b""") to "an HTTP endpoint",
            Regex("""@RequestMapping\b""") to "an HTTP endpoint",
            Regex("""@Table\(""") to "a database table",
        )
        val actual = sourceFiles()
            .filter { it.component in FOUNDATION }
            .flatMap { f ->
                val text = (SOURCE_ROOTS.map { java.io.File(it, f.relPath) }.firstOrNull { it.isFile })
                    ?.readText().orEmpty()
                forbidden.entries.filter { it.key.containsMatchIn(text) }.map { "${f.relPath} declares ${it.value}" }
            }
            .toSortedSet()

        // The outbox is the one table the foundation legitimately owns: it is an infrastructure
        // pattern whose whole point is durable state, and nothing outside infra/notifications/outbox
        // touches it. Sessions and the ML profile were not like that — auth and farmers were the
        // only consumers, so those entities moved to the features that own them.
        assertBaseline(
            "endpoints or tables in the foundation",
            actual,
            setOf("infra/notifications/outbox/NotificationOutboxEntity.kt declares a database table"),
        )
    }

    // ---------------------------------------------------------------- walker

    private data class SourceFile(val relPath: String, val component: String, val layer: String?, val references: List<String>) {
        fun agriImports() = references
        fun featureImports() = references.map(::componentOf).filter { it.startsWith("modules.") }.distinct()
    }

    /**
     * Collects BOTH import statements and fully-qualified references in code.
     *
     * An import-only rule is trivially defeated by spelling the type out inline, and that is not a
     * hypothetical: AuthService, DeviceSessionService, NotificationDispatcher and AuthController all
     * cross module boundaries via a fully-qualified constructor parameter type, none of which an
     * import scan can see. A ledger that misses those would let this migration "finish" with the
     * edges still there.
     *
     * Comments are stripped first — KDoc `[com.farmerxential.agri...]` links are documentation
     * pointing at a type, not a compile-time dependency on it, and there are far more of those than
     * there are real references.
     */
    private fun sourceFiles(): List<SourceFile> =
        SOURCE_ROOTS.flatMap { root ->
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { file ->
                val rel = file.relativeTo(root).invariantSeparatorsPath
                val code = file.readText()
                    .replace(BLOCK_COMMENT, " ")
                    .replace(LINE_COMMENT, " ")
                    .replace(PACKAGE_DECL, " ")
                SourceFile(
                    relPath = rel,
                    component = componentOf(rel.replace('/', '.')),
                    layer = layerOf(rel.replace('/', '.')),
                    references = FQ_REFERENCE.findAll(code).map { it.groupValues[1] }.distinct().toList(),
                )
            }
            .toList()
        }

    /**
     * The rules above are only worth anything if they are looking at the whole codebase. A module
     * split, a renamed directory or a changed working directory could each silently reduce that to
     * nothing, and every rule would go green.
     */
    @Test
    fun `the walker sees every module`() {
        // app has only AgriApplication left, so it contributes a root but almost no files.
        assertTrue(SOURCE_ROOTS.size >= 20, "expected app, three platform modules, contracts and every feature, found $SOURCE_ROOTS")
        val components = sourceFiles().map { it.component }.toSet()
        val expected = setOf("contracts", "core", "infra", "shared")
        assertEquals(
            emptySet<String>(),
            expected - components,
            "the foundation and contracts must be in view, or rules 1 and 2 assert nothing",
        )
    }

    private fun assertBaseline(rule: String, actual: Set<String>, baseline: Set<String>) {
        val added = actual - baseline
        val fixed = baseline - actual
        assertAll(
            {
                assertEquals(
                    emptySet<String>(), added,
                    "New $rule violations. Route through `contracts` instead, or add these to the " +
                        "baseline WITH a reason if the migration deliberately defers them:\n" +
                        added.joinToString("\n") { "    \"$it\"," },
                )
            },
            {
                assertEquals(
                    emptySet<String>(), fixed,
                    "These $rule violations are fixed — delete them from the baseline so it keeps " +
                        "shrinking:\n" + fixed.joinToString("\n") { "    \"$it\"," },
                )
            },
        )
    }

    private companion object {
        /**
         * Every module's source root, found from the repository root rather than the working
         * directory. Gradle runs this test with the cwd set to the module that owns it, so a
         * relative "src/main/kotlin" would see `app` alone — rules 1 and 2 would then pass by
         * examining nothing, which is worse than not having them. If that ever happens again the
         * count assertion below fails rather than the rules quietly going green.
         */
        val SOURCE_ROOTS: List<File> = run {
            var dir: File? = File("").absoluteFile
            while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
            val repo = requireNotNull(dir) { "could not find the repository root from ${File("").absolutePath}" }
            val fixed = listOf("app", "platform/shared", "platform/core", "platform/infra", "contracts")
            val features = File(repo, "features").listFiles().orEmpty()
                .filter { it.isDirectory }.map { "features/${it.name}" }.sorted()
            (fixed + features)
                .map { File(repo, "$it/src/main/kotlin/com/farmerxential/agri") }
                .filter { it.isDirectory }
        }

        val BLOCK_COMMENT = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
        val LINE_COMMENT = Regex("""//[^\n]*""")
        val PACKAGE_DECL = Regex("""^package\s+[\w.]+""", RegexOption.MULTILINE)

        /** `import com.…foo.Bar` and a bare inline `com.…foo.Bar` both land here as `foo.Bar`. */
        val FQ_REFERENCE = Regex("""com\.farmerxential\.agri\.([A-Za-z0-9_.]+)""")

        // `contracts` is the shared surface features are allowed to meet on, so it lives under the
        // same "must not depend on a feature" rule as the rest of the foundation.
        val FOUNDATION = setOf("core", "infra", "shared", "contracts")

        val LAYERS = setOf("controller", "domain", "data", "dto")

        /**
         * Spellings that used to mean one of [LAYERS]. `auth` alone carried `service/`, `usecases/`
         * and `repository/` alongside `domain/` and `data/`, so the same concept had three names and
         * new code landed in whichever the author had seen last.
         */
        val BANNED_LAYER_NAMES = setOf("service", "services", "usecases", "repositories")

        /** `modules/users/farms/...` -> `modules.users`; `core/security/...` -> `core`. */
        fun componentOf(dotted: String): String {
            val parts = dotted.split('.')
            return if (parts.firstOrNull() == "modules" && parts.size > 1) "modules.${parts[1]}" else parts.first()
        }

        /**
         * First recognised layer segment. Scanned rather than taken at a fixed depth because `users`
         * nests a second level of the same shape (`users/farms/data/entity/...`), and because the
         * codebase currently carries five competing names for the same layer.
         */
        fun layerOf(dotted: String): String? = dotted.split('.').firstOrNull { it in LAYERS }
    }
}
