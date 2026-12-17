package dev.isxander.modstitch.shadow.forgegradle

import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import dev.isxander.modstitch.base.extensions.modstitch
import dev.isxander.modstitch.shadow.ShadowCommonImpl
import dev.isxander.modstitch.shadow.devlib
import org.gradle.api.NamedDomainObjectProvider
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.PublishArtifact
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.tasks.TaskProvider
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.*

/**
 * Same layout as ModDevGradle: the shadow jar is a `dev-fat` dev library and a plain `forgeJar`
 * repackages it as the final, published jar. Forge needs no jar-in-jar step or reobfuscation here.
 */
class ShadowForgeGradleImpl : ShadowCommonImpl<Nothing>() {
    override fun configureShadowTask(
        target: Project,
        shadowTask: TaskProvider<ShadowJar>,
        shadeConfiguration: NamedDomainObjectProvider<Configuration>
    ) {
        super.configureShadowTask(target, shadowTask, shadeConfiguration)

        shadowTask {
            archiveClassifier = "dev-fat"
            devlib()
        }

        val forgeJar = target.tasks.register<Jar>("forgeJar") {
            group = "build"
            from(target.zipTree(shadowTask.map { it.archiveFile }))
            dependsOn(shadowTask)
        }
        target.artifacts.add(JavaPlugin.API_ELEMENTS_CONFIGURATION_NAME, forgeJar)
        target.artifacts.add(JavaPlugin.RUNTIME_ELEMENTS_CONFIGURATION_NAME, forgeJar)
        target.artifacts { add("archives", forgeJar) }
        target.tasks["assemble"].dependsOn(forgeJar)

        target.modstitch._namedJarTaskName = "forgeJar"
        target.modstitch._finalJarTaskName = "forgeJar"

        target.afterEvaluate {
            // Removes the original (disabled) jar from the configurations so it doesn't get published.
            val jarTask = tasks.getByName(JavaPlugin.JAR_TASK_NAME) as Jar
            for (configurationName in arrayOf(
                JavaPlugin.API_ELEMENTS_CONFIGURATION_NAME,
                JavaPlugin.RUNTIME_ELEMENTS_CONFIGURATION_NAME
            )) {
                configurations.getByName(configurationName).artifacts.removeIf { artifact: PublishArtifact ->
                    artifact.file.absolutePath == jarTask.archiveFile.get().asFile.absolutePath
                            && artifact.buildDependencies.getDependencies(null).contains(jarTask)
                }
            }
        }
    }
}
