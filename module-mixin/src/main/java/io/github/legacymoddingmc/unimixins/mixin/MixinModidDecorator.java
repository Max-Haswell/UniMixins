package io.github.legacymoddingmc.unimixins.mixin;

// Reference: https://github.com/FabricMC/fabric-loader/blob/2a378f1c563b6ec96ae6620a278ecd23fa09da0f/src/main/java/net/fabricmc/loader/impl/launch/FabricMixinBootstrap.java

import com.google.gson.Gson;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import net.minecraft.launchwrapper.Launch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.transformer.Config;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.util.*;

/**
 * Decorates mixin configs with the first modid read from the <tt>mcmod.info</tt> of the enclosing jar, so they can be
 * used in Mixin error messages.
 */
public final class MixinModidDecorator {

    private static final Logger logger = LogManager.getLogger();
    private static final Gson GSON = new Gson();

    public static final String KEY_MOD_ID = "fabric-modId";

    private static volatile Map<String, String> jarNameToModid;

    private MixinModidDecorator() {}

    public static void apply() {
        // FML has added all mods containing the Mixin tweaker to the class path at this point, so we only need to scan
        // the class path one time.
        if(jarNameToModid == null) {
            jarNameToModid = createJarNameToModidMap();

            // A method handle that can be used anywhere to trigger a refresh. This should be called whenever mixin
            // configs are added later.
            Launch.blackboard.put("unimixins.mixinModidDecorator.refresh", (Runnable)MixinModidDecorator::apply);
        }

        for (Config config : Mixins.getConfigs()) {
            if(!config.getConfig().hasDecoration(KEY_MOD_ID)) {
                URL resource = Launch.classLoader.getResource(config.getName());
                if (resource != null) {
                    String jarName = getJarNameFromResourceUrl(resource);
                    if (jarName != null) {
                        String modid = jarNameToModid.get(jarName);
                        if (modid != null) {
                            config.getConfig().decorate(KEY_MOD_ID, modid);
                        }
                    }
                }
            }
        }
    }

    private static Map<String, String> createJarNameToModidMap() {
        final long startNanos = System.nanoTime();
        Map<String, String> map = new HashMap<>();
        // Membership set for createUniqueModid: passed map.values() would make
        // every jar scan all previously registered modids (O(n^2) overall).
        Set<String> uniqueModids = new HashSet<>();
        List<URL> resources;
        try {
            resources = Collections.list(Launch.classLoader.getResources("mcmod.info"));
        } catch (java.io.IOException e) {
            logger.warn("Failed to enumerate mcmod.info resources, mod names will not be shown in errors.", e);
            return map;
        }
        for (URL url : resources) {
            String fileName = getJarNameFromResourceUrl(url);
            if (fileName != null) {
                try {
                    String modid = readFirstModid(url);
                    // Skip empty modids too: a broken mcmod.info with
                    // "modid":"" must not claim the empty unique id (and
                    // then force every later real collision suffix astray).
                    if (modid != null && !modid.isEmpty()) {
                        String uniqueModid = createUniqueModid(modid, uniqueModids);
                        // putIfAbsent: two jars sharing one file name must
                        // not let the later one clobber the first modid; only
                        // track the unique id when this jar actually won.
                        if (map.putIfAbsent(fileName, uniqueModid) == null) {
                            uniqueModids.add(uniqueModid);
                        }
                    }
                } catch (Exception e) {
                    // One broken mcmod.info must not abort the whole map
                    logger.warn("Failed to read mcmod.info at " + url, e);
                }
            }
        }
        // Startup profiling: this scan grows with the number of mods.
        logger.debug("Built the jar-to-modid map ({} jars) in {} ms", map.size(), (System.nanoTime() - startNanos) / 1000000L);
        return map;
    }

    /**
     * Creates a modid that is unique and is a valid Java identifier. Required because Fabric's Mixin may put the modid
     * in method names.
     */
    // Package-private for tests.
    static String createUniqueModid(String modid, Collection<String> registeredModids) {
        String sanitizedModid = "";

        // Replace invalid characters with a underscore
        // Valid characters are the same as in Fabric, but we allow capitalized letters too, and we don't allow dashes
        for(int i = 0; i < modid.length(); i++) {
            char c = modid.charAt(i);
            boolean valid = i == 0 ? isValidLetter(c) : isValidLetter(c) || isValidDigit(c);
            sanitizedModid += valid ? c : '_';
        }
        modid = sanitizedModid;

        // Add a numeric suffix in case of a name conflict
        int discriminator = 1;
        while(registeredModids.contains(modid)) {
            discriminator++;
            modid = sanitizedModid + "_" + discriminator;
        }

        return modid;
    }

    private static boolean isValidLetter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isValidDigit(char c) {
        return (c >= '0' && c <= '9') || c == '_';
    }

    /**
     * Reads only the first entry's modid from an mcmod.info, stopping as soon
     * as it is found instead of inflating and fully parsing the whole file
     * (this runs once per jar on the classpath during startup, so with many
     * mods the full parse adds up). Anything unexpected (odd shapes, lenient
     * JSON the strict streaming reader rejects) falls back to the full parse
     * in {@link #parseMcmodInfo(URL)}, so the result matches the old behaviour
     * on every file the old code handled. Returns null when the file has no
     * first-entry modid. Package-private for tests.
     */
    static String readFirstModid(URL url) {
        try {
            return readFirstModidStreaming(url);
        } catch (Exception e) {
            List<ModMetadata> metas = parseMcmodInfo(url);
            return metas != null && !metas.isEmpty() ? metas.get(0).modid : null;
        }
    }

    private static String readFirstModidStreaming(URL url) throws IOException {
        try (JsonReader reader = new JsonReader(new InputStreamReader(url.openStream(), java.nio.charset.StandardCharsets.UTF_8))) {
            if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                reader.beginArray();
                if (reader.peek() == JsonToken.END_ARRAY) {
                    return null;
                }
                return readModidFromObject(reader);
            }
            if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                reader.beginObject();
                while (reader.peek() != JsonToken.END_OBJECT) {
                    String name = reader.nextName();
                    if ("modList".equals(name)) {
                        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                            throw new IOException("mcmod.info modList is not an array");
                        }
                        reader.beginArray();
                        if (reader.peek() == JsonToken.END_ARRAY) {
                            return null;
                        }
                        return readModidFromObject(reader);
                    }
                    reader.skipValue();
                }
                return null;
            }
            throw new IOException("Unexpected mcmod.info root token: " + reader.peek());
        }
    }

    // Scans one mod object for its top-level "modid" key. skipValue consumes
    // nested structures whole, so a "modid" key inside a nested object can
    // never be mistaken for the mod's own id.
    private static String readModidFromObject(JsonReader reader) throws IOException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            throw new IOException("mcmod.info mod entry is not an object");
        }
        reader.beginObject();
        while (reader.peek() != JsonToken.END_OBJECT) {
            String name = reader.nextName();
            if ("modid".equals(name)) {
                if (reader.peek() != JsonToken.STRING) {
                    throw new IOException("mcmod.info modid is not a string");
                }
                return reader.nextString();
            }
            reader.skipValue();
        }
        return null;
    }

    private static List<ModMetadata> parseMcmodInfo(URL url) {
        try {
            String content;
            try (InputStreamReader reader = new InputStreamReader(url.openStream(), java.nio.charset.StandardCharsets.UTF_8)) {
                StringBuilder sb = new StringBuilder();
                char[] buf = new char[4096];
                int n;
                while ((n = reader.read(buf)) != -1) {
                    sb.append(buf, 0, n);
                }
                content = sb.toString();
            }
            // Single parse: branch on the first non-whitespace character instead
            // of parsing into a JsonElement tree first and then again into the
            // target type (this runs once per jar on the classpath).
            if (content.trim().startsWith("[")) {
                ModMetadata[] metas = GSON.fromJson(content, ModMetadata[].class);
                return metas != null ? Arrays.asList(metas) : Arrays.asList();
            }
            ModMetadataCollection collection = GSON.fromJson(content, ModMetadataCollection.class);
            return collection != null && collection.modList != null ? collection.modList : Arrays.asList();
        } catch (Exception e) {
            logger.warn("Failed to parse mcmod.info at " + url + ": " + e);
        }
        return Arrays.asList();
    }

    private static String getJarNameFromResourceUrl(URL url) {
        String path = url.getPath();
        // The jar/entry separator is the LAST "!/": an earlier "!/" inside a
        // directory name must not truncate the jar path.
        int separatorIdx = path.lastIndexOf("!/");
        if (separatorIdx >= 0) {
            String filePath = path.substring(0, separatorIdx);
            String[] parts = filePath.split("/");
            if (parts.length != 0) {
                return parts[parts.length - 1];
            }
        }
        return null;
    }

    private static class ModMetadata {
        String modid;
    }

    private static class ModMetadataCollection {
        List<ModMetadata> modList;
    }

}
