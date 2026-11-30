package com.moodtools.hub.modules

import android.content.Context
import android.graphics.drawable.Drawable

data class ModuleConfig(
    val packageName: String,
    val title: String,
    val supportedVersions: Set<String>,
    val supportedAbis: Set<String>,
    val entryPoint: String?,
    val dexFile: String,
    val nativeFile: String,
    val iconFile: String?,
    val nonRootMethod: NonRootMethod = NonRootMethod.INJECTION,
    val rootMethod: RootMethod = RootMethod.INJECTION,
    /** Ordered, signed setup choices. The first item is the maintainer recommendation. */
    val nonRootMethods: List<NonRootMethod> = listOf(nonRootMethod),
    /** Device-local choice; never serialized into or trusted as module metadata. */
    val selectedNonRootMethod: NonRootMethod? = null,
    /** Android versionCode values explicitly supported by this add-on. Empty for legacy metadata. */
    val supportedVersionCodes: Set<Long> = emptySet(),
    /** Stable catalog identity. Null only for legacy/local modules that predate slug storage. */
    val catalogSlug: String? = null,
    /** Signed module capability; user consent is stored separately on the device. */
    val gmsCoreSupport: Boolean = false,
    val gmsCorePatch: GmsCorePatchRules? = null,
    /** Actual Android replacement, not a saved choice or signed setup capability. */
    val installedNonRootMethod: NonRootMethod? = null
) {
    val effectiveNonRootMethod: NonRootMethod
        get() = if (installedNonRootMethod == NonRootMethod.IDENTITY_SHELL &&
            nonRootMethod == NonRootMethod.DIRECT_PATCH && rootMethod == RootMethod.INJECTION) {
            // Removing a setup choice must not reinterpret an existing shell as the original game.
            NonRootMethod.IDENTITY_SHELL
        } else selectedNonRootMethod?.takeIf(nonRootMethods::contains) ?: nonRootMethod

    val offersNonRootMethodChoice: Boolean
        get() = nonRootMethods.size > 1

    init {
        require(gmsCorePatch == null || gmsCoreSupport) { "GmsCore patch rules require GmsCore support" }
        require(!gmsCoreSupport || NonRootMethod.DIRECT_PATCH in nonRootMethods) {
            "GmsCore support requires a direct-patch method"
        }
        require(nonRootMethods.isNotEmpty()) { "At least one non-root method is required" }
        require(nonRootMethods.distinct().size == nonRootMethods.size) {
            "Non-root methods must be unique"
        }
        require(nonRootMethods.first() == nonRootMethod) {
            "The recommended non-root method must be first"
        }
        require(nonRootMethods.size == 1 || nonRootMethods.toSet() == setOf(
            NonRootMethod.IDENTITY_SHELL,
            NonRootMethod.DIRECT_PATCH
        )) {
            "Multiple non-root methods are reserved for Shell and Patch compatibility"
        }
        require(supportedVersionCodes.all { it > 0L }) {
            "Supported game build numbers must be positive"
        }
        require(supportedVersionCodes.isEmpty() || supportedVersionCodes.size == supportedVersions.size) {
            "Every supported game version must have one build number"
        }
    }
}

internal fun moduleGmsCoreSupport(json: org.json.JSONObject, key: String): Boolean =
    if (!json.has(key)) false else json.get(key) as? Boolean
        ?: throw IllegalArgumentException("$key must be a boolean")

enum class NonRootMethod(val jsonValue: String, val displayName: String) {
    NONE("none", "Root only"),
    INJECTION("injection", "Injection"),
    DIRECT_PATCH("direct_patch", "Patch"),
    IDENTITY_SHELL("identity_shell", "Identity shell");

    companion object {
        fun fromJson(value: String?, packageName: String? = null): NonRootMethod {
            if (value.isNullOrBlank()) {
                // Transition support for the one direct-patch module released before this field
                // became part of module metadata. Explicit JSON always wins.
                return if (packageName == LEGACY_DIRECT_PATCH_PACKAGE) DIRECT_PATCH else INJECTION
            }
            return entries.firstOrNull { it.jsonValue == value.trim().lowercase() }
                ?: throw IllegalArgumentException("Unsupported non-root method: $value")
        }

        fun choicesFromJson(
            values: List<String>?,
            recommended: NonRootMethod
        ): List<NonRootMethod> {
            if (values == null) return listOf(recommended)
            require(values.isNotEmpty()) { "Non-root method choices must not be empty" }
            val choices = values.map { fromJson(it) }
            require(choices.distinct().size == choices.size) {
                "Non-root method choices must be unique"
            }
            require(choices.first() == recommended) {
                "The recommended non-root method must be the first choice"
            }
            require(choices.size == 1 || choices.toSet() == setOf(IDENTITY_SHELL, DIRECT_PATCH)) {
                "Only Shell and Patch may be offered together"
            }
            return choices
        }

        private const val LEGACY_DIRECT_PATCH_PACKAGE = "com.ChillyRoom.DungeonShooter"
    }
}

enum class RootMethod(val jsonValue: String, val displayName: String) {
    INJECTION("injection", "Injection"),
    EXTERNAL_CONTROLLER("external_controller", "Injector");

    companion object {
        fun fromJson(value: String?): RootMethod = entries.firstOrNull {
            it.jsonValue == value?.trim()?.lowercase()
        } ?: if (value.isNullOrBlank()) INJECTION
        else throw IllegalArgumentException("Unsupported root method: $value")
    }
}

internal fun resolveNonRootMethodChoice(
    module: ModuleConfig,
    saved: NonRootMethod?,
    installed: NonRootMethod?
): NonRootMethod = installed?.takeIf(module.nonRootMethods::contains)
    ?: saved?.takeIf(module.nonRootMethods::contains)
    ?: module.nonRootMethod

internal fun ModuleConfig.isVisibleInLauncher(rootMode: Boolean): Boolean =
    rootMode || nonRootMethod != NonRootMethod.NONE

data class LauncherMethodPresentation(
    val method: NonRootMethod,
    val displayName: String,
    val badgeLabel: String,
    val setupLabel: String,
    val fieldLabel: String,
    val badgeDescription: String,
    val explanationTitle: String,
    val explanation: String
)

internal fun launcherMethodPresentation(
    configuredNonRootMethod: NonRootMethod,
    rootMode: Boolean,
    rootMethod: RootMethod = RootMethod.INJECTION
): LauncherMethodPresentation = if (rootMode) {
    LauncherMethodPresentation(
        method = NonRootMethod.INJECTION,
        displayName = rootMethod.displayName,
        badgeLabel = if (rootMethod == RootMethod.EXTERNAL_CONTROLLER) "INJECTOR" else "INJECTION",
        setupLabel = "ROOT SETUP",
        fieldLabel = "Root method",
        badgeDescription = "Root method: ${rootMethod.displayName}",
        explanationTitle = if (rootMethod == RootMethod.EXTERNAL_CONTROLLER) {
            "How external control works"
        } else "How root injection works",
        explanation = if (rootMethod == RootMethod.EXTERNAL_CONTROLLER) {
            "Jester Mods hosts the menu outside the game, installs the verified game library with root, and opens the game normally."
        } else {
            "Jester Mods starts the installed game and injects the verified add-on through the root runtime. " +
                "The original game package and signing certificate stay unchanged."
        }
    )
} else if (
    rootMethod == RootMethod.EXTERNAL_CONTROLLER &&
    configuredNonRootMethod != NonRootMethod.NONE
) {
    LauncherMethodPresentation(
        method = NonRootMethod.INJECTION,
        displayName = "BlackBox controller",
        badgeLabel = "CONTROLLER",
        setupLabel = "NON-ROOT SETUP",
        fieldLabel = "Non-root method",
        badgeDescription = "Non-root method: BlackBox controller",
        explanationTitle = "How BlackBox control works",
        explanation = "Jester Mods installs the verified game library only inside BlackBox private storage and " +
            "hosts the menu outside the game process. The Android-installed game remains unchanged."
    )
} else when (configuredNonRootMethod) {
    NonRootMethod.NONE -> error("Root-only add-ons must not be presented in the non-root launcher")
    NonRootMethod.INJECTION -> LauncherMethodPresentation(
        method = NonRootMethod.INJECTION,
        displayName = NonRootMethod.INJECTION.displayName,
        badgeLabel = "INJECTION",
        setupLabel = "NON-ROOT SETUP",
        fieldLabel = "Non-root method",
        badgeDescription = "Non-root method: Injection",
        explanationTitle = "How non-root injection works",
        explanation = "Jester Mods opens the original game inside its managed runtime and loads the verified add-on " +
            "without rebuilding or replacing the installed game package."
    )
    NonRootMethod.DIRECT_PATCH -> LauncherMethodPresentation(
        method = NonRootMethod.DIRECT_PATCH,
        displayName = NonRootMethod.DIRECT_PATCH.displayName,
        badgeLabel = "PATCH",
        setupLabel = "NON-ROOT SETUP",
        fieldLabel = "Non-root method",
        badgeDescription = "Non-root method: Patch",
        explanationTitle = "How patched install works",
        explanation = "Jester Mods builds a verified game package with the add-on embedded, then Android installs it " +
            "in place of the Play-signed app. The first replacement erases local game data; later patch updates preserve it."
    )
    NonRootMethod.IDENTITY_SHELL -> LauncherMethodPresentation(
        method = NonRootMethod.IDENTITY_SHELL,
        displayName = NonRootMethod.IDENTITY_SHELL.displayName,
        badgeLabel = "SHELL",
        setupLabel = "NON-ROOT SETUP",
        fieldLabel = "Non-root method",
        badgeDescription = "Non-root method: Exact-package shell",
        explanationTitle = "How exact-package shell works",
        explanation = "Jester Mods preserves the original game APK bytes as a private payload, then installs a small " +
            "game-branded shell with the exact package identity required by protected games."
    )
}

/**
 * Presents every setup a dual-method add-on as its own badge until Android has an active
 * replacement. Once a shell or patch is installed, only that locked device setup is shown.
 */
internal fun launcherMethodBadgePresentations(
    module: ModuleConfig,
    rootMode: Boolean,
    installedNonRootMethod: NonRootMethod? = null
): List<LauncherMethodPresentation> {
    val lockedMethod = installedNonRootMethod?.takeIf {
        it in module.nonRootMethods || it == module.effectiveNonRootMethod
    }
    val presentation = launcherMethodPresentation(
        lockedMethod ?: module.effectiveNonRootMethod,
        rootMode,
        module.rootMethod
    )
    if (rootMode || !module.offersNonRootMethodChoice || lockedMethod != null) {
        return listOf(presentation)
    }
    return module.nonRootMethods.map { method ->
        launcherMethodPresentation(method, rootMode = false, rootMethod = module.rootMethod)
    }
}

/** The action the primary Library button will perform for the current installation. */
enum class LibraryLaunchAction {
    PLAY,
    PATCH_AND_INSTALL,
    UPDATE_PATCHED_INSTALL,
    RESTORE_OFFICIAL_FOR_SHELL,
    SHELL_AND_INSTALL
}

internal fun identityShellLaunchAction(
    installedIdentityShell: Boolean,
    installedDirectPatch: Boolean
): LibraryLaunchAction = when {
    installedIdentityShell -> LibraryLaunchAction.PLAY
    installedDirectPatch -> LibraryLaunchAction.RESTORE_OFFICIAL_FOR_SHELL
    else -> LibraryLaunchAction.SHELL_AND_INSTALL
}

data class CatalogModule(
    val config: ModuleConfig,
    val slug: String,
    val build: Long,
    val version: String,
    val notes: String?,
    val icon: CatalogIcon?,
    val installSource: GameInstallSource,
    val category: String = "Other",
    val tags: Set<String> = emptySet(),
    val featured: Boolean = false,
    val popularity: Long = 0L,
    val publishedAtEpochSeconds: Long? = null,
    val updatedAtEpochSeconds: Long? = null,
    val updateStatus: ModuleUpdateStatus = ModuleUpdateStatus.READY,
    val statusChangedAtEpochSeconds: Long? = null,
    val features: CatalogModuleFeatures? = null,
    val downloadSizeByAbi: Map<String, Long> = emptyMap(),
    val access: ModuleAccess = ModuleAccess.PUBLIC,
    val privateScope: String? = null,
    val privateCatalogCapability: String? = null
) {
    /** A retained companion artifact can belong to an older add-on release. */
    val compatibleDirectDownload: GameInstallSource.DirectDownload?
        get() = (installSource as? GameInstallSource.DirectDownload)?.takeIf {
            it.version in config.supportedVersions &&
                (config.supportedVersionCodes.isEmpty() || it.versionCode in config.supportedVersionCodes)
        }

    /** Google Play remains an alternative even when this catalog entry supplies a game package. */
    val playStoreUrl: String
        get() = (installSource as? GameInstallSource.PlayStore)?.url
            ?: "https://play.google.com/store/apps/details?id=${config.packageName}"
}

enum class ModuleAccess(val catalogValue: String) {
    PUBLIC("public"),
    LIMITED("limited"),
    PRIVATE("private");

    companion object {
        fun fromPublicCatalog(value: String?): ModuleAccess = when (value?.trim()?.lowercase()) {
            null, "" -> PUBLIC
            LIMITED.catalogValue -> LIMITED
            else -> error("Unsupported public add-on access")
        }
    }
}

enum class ModuleUpdateStatus(val catalogValue: String) {
    READY("ready"),
    UPDATING("updating");

    companion object {
        fun fromCatalog(value: String?): ModuleUpdateStatus = when (value?.trim()?.lowercase()) {
            null, "", READY.catalogValue -> READY
            UPDATING.catalogValue -> UPDATING
            else -> error("Unsupported add-on update status")
        }
    }
}

data class CatalogModuleFeatures(
    val path: String,
    val count: Int
)

data class ModuleFeatureGroup(
    val title: String,
    val features: List<String>
)

data class CatalogIcon(
    val path: String,
    val cachePath: String?,
    val sha256: String,
    val size: Long
)

data class PlayStoreVersionStatus(
    val latestVersion: String?,
    val latestVersionCode: Long? = null,
    val listingUpdatedAtEpochSeconds: Long?,
    val updateAvailable: Boolean?,
    val checkedAtEpochSeconds: Long,
    val checkedDay: Long,
    val stale: Boolean = false,
    val apkPureDownload: com.moodtools.hub.networking.APKPureDownload? = null
) {
    fun versionCodeFor(module: ModuleConfig): Long? = latestVersionCode
        ?: module.supportedVersionCodes.singleOrNull()?.takeIf {
            updateAvailable == false &&
                module.supportedVersions.singleOrNull() == latestVersion
        }

    // The server hint is based on the published catalog, which can lag a locally staged module.
    // Re-evaluate an exact Google Play version against the module the launcher actually resolved.
    fun isSupportedBy(module: ModuleConfig): Boolean? {
        if (latestVersion != null && latestVersion !in module.supportedVersions) return false
        if (module.supportedVersionCodes.isEmpty()) {
            return latestVersion?.let { true } ?: updateAvailable?.not()
        }
        val versionCode = versionCodeFor(module) ?: return null
        if (versionCode !in module.supportedVersionCodes) return false
        return true
    }
}

sealed interface GameInstallSource {
    data class PlayStore(val url: String) : GameInstallSource

    data class DirectDownload(
        val path: String,
        val versionCode: Long,
        val version: String,
        val size: Long,
        val sha256: String,
        val signingCertificateSha256: String,
        val format: GamePackageFormat = GamePackageFormat.APK
    ) : GameInstallSource
}

enum class GamePackageFormat(val catalogValue: String, val extension: String) {
    APK("apk", "apk"),
    APKS("apks", "apks")
}

enum class ModuleInstallStatus {
    UNSUPPORTED_DEVICE,
    GAME_NOT_INSTALLED,
    UNSUPPORTED_VERSION,
    UNSUPPORTED_ABI,
    AVAILABLE,
    INSTALLED,
    UPDATE_AVAILABLE,
    BROKEN_INSTALL
}

enum class LibraryGameStatus {
    RUNNING,
    READY,
    UPDATE_AVAILABLE,
    REPAIR_NEEDED,
    GAME_REQUIRED,
    UNSUPPORTED_VERSION,
    UNSUPPORTED_ABI
}

data class ModuleListing(
    val catalog: CatalogModule,
    val game: InstalledGame?,
    val installedBuild: Long,
    val installedComplete: Boolean,
    val deviceArchitectureSupported: Boolean = true,
    val deviceAbis: Set<String> = catalog.config.supportedAbis,
    val playStoreVersionStatus: PlayStoreVersionStatus? = null,
    val privateAccessExpiresAtEpochSeconds: Long? = null
) {
    val privateAccessProtected: Boolean
        get() = catalog.privateScope != null

    val limitedAccess: Boolean
        get() = catalog.access == ModuleAccess.LIMITED && !privateAccessProtected

    val playStoreVersionSupported: Boolean?
        get() = playStoreVersionStatus?.isSupportedBy(catalog.config)

    val playStoreListingDetected: Boolean
        get() = playStoreVersionStatus != null

    val apkPureDownload: com.moodtools.hub.networking.APKPureDownload?
        get() {
            val versions = catalog.config.supportedVersions.toList()
            val versionCodes = catalog.config.supportedVersionCodes.toList()
            return playStoreVersionStatus?.apkPureDownload?.takeIf { download ->
                download.supportedAbis.any { it in catalog.config.supportedAbis && it in deviceAbis } &&
                    versions.indices.any { index ->
                        versions[index] == download.version && versionCodes.getOrNull(index) == download.versionCode
                    }
            }
        }

    val configuredGameSourceAvailable: Boolean
        get() = when (catalog.installSource) {
            is GameInstallSource.DirectDownload -> catalog.compatibleDirectDownload != null
            is GameInstallSource.PlayStore -> playStoreVersionSupported == true
        }

    val installedGameNewerThanSupported: Boolean
        get() = game?.let { installed ->
            !installed.versionSupported && catalog.config.supportedVersionCodes.maxOrNull()
                ?.let { installed.versionCode > it } == true
        } == true

    val supportedGameSearchUrl: String
        get() = "https://www.google.com/search?q=" + java.net.URLEncoder.encode(
            "${catalog.config.title} ${catalog.config.supportedVersions.sorted().joinToString(" OR ")} APK",
            "UTF-8"
        )

    val playStoreUpdateInProgress: Boolean
        get() = playStoreVersionSupported == false &&
            catalog.updateStatus == ModuleUpdateStatus.UPDATING

    val playStoreOutdatedWarning: Boolean
        get() = playStoreVersionSupported == false && !playStoreUpdateInProgress

    val status: ModuleInstallStatus
        get() = when {
            !deviceArchitectureSupported -> ModuleInstallStatus.UNSUPPORTED_DEVICE
            game == null -> ModuleInstallStatus.GAME_NOT_INSTALLED
            !game.versionSupported -> ModuleInstallStatus.UNSUPPORTED_VERSION
            !game.abiSupported -> ModuleInstallStatus.UNSUPPORTED_ABI
            !installedComplete && installedBuild > 0 -> ModuleInstallStatus.BROKEN_INSTALL
            !installedComplete -> ModuleInstallStatus.AVAILABLE
            installedBuild < catalog.build -> ModuleInstallStatus.UPDATE_AVAILABLE
            else -> ModuleInstallStatus.INSTALLED
        }
}

data class InstalledGame(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val label: String,
    val icon: Drawable?,
    val module: ModuleConfig,
    val versionSupported: Boolean,
    val abi: String,
    val abiSupported: Boolean
) {
    val moduleSupported: Boolean
        get() = versionSupported && abiSupported
}

/** A persistent Library member backed by downloaded Jester support. */
data class LibraryGame(
    val module: ModuleConfig,
    val game: InstalledGame?,
    val listing: ModuleListing?,
    val installedBuild: Long,
    val installedComplete: Boolean,
    val localTest: Boolean = false,
    val lastLaunchedAtEpochMillis: Long = 0L,
    val running: Boolean = false,
    val launchAction: LibraryLaunchAction = LibraryLaunchAction.PLAY,
    /** Detects the replacement currently installed on Android, independent of saved preference. */
    val installedNonRootMethod: NonRootMethod? = null,
    val playStoreVersionStatus: PlayStoreVersionStatus? = listing?.playStoreVersionStatus,
    val privateScope: String? = listing?.catalog?.privateScope,
    val privateAccessExpiresAtEpochSeconds: Long? = listing?.privateAccessExpiresAtEpochSeconds
) {
    val requiresOfficialGameRefresh: Boolean
        get() = status == LibraryGameStatus.UNSUPPORTED_VERSION &&
            (installedNonRootMethod == NonRootMethod.IDENTITY_SHELL ||
                installedNonRootMethod == NonRootMethod.DIRECT_PATCH)

    val privateAccessProtected: Boolean
        get() = privateScope != null

    val limitedAccess: Boolean
        get() = listing?.limitedAccess == true && !privateAccessProtected

    val packageName: String
        get() = module.packageName

    val moduleIdentity: String
        get() = listing?.catalog?.slug ?: module.catalogSlug ?: packageName

    val title: String
        get() = module.title

    val playStoreUpdateInProgress: Boolean
        get() = playStoreVersionStatus?.isSupportedBy(module) == false &&
            listing?.catalog?.updateStatus == ModuleUpdateStatus.UPDATING

    val playStoreOutdatedWarning: Boolean
        get() = playStoreVersionStatus?.isSupportedBy(module) == false &&
            !playStoreUpdateInProgress

    val status: LibraryGameStatus
        get() = when {
            running && game?.moduleSupported == true && installedComplete -> LibraryGameStatus.RUNNING
            game == null -> LibraryGameStatus.GAME_REQUIRED
            !game.versionSupported -> LibraryGameStatus.UNSUPPORTED_VERSION
            !game.abiSupported -> LibraryGameStatus.UNSUPPORTED_ABI
            !installedComplete -> LibraryGameStatus.REPAIR_NEEDED
            localTest -> LibraryGameStatus.READY
            listing != null && installedBuild < listing.catalog.build -> LibraryGameStatus.UPDATE_AVAILABLE
            else -> LibraryGameStatus.READY
    }
}

internal fun installedModuleUpdates(games: List<LibraryGame>): List<LibraryGame> = games.filter { game ->
    val availableBuild = game.listing?.catalog?.build ?: return@filter false
    !game.localTest &&
        game.installedComplete &&
        game.installedBuild > 0L &&
        availableBuild > game.installedBuild
}

internal fun isInstalledCatalogPublication(
    module: CatalogModule,
    inLibrary: Boolean,
    installedSlug: String?,
    installedPrivateScope: String?,
    packagePublicationCount: Int
): Boolean {
    if (!inLibrary) return false
    if (installedSlug != null) return installedSlug == module.slug
    if (installedPrivateScope != null) return installedPrivateScope == module.privateScope
    return packagePublicationCount == 1
}

internal fun sortLibraryGames(games: List<LibraryGame>): List<LibraryGame> = games.sortedWith(
    compareBy<LibraryGame, String>(String.CASE_INSENSITIVE_ORDER) { it.title }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.moduleIdentity }
)

/**
 * Uses a locally staged config for a catalog package while retaining catalog-only packages and
 * appending local-only test modules. The stable order of each input is preserved; presentation
 * layers apply their own explicit A-Z order.
 */
internal fun mergeCatalogAndLocalModuleConfigs(
    catalogConfigs: List<ModuleConfig>,
    localConfigs: List<ModuleConfig>
): List<ModuleConfig> {
    val localByPackage = localConfigs.associateBy(ModuleConfig::packageName)
    val catalogPackages = catalogConfigs.mapTo(hashSetOf(), ModuleConfig::packageName)
    return catalogConfigs.map { localByPackage[it.packageName] ?: it } +
        localConfigs.filter { it.packageName !in catalogPackages }
}

/** Local TEST metadata describes the artifact under test and takes precedence over the catalog. */
internal fun installedModuleConfig(
    catalogConfig: ModuleConfig,
    localConfig: ModuleConfig?,
    localTest: Boolean
): ModuleConfig = localConfig
    ?.takeIf { localTest && it.packageName == catalogConfig.packageName }
    ?: catalogConfig

internal fun toggleLibrarySelection(selected: Set<String>, packageName: String): Set<String> =
    if (packageName in selected) selected - packageName else selected + packageName

internal fun toggleVisibleLibrarySelection(
    selected: Set<String>,
    visiblePackages: Set<String>
): Set<String> = if (visiblePackages.isNotEmpty() && visiblePackages.all(selected::contains)) {
    selected - visiblePackages
} else {
    selected + visiblePackages
}

interface MenuPlugin {
    fun onLaunch(context: PluginContext)
}

data class PluginContext(
    val hostContext: Context,
    val packageName: String,
    val moduleDirectory: String,
    val executionMode: String
)
