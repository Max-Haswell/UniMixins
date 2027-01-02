package io.github.legacymoddingmc.unimixins.all;

import cpw.mods.fml.common.Mod;

/**
 * This is only here so unimixins shows up in the mod list GUI as a single mod.
 * RFG replaces the version token with the internal mod version. The merged
 * mcmod.info uses the same value (without a "v" prefix, so Forge
 * version-range checks like {@code unimixins@[0.3.2,)} pass).
 */
@Mod(modid = "unimixins", version = "VERSION", acceptableRemoteVersions = "*")
@net.minecraftforge.fml.common.Mod(modid = "unimixins", version = "VERSION", acceptableRemoteVersions = "*")
public class AllModule {
}
