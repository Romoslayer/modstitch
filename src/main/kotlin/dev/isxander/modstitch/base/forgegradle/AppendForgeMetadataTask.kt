package dev.isxander.modstitch.base.forgegradle

import dev.isxander.modstitch.base.AppendModMetadataTask
import java.io.File

/**
 * Forge's `mods.toml` has no `[[mixins]]` table: mixin configs go in the jar manifest's
 * `MixinConfigs` attribute instead (see [BaseForgeGradleImpl]), so there is nothing to append.
 */
abstract class AppendForgeMetadataTask : AppendModMetadataTask() {
    override fun appendModMetadata(file: File) {}
}
