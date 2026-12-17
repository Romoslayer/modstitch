package dev.isxander.modstitch.base.forgegradle

import dev.isxander.modstitch.base.extensions.modstitch
import dev.isxander.modstitch.util.NotExistsDelegate
import net.minecraftforge.gradle.MinecraftExtensionForProject
import org.gradle.api.Action
import org.gradle.api.Project
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import org.gradle.kotlin.dsl.*
import javax.inject.Inject

interface BaseForgeGradleExtension {
    /**
     * The version of Forge to use, e.g. `26.2-65.1.8`.
     * Modstitch adds `net.minecraftforge:forge:<forgeVersion>` through ForgeGradle's Mavenizer.
     */
    val forgeVersion: Property<String>

    /**
     * The underlying ForgeGradle extension: `minecraft`.
     */
    val minecraftExtension: MinecraftExtensionForProject

    /**
     * Configures the underlying ForgeGradle extension `minecraft` (runs, access transformers, mappings).
     */
    fun configureMinecraft(action: Action<MinecraftExtensionForProject>)

    /**
     * Creates ForgeGradle's `client` and `server` runs, both in the project's `run` directory; the server
     * run gets `--nogui`. ForgeGradle only knows the launch settings for these two names.
     */
    fun defaultRuns(client: Boolean = true, server: Boolean = true)
}

open class BaseForgeGradleExtensionImpl @Inject constructor(
    objects: ObjectFactory,
    @Transient private val project: Project,
) : BaseForgeGradleExtension {
    override val forgeVersion: Property<String> = objects.property()

    override val minecraftExtension: MinecraftExtensionForProject
        get() = project.extensions.getByType<MinecraftExtensionForProject>()

    override fun configureMinecraft(action: Action<MinecraftExtensionForProject>) =
        action.execute(minecraftExtension)

    override fun defaultRuns(client: Boolean, server: Boolean) {
        val runDir = project.layout.projectDirectory.dir("run")
        configureMinecraft {
            runs {
                if (client) maybeCreate("client").workingDir.convention(runDir)
                if (server) maybeCreate("server").apply {
                    workingDir.convention(runDir)
                    // Forge's own server run has no --nogui, so a dev server would open the Swing console window.
                    args("--nogui")
                }
            }
        }
    }
}

open class BaseForgeGradleExtensionDummy : BaseForgeGradleExtension {
    override val forgeVersion: Property<String> by NotExistsDelegate()
    override val minecraftExtension: MinecraftExtensionForProject by NotExistsDelegate()

    override fun configureMinecraft(action: Action<MinecraftExtensionForProject>) {}
    override fun defaultRuns(client: Boolean, server: Boolean) {}
}

val Project.msForgegradle: BaseForgeGradleExtension
    get() = extensions.getByType<BaseForgeGradleExtension>()
fun Project.msForgegradle(block: BaseForgeGradleExtension.() -> Unit) {
    if (project.modstitch.isForgeGradle) {
        msForgegradle.block()
    }
}
