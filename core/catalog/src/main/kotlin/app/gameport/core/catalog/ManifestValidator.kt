package app.gameport.core.catalog

/**
 * What a manifest must satisfy to be read at all. A manifest is data from outside the app: it decides what is downloaded and where files are
 * written, so anything out of the ordinary is refused rather than guessed at. [problems] is empty for a manifest that can be used.
 */
object ManifestValidator {
    const val SUPPORTED_SCHEMA = 1

    internal val ID = Regex("^[a-z0-9][a-z0-9-]{1,40}$")
    private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")
    internal val SHA256 = Regex("^[0-9a-fA-F]{64}$")
    private val REPO = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    private val FORM_FACTORS = setOf("vr", "flat")
    private val STATUSES = setOf("released", "beta", "experimental")
    private val CATEGORIES = setOf("source-port", "decomp", "engine", "emulator", "wrapper", "vr-mod")
    private val FAMILIES = setOf("meta", "pico", "openxr")
    private val LEVELS = setOf("announced", "verified")
    private val STRATEGIES = setOf("free-folder", "obb-folder", "root-folder", "app-picker", "adb-only")
    private val SOURCE_TYPES = setOf("steam", "user-file", "user-folder")
    private val REVIEW = setOf("draft", "reviewed")

    // Roots of the storage a port never gets to write to, whatever its manifest says: the system's, those of the apps, and the pictures, films and sounds of the player.
    private val FORBIDDEN_ROOTS = setOf(
        "android", "data", "system", "proc", "dev", "vendor", "storage", "sdcard", "mnt",
        "dcim", "pictures", "movies", "music", "recordings", "podcasts", "audiobooks", "ringtones", "alarms", "notifications",
    )

    // Plain characters only for the folder of a port: the storage takes some names written with other ones (an invisible character in "Android") for the same folder.
    private val FOLDER = Regex("^[A-Za-z0-9_][A-Za-z0-9 ._+()&'-]*(?<![ .])$")

    /** What the id of a port, or of a source of its files, may be: it names files and folders of GamePort. */
    fun isId(id: String): Boolean = ID.matches(id)

    fun problems(manifest: PortManifest): List<String> = buildList {
        if (manifest.schemaVersion != SUPPORTED_SCHEMA) add("schema version ${manifest.schemaVersion} is not supported")
        if (!ID.matches(manifest.id)) add("id '${manifest.id}' is not a lowercase slug")
        if (manifest.name.isBlank()) add("name is empty")
        if (manifest.formFactors.isEmpty() || !FORM_FACTORS.containsAll(manifest.formFactors)) add("form factors must be vr or flat")
        if (manifest.status !in STATUSES) add("status '${manifest.status}' is unknown")
        if (manifest.category !in CATEGORIES) add("category '${manifest.category}' is unknown")
        if (manifest.review.status !in REVIEW) add("review status '${manifest.review.status}' is unknown")
        manifest.compat.forEach { compat ->
            if (compat.family !in FAMILIES) add("device family '${compat.family}' is unknown")
            if (compat.level !in LEVELS) add("compatibility level '${compat.level}' is unknown")
            if (compat.level == "verified" && compat.verifiedOn.isNullOrBlank()) add("a verified compatibility needs the date it was verified")
        }
        listOfNotNull(manifest.media.cover, manifest.media.icon, manifest.media.hero).forEach { file ->
            if (!isConfinedRelative(file.path) || !file.path.lowercase().let { it.endsWith(".png") || it.endsWith(".jpg") || it.endsWith(".webp") }) {
                add("picture '${file.path}' is not an image inside the catalog")
            }
            if (!SHA256.matches(file.sha256)) add("picture '${file.path}' has no SHA-256")
        }
        addAll(apkProblems(manifest.apk))
        manifest.data?.let { addAll(dataProblems(it, manifest.apk.packageName)) }
    }

    private fun apkProblems(apk: ApkSpec): List<String> = buildList {
        if (apk.source.type != "github-release") add("APK source '${apk.source.type}' is not supported")
        if (!REPO.matches(apk.source.repo) || apk.source.repo.split('/').any { it == "." || it == ".." }) add("APK repository '${apk.source.repo}' is not owner/name")
        if (apk.assetPattern.isBlank() || '/' in apk.assetPattern || ".." in apk.assetPattern) add("asset pattern is not a file name pattern")
        apk.variants.forEach { variant ->
            if (variant.family !in FAMILIES) add("APK variant family '${variant.family}' is unknown")
            if (variant.assetPattern.isBlank() || '/' in variant.assetPattern || ".." in variant.assetPattern) add("APK variant pattern is not a file name pattern")
        }
        apk.packageName?.let { if (!PACKAGE.matches(it)) add("package name '$it' is not valid") }
        apk.signerSha256?.let { if (!SHA256.matches(it)) add("signer fingerprint is not a SHA-256") }
    }

    private fun dataProblems(data: DataSpec, packageName: String?): List<String> = buildList {
        val ids = data.sources.map { it.id }
        if (ids.size != ids.toSet().size) add("data source ids are not unique")
        ids.filterNot(::isId).forEach { add("data source id '$it' is not a lowercase slug") }
        data.sources.forEach { source ->
            if (source.type == "steam" && source.platform != SourcePlatform.PC_STEAM) add("a Steam source is a PC (Steam) source")
            if (source.type !in SOURCE_TYPES) add("data source type '${source.type}' is unknown")
            if (source.type == "steam" && (source.appId ?: 0) <= 0) add("Steam source '${source.id}' has no app id")
            if (source.depots.any { it <= 0 }) add("source '${source.id}' names a depot that is not a number")
            source.requires.filter { it !in ids }.forEach { add("source '${source.id}' requires unknown source '$it'") }
            source.keyFiles.filterNot(::isConfinedRelative).forEach { add("key file '$it' goes outside the game folder") }
            source.rename.forEach { (from, to) -> if (!isConfinedRelative(from) || '/' in from || (to.isNotEmpty() && (!isConfinedRelative(to) || '/' in to))) add("rename '$from' to '$to' goes outside the game folder") }
            source.include.filterNot(::isConfinedPattern).forEach { add("include pattern '$it' goes outside the game folder") }
        }
        data.anyOf.filter { it !in ids }.forEach { add("anyOf names unknown source '$it'") }
        data.verify.map { it.path }.filterNot(::isConfinedRelative).forEach { add("verify path '$it' goes outside the destination") }
        if (data.verify.any { file -> file.demoSizeBytes.any { it <= 0 } }) add("the size of a demo is not a size")
        data.destination?.let { destination ->
            if (destination.strategy !in STRATEGIES) add("destination strategy '${destination.strategy}' is unknown")
            val path = destination.path
            when (destination.strategy) {
                "obb-folder" -> if (path != null && !isPlainFolder(path)) add("destination '$path' goes outside the allowed folder")
                "root-folder" -> if (path == null || !isAllowedRoot(path)) add("root destination '$path' is not allowed")
                // GamePort never writes there, it only says where a computer has to copy: the port's own folder can be named, and no other one of an app.
                "adb-only" -> if (path != null && !isAllowedFolder(path) && !isOwnFolder(path, packageName)) add("destination '$path' is not allowed")
                else -> if (path != null && !isAllowedFolder(path)) add("destination '$path' is not allowed")
            }
        }
    }

    /** A relative path with no way out of the folder it is joined to. */
    fun isConfinedRelative(path: String): Boolean =
        path.isNotBlank() && '\\' !in path && ':' !in path && path.none { it.isISOControl() } && path.split('/').none { it.isEmpty() || it == "." || it == ".." }

    private fun isConfinedPattern(pattern: String) = isConfinedRelative(pattern)

    /** A fixed folder at the root of the storage, not one of the system's or of the apps' own. */
    fun isAllowedRoot(path: String): Boolean = path.startsWith("/") && isAllowedFolder(path.removePrefix("/"))

    /** A folder of the storage, by its path from the root of it, that is not one of the system's, of the apps' own or of the player's pictures and sounds. */
    fun isAllowedFolder(path: String): Boolean = isPlainFolder(path) && path.substringBefore('/').lowercase(java.util.Locale.ROOT) !in FORBIDDEN_ROOTS

    private fun isPlainFolder(path: String) = isConfinedRelative(path) && path.split('/').all(FOLDER::matches)

    private fun isOwnFolder(path: String, packageName: String?) =
        packageName != null && isPlainFolder(path) && listOf("data", "obb", "media").any { (path + "/").startsWith("Android/$it/$packageName/") }

    /** Whether the port can be installed by GamePort: it has what is needed to check the APK, and was looked at by a person. */
    fun isInstallable(manifest: PortManifest): Boolean =
        problems(manifest).isEmpty() && manifest.review.status == "reviewed" &&
            !manifest.apk.packageName.isNullOrBlank() && !manifest.apk.signerSha256.isNullOrBlank()
}
