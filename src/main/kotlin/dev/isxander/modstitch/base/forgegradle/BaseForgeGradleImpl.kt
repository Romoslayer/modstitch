package dev.isxander.modstitch.base.forgegradle

import dev.isxander.modstitch.base.BaseCommonImpl
import dev.isxander.modstitch.base.FutureNamedDomainObjectProvider
import dev.isxander.modstitch.base.extensions.modstitch
import dev.isxander.modstitch.util.Platform
import dev.isxander.modstitch.util.PlatformExtensionInfo
import dev.isxander.modstitch.util.addCamelCasePrefix
import dev.isxander.modstitch.util.afterSuccessfulEvaluate
import net.minecraftforge.gradle.ForgeGradleExtension
import net.minecraftforge.gradle.MinecraftExtensionForProject
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.tasks.testing.junitplatform.JUnitPlatformOptions
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.*
import org.gradle.language.jvm.tasks.ProcessResources

/**
 * Forge on unobfuscated Minecraft (26.1 and newer), built with ForgeGradle 7.
 *
 * Older Forge versions use the `moddevgradle-legacy` platform. Differences from the other platforms:
 * - Forge reads mixin configs from the jar manifest (`MixinConfigs`), not from `mods.toml`, and dev runs
 *   get them as `--mixin.config` arguments.
 * - Forge ships upstream Mixin 0.8.x, which knows no compatibility level past `JAVA_21`, so higher levels
 *   in the mixin configs are lowered to `JAVA_21` in the built resources.
 * - Access transformers, jar-in-jar and unit testing are not wired up yet and fail the build if used.
 */
class BaseForgeGradleImpl : BaseCommonImpl<BaseForgeGradleExtension>(
    Platform.ForgeGradle,
    AppendForgeMetadataTask::class.java,
) {
    override val platformExtensionInfo = PlatformExtensionInfo(
        "msForgegradle",
        BaseForgeGradleExtension::class,
        BaseForgeGradleExtensionImpl::class,
        BaseForgeGradleExtensionDummy::class,
    )

    override fun apply(target: Project) {
        createRealPlatformExtension(target)!!
        super.apply(target)

        val modstitch = target.modstitch
        modstitch._namedJarTaskName = "jar"
        modstitch._finalJarTaskName = "jar"
        modstitch.modLoaderManifest.convention(Platform.ForgeGradle.modManifest)

        // Nothing is appended to Forge's mods.toml (mixins go in the manifest). With ForgeGradle's
        // merge-source-sets, classes and resources share one folder, which Gradle would otherwise flag
        // as an undeclared dependency of this task on compileJava.
        target.tasks.named<AppendForgeMetadataTask>("appendModMetadata") {
            setSource(emptyList<Any>())
        }

        val minecraft = target.extensions.getByType<MinecraftExtensionForProject>()
        val fg = target.extensions.getByType<ForgeGradleExtension>()
        minecraft.mavenizer(target.repositories)
        target.repositories.maven(fg.forgeMaven)
        target.repositories.maven(fg.minecraftLibsMaven)

        // The Forge dependency resolves through Mavenizer. It lives in its own configuration so that it
        // reaches the compile and runtime classpaths without being published in the mod's POM.
        val forgeConfiguration = target.configurations.create("modstitchForge") {
            isCanBeResolved = false
            isCanBeConsumed = false
        }
        target.configurations.named("compileClasspath") { extendsFrom(forgeConfiguration) }
        target.configurations.named("runtimeClasspath") { extendsFrom(forgeConfiguration) }

        // Dev runs load classes from folders, so Mixin cannot read the configs from the jar manifest.
        minecraft.runs.configureEach {
            args(target.provider { modstitch.mixin.configs.map { "--mixin.config=${it.config.get()}" } })
        }

        target.tasks.named<ProcessResources>("processResources") {
            val configNames = target.provider { modstitch.mixin.configs.map { it.config.get() } }
            inputs.property("modstitchMixinConfigs", configNames)
            filesMatching("*.mixins.json") {
                if (name in configNames.get()) {
                    filter { line -> line.replace(Regex("\"compatibilityLevel\"(\\s*):(\\s*)\"JAVA_(2[2-9]|[3-9]\\d)\""), "\"compatibilityLevel\"$1:$2\"JAVA_21\"") }
                }
            }
        }

        modstitch.runs.whenObjectAdded {
            target.logger.warn("Modstitch: `modstitch.runs` is not supported on the forgegradle platform; use `msForgegradle.defaultRuns()` or `configureMinecraft { runs { ... } }`. Ignoring run '$name'.")
        }
    }

    override fun finalize(target: Project) {
        val ext = target.extensions.getByType<BaseForgeGradleExtension>()
        ext.forgeVersion.finalizeValueOnRead()
        val forgeVersion = ext.forgeVersion.orNull
            ?: error("Modstitch: set `msForgegradle.forgeVersion` (e.g. `modstitch.forgegradle { forgeVersion = \"26.2-65.1.8\" }`).")
        val minecraft = target.extensions.getByType<MinecraftExtensionForProject>()
        target.dependencies.addProvider("modstitchForge", minecraft.dependency("net.minecraftforge:forge:$forgeVersion").asProvider())

        val modstitch = target.modstitch
        val mixinConfigs = modstitch.mixin.configs.map { it.config.get() }
        if (mixinConfigs.isNotEmpty()) {
            val jarTasks = setOf("jar", modstitch.namedJarTask.name, modstitch.finalJarTask.name)
            target.tasks.withType<Jar>().matching { it.name in jarTasks }.configureEach {
                manifest.attributes["MixinConfigs"] = mixinConfigs.joinToString(",")
            }
        }

        super.finalize(target)
    }

    override fun applyClassTweaker(target: Project) {
        val modstitch = target.modstitch
        if (modstitch.classTweaker.isPresent) {
            error("Modstitch: class tweakers / access transformers are not supported on the forgegradle platform yet (found ${modstitch.classTweaker.get().asFile}).")
        }
    }

    override fun applyUnitTesting(target: Project, testFrameworkConfigure: Action<in JUnitPlatformOptions>) {
        throw UnsupportedOperationException("Unit testing is not supported on the forgegradle platform.")
    }

    override fun applyPlugins(target: Project) {
        super.applyPlugins(target)
        target.pluginManager.apply("net.minecraftforge.gradle")
    }

    override fun createProxyConfigurations(target: Project, configuration: FutureNamedDomainObjectProvider<Configuration>, defer: Boolean) {
        val proxyModConfigurationName = configuration.name.addCamelCasePrefix("modstitchMod")
        val proxyRegularConfigurationName = configuration.name.addCamelCasePrefix("modstitch")

        // already created
        if (target.configurations.find { it.name == proxyModConfigurationName } != null) {
            return
        }

        fun deferred(action: (Configuration) -> Unit) {
            if (!defer) return action(configuration.get())
            return target.afterSuccessfulEvaluate { action(configuration.get()) }
        }

        // Unobfuscated Minecraft: mod and non-mod dependencies need no remapping.
        listOf(proxyModConfigurationName, proxyRegularConfigurationName).forEach { name ->
            target.configurations.create(name) proxy@{
                deferred { it.extendsFrom(this@proxy) }
            }
        }
    }

    override fun configureJiJConfiguration(target: Project, configuration: Configuration) {
        target.afterSuccessfulEvaluate {
            if (configuration.dependencies.isNotEmpty()) {
                error("Modstitch: jar-in-jar (`modstitchJiJ`) is not supported on the forgegradle platform yet.")
            }
        }
    }

    override fun onEnable(target: Project, action: Action<Project>) {
        target.afterSuccessfulEvaluate(action)
    }
}
