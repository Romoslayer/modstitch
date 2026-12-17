package dev.isxander.modstitch.publishing.forgegradle

import dev.isxander.modstitch.base.extensions.modstitch
import dev.isxander.modstitch.publishing.PublishingCommonImpl
import dev.isxander.modstitch.publishing.msPublishing
import org.gradle.api.Project

class PublishingForgeGradleImpl : PublishingCommonImpl<Nothing>() {
    override fun apply(target: Project) {
        super.apply(target)

        target.modstitch.onEnable {
            target.msPublishing.mpp {
                modLoaders.add("forge")
            }
        }
    }
}
