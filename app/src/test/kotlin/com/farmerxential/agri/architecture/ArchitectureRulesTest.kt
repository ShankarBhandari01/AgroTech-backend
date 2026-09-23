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
     * Foundation code must not know about features. A reference pointing up means the bottom of the
     * stack cannot be compiled, tested or extracted without the top — and `platform` cannot depend
     * on `app`, which is what a Gradle module split requires.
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
     * The feature dependency graph.
     *
     * EMPTY, and now an invariant rather than a ledger: no feature module names a type belonging to
     * another. Every cross-feature need goes through `contracts`, which both sides depend on, so
     * `a -> b` became `a -> contracts <- b`.
     *
     * Getting here needed two moves beyond writing interfaces. `User` and its repository lived in
     * `auth` while `users` did the user administration, so they moved to `users` and `auth` kept a
     * narrow CredentialStore. And `dashboard`, which owns no data at all, now reads through one
     * narrow port per feature instead of their repositories.
     */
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

        assertBaseline("feature -> feature edges", actual, emptySet())
    }

    // ---------------------------------------------------------------- rule 3

    /**
     * A module's `domain` must not name anything in its `data`. Domain code referencing an entity
     * or a Spring Data repository is persistence wearing a domain package name, and bypasses the
     * port/adapter pair the module already carries.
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
     * No module may reach into another's persistence. Binding to a foreign entity means the owner
     * can no longer change its own table without breaking a module it has never heard of.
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
     * One name per layer. `usecase` is legal beneath `domain/`, `repository`/`entity` beneath
     * `data/`; the same words as a SIBLING of a layer are the drift this removes.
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
     * the implementation, and a rename of either leaves a filename that lies.
     *
     * File-private types are NOT an exception: nest them in the class that uses them, which says
     * "mine alone" more precisely. Top-level functions are not types and do not trigger this.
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
     * Every other rule is about which types a file NAMES, none about what a module may CONTAIN —
     * a blind spot that once hid a whole feature (routes, an RLS table and a sweep) inside
     * `infra/storage` with all six other rules green.
     *
     * `platform` keeps ports and adapters: no table, no route.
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

    // ---------------------------------------------------------------- rule 8

    /**
     * Two ways to run SQL, and only one default.
     *
     * `@Query` on a CoroutineCrudRepository is the house style — 121 methods across 42 interfaces.
     * Injecting DatabaseClient is the exception, and the baseline below is every place it is
     * currently earned.
     *
     * The raw SQL is NOT what decides it. `@Query` takes arbitrary SQL: AlertR2dbcRepository joins
     * alerts to regions, orders by a CASE, and maps the result to a projection rather than to its
     * entity. What a repository needs is the thing around the query — a domain type with a single
     * `@Id` for Spring Data to build the bean from (all 36 here are keyed by one column, and no
     * entity carries two) — and a statement that is a compile-time constant.
     *
     * So: reach for `@Query`. Reach for DatabaseClient only when the SQL text must vary at runtime,
     * or when there is no sane entity to hang a repository off. Each entry says which applies, and
     * a new injection fails here until somebody can say the same about it.
     */
    private val databaseClientBaseline = setOf(
        // SQL text varies at runtime — a @Query is a constant string.
        "modules/field/data/WorkerLocationQueryRepositoryImpl.kt",  // variable-length batch VALUES
        "modules/field/data/ShiftQueryRepositoryImpl.kt",           // WHERE assembled from filters
        "modules/interventions/data/repository/InterventionRepositoryAdapter.kt", // WHERE from filters
        "modules/field/scheduled/FieldRetentionJob.kt",             // CREATE/DROP TABLE for partitions

        // No sane entity to hang a repository off. The first two have composite primary keys,
        // which Spring Data R2DBC does not support at all. The third could be modelled — its key is
        // one boolean column — but it is a single enforced row, so every id-based method a
        // CrudRepository would inherit (findById(true), save, deleteAll) is meaningless or
        // dangerous on it; the entity and interface would be two files bought with a worse API.
        "modules/auth/data/repository/ReferenceCounterRepository.kt",           // PK (tenant_id, population)
        "modules/users/idempotency/data/repository/IdempotencyKeyRepositoryAdapter.kt", // PK (tenant_id, endpoint, idempotency_key)
        "modules/tenant/data/repository/PlatformSettingsRepositoryAdapter.kt",  // PK is a singleton boolean
    )

    @Test
    fun `DatabaseClient is injected only where Spring Data cannot reach`() {
        val actual = sourceFiles()
            .filter { it.component.startsWith("modules.") }
            .filter { f ->
                val text = (SOURCE_ROOTS.map { java.io.File(it, f.relPath) }.firstOrNull { it.isFile })
                    ?.readText().orEmpty()
                    .replace(BLOCK_COMMENT, " ")
                    .replace(LINE_COMMENT, " ")
                DATABASE_CLIENT.containsMatchIn(text)
            }
            .map { it.relPath }
            .toSortedSet()

        assertBaseline("DatabaseClient injections", actual, databaseClientBaseline)
    }

    // ---------------------------------------------------------------- walker

    private data class SourceFile(val relPath: String, val component: String, val layer: String?, val references: List<String>) {
        fun agriImports() = references
        fun featureImports() = references.map(::componentOf).filter { it.startsWith("modules.") }.distinct()
    }

    /**
     * Collects BOTH imports and fully-qualified inline references — an import-only scan is defeated
     * by spelling the type out in a constructor parameter, which several classes here once did.
     *
     * Comments are stripped first: a KDoc `[com.farmerxential.agri...]` link is documentation, not
     * a compile-time dependency.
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

    /** The rules are worthless if the walker sees nothing — every one would go green. */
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
         * Every module's source root, found from the repository root, not the cwd: Gradle runs this
         * test from the owning module, so a relative path would see `app` alone.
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
         * A constructor parameter of this type, however it is spelled. The optional package prefix
         * is not hypothetical: writing the type out in full is exactly how a reference evades an
         * import scan, which is the same evasion [sourceFiles] exists to close.
         */
        val DATABASE_CLIENT = Regex(""":\s*(?:[\w.]+\.)?DatabaseClient\b""")

        /** Spellings that used to mean one of [LAYERS], so one concept had three names. */
        val BANNED_LAYER_NAMES = setOf("service", "services", "usecases", "repositories")

        /** `modules/users/farms/...` -> `modules.users`; `core/security/...` -> `core`. */
        fun componentOf(dotted: String): String {
            val parts = dotted.split('.')
            return if (parts.firstOrNull() == "modules" && parts.size > 1) "modules.${parts[1]}" else parts.first()
        }

        /** First recognised layer segment; scanned, not at a fixed depth — `users` nests a second level. */
        fun layerOf(dotted: String): String? = dotted.split('.').firstOrNull { it in LAYERS }
    }
}
