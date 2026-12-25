package makamys.mixingasm;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.legacymoddingmc.unimixins.common.abstraction.ComparableVersion;
import io.github.legacymoddingmc.unimixins.mixingasm.MixingasmModule;
import makamys.mixingasm.api.MixinSafeTransformer;
import org.apache.commons.io.IOUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.MixinEnvironment;

import makamys.mixingasm.api.IMixinSafeTransformer;
import makamys.mixingasm.api.TransformerInclusions;
import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.launchwrapper.Launch;
import org.spongepowered.asm.service.ITransformerProvider;
import org.spongepowered.asm.service.MixinService;

public class Mixingasm {
    
    public static final String MODID = "mixingasm";
    public static final Logger LOGGER = LogManager.getLogger(MODID);
    
    public static void run() {
        final long startNanos = System.nanoTime();
        MixingasmModule.init();
        List<String> badTransformers = getBadTransformers();
        LOGGER.debug("Excluding transformers: " + badTransformers);
        for(String badTransformer : badTransformers) {
            addTransformerExclusion(badTransformer);
        }
        // Startup profiling: covers the config-file reads and the
        // transformer scan above.
        LOGGER.debug("Mixingasm initialisation took {} ms", (System.nanoTime() - startNanos) / 1000000L);
    }

    private static void addTransformerExclusion(String transformer) {
        String mixinVersion = (String)Launch.blackboard.get("mixin.initialised");
        if(mixinVersion != null && new ComparableVersion(mixinVersion).compareTo(new ComparableVersion("0.8.5")) >= 0) {
            ITransformerProvider transformers = MixinService.getService().getTransformerProvider();
            if(transformers != null) {
                transformers.addTransformerExclusion(transformer);
            }
        } else {
            MixinEnvironment.getCurrentEnvironment().addTransformerExclusion(transformer);
        }
    }
    
    private static boolean isValidClassPattern(String pattern) {
        return !pattern.startsWith(":");
    }
    
    private static List<String> getBadTransformers() {
        List<String> dynamicTransformerInclusionPatterns = TransformerInclusions.getTransformerInclusionList();
        LOGGER.debug("Dynamic transformer inclusion pattern list: " + dynamicTransformerInclusionPatterns);
        
        List<String> badTransformers = new ArrayList<>();
        
        List<String> transformerInclusionPatterns = Stream.of(
                readConfig("transformer_inclusion_list_default.txt").stream(),
                readConfig("transformer_inclusion_list.txt").stream(),
                dynamicTransformerInclusionPatterns.stream())
                .flatMap(i -> i)
                .filter(Mixingasm::isValidClassPattern)
                .collect(Collectors.toList());
        
        List<String> transformerExclusionPatterns = 
                readConfig("transformer_exclusion_list.txt").stream()
                .filter(Mixingasm::isValidClassPattern)
                .collect(Collectors.toList());
        
        for(IClassTransformer trans : Launch.classLoader.getTransformers()) {
            String canonicalName = trans.getClass().getCanonicalName();
            // getCanonicalName() is null for anonymous/local/array (e.g. lambda) classes
            String name = canonicalName != null ? canonicalName : trans.getClass().getName();
            boolean included = false;
            if((included = (transformerInclusionPatterns.stream().anyMatch(p -> patternMatches(name, p))
                    || trans instanceof IMixinSafeTransformer
                    || trans.getClass().isAnnotationPresent(MixinSafeTransformer.class)))
                    && transformerExclusionPatterns.stream().noneMatch(p -> patternMatches(name, p))) {
                LOGGER.debug("      Trusting transformer " + name);
            } else {
                LOGGER.debug("  Not trusting transformer " + name + (included ? " (because it was excluded via the config)" : ""));
                badTransformers.add(name);
            }
        }
        return badTransformers;
    }

    private static boolean patternMatches(String str, String patternStr) {
        if (str == null || patternStr == null) {
            return false;
        }
        // Wildcard matching without regex: '*' matches any (possibly empty) sequence,
        // every other character is matched literally. This way regex metacharacters
        // in user config patterns can neither throw PatternSyntaxException nor mis-match.
        int sIdx = 0;
        int pIdx = 0;
        int starIdx = -1;
        int match = 0;
        while (sIdx < str.length()) {
            if (pIdx < patternStr.length() && patternStr.charAt(pIdx) == str.charAt(sIdx)) {
                sIdx++;
                pIdx++;
            } else if (pIdx < patternStr.length() && patternStr.charAt(pIdx) == '*') {
                starIdx = pIdx++;
                match = sIdx;
            } else if (starIdx != -1) {
                pIdx = starIdx + 1;
                match++;
                sIdx = match;
            } else {
                return false;
            }
        }
        while (pIdx < patternStr.length() && patternStr.charAt(pIdx) == '*') {
            pIdx++;
        }
        return pIdx == patternStr.length();
    }
    
    private static List<String> readConfig(String name){
        ConfigHelper helper = new ConfigHelper(MODID);
        File minecraftHome = Launch.minecraftHome != null ? Launch.minecraftHome : new File(".");
        File listFile = new File(minecraftHome, "config/" + MODID + "/" + name);
        
        File parentDir = listFile.getParentFile();
        if (parentDir != null && !parentDir.exists() && !parentDir.mkdirs()) {
            LOGGER.warn("Failed to create config directory {}", parentDir);
        }
        
        List<String> lines = listFile.exists() ? readConfigLines(listFile) : null;
        // Regenerate from the bundled default when the file is missing,
        // carries the legacy :replaceableFile marker, ended up empty (the
        // game crashed while the default was being copied, leaving an
        // empty inclusion list and a near-undebuggable crash later), or -
        // for the *_default.txt file only - has not opted out via an
        // active :doNotReplace line. Non-default files without markers
        // are user-editable and left untouched for backwards compatibility.
        // Note: no blanket isEmpty() check for the user-editable files - a
        // comments-only (effectively empty) inclusion/exclusion list is a
        // legitimate state and must not be rewritten on every launch. An
        // empty *_default.txt is still caught by the :doNotReplace check
        // below, since an empty list contains no opt-out marker.
        boolean overwrite = lines == null
                || lines.contains(":replaceableFile")
                || (name.endsWith("_default.txt") && !lines.contains(":doNotReplace"));

        if(overwrite) {
            helper.createDefaultConfigFileIfMissing(listFile, true);
            lines = readConfigLines(listFile);
        }
        
        return lines;
    }
    
    private static List<String> readConfigLines(File file){
        try (InputStreamReader fr = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)){
            return IOUtils.readLines(fr).stream()
                    .map(l -> l.contains("#") ? l.substring(0, l.indexOf('#')) : l)
                    .map(l -> l.trim())
                    .filter(l -> !l.isEmpty())
                    .collect(Collectors.toList());
        } catch(Exception e) {
            LOGGER.error("Failed to read {}", file, e);
        }
        return Arrays.asList();
    }
    
}
