package io.github.legacymoddingmc.unimixins.common.config;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;

class PropertyCollection {

    private static final Logger LOGGER = LogManager.getLogger("unimixins");

    // We use a TreeMap so keys are automatically sorted
    private Map<String, PropertyToken> properties = new TreeMap<>();

    // Comment lines after the last property: they belong to no token, but
    // must survive a read-modify-write round trip instead of being lost.
    private final List<String> trailingComments = new ArrayList<>();

    public static PropertyCollection fromFile(File file) {
        PropertyCollection coll = new PropertyCollection();
        coll.readPropertyTokens(file);
        return coll;
    }

    private void readPropertyTokens(File file) {
        List<String> comment = new ArrayList<>();
        String prop = "";

        if (file.exists()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(file), java.nio.charset.StandardCharsets.UTF_8))) {
                int lineNumber = 0;
                while (true) {
                    String line = br.readLine();
                    lineNumber++;
                    if (line == null) break;

                    // Trim first, then skip blank lines: a line containing
                    // only spaces used to fall through to the property
                    // parse below and log a spurious "invalid property"
                    // warning for every such line.
                    line = line.trim();
                    if (line.isEmpty()) continue;

                    if (line.startsWith("#")) {
                        String text = line.substring(1).trim();
                        comment.add(text);
                        trailingComments.add(text);
                    } else {
                        prop = line;

                        try {
                            PropertyToken token = new PropertyToken(comment, prop);
                            properties.put(token.getKey(), token);
                        } catch (IllegalArgumentException e) {
                            // A single malformed line (e.g. hand-edited without '=') must not kill startup
                            LOGGER.warn("Skipping invalid property at {}:{}: {}", file, lineNumber, prop);
                        }

                        comment.clear();
                        trailingComments.clear();
                    }
                }
            } catch (IOException e) {
                LOGGER.error("Failed to read config file {}", file, e);
            }
        }
    }

    public void writeToFile(File file) {
        writePropertyTokens(file);
    }

    private void writePropertyTokens(File file) {
        boolean dirty = properties.values().stream().anyMatch(PropertyToken::isDirty);

        if(dirty) {
            File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            // Write to a sibling temp file and move it over the target, so a
            // crash/kill mid-write cannot leave a truncated properties file
            // behind (which would silently lose the other modules' keys
            // stored in the same file on the next start).
            File tmpFile = parent != null
                    ? new File(parent, file.getName() + ".tmp")
                    : new File(file.getName() + ".tmp");
            try {
                try (BufferedWriter bw = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmpFile), java.nio.charset.StandardCharsets.UTF_8))) {
                    for (Map.Entry<String, PropertyToken> e : properties.entrySet()) {
                        PropertyToken token = e.getValue();

                        for (String commentLine : token.getComment()) {
                            bw.write("# " + commentLine + "\n");
                        }
                        bw.write(token.getKey() + "=" + token.getValue() + "\n\n");
                    }
                    for (String commentLine : trailingComments) {
                        bw.write("# " + commentLine + "\n");
                    }
                }
                try {
                    Files.move(tmpFile.toPath(), file.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    // Filesystem cannot rename atomically (same-directory
                    // moves normally can): fall back to the plain replace.
                    Files.move(tmpFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException e) {
                LOGGER.error("Failed to write config file {}", file, e);
                try {
                    Files.deleteIfExists(tmpFile.toPath());
                } catch (IOException ignored) {
                    // Best effort cleanup of the temp file only.
                }
            }
        }
    }

    public PropertyToken get(String key) {
        return properties.get(key);
    }

    public void put(String key, PropertyToken token) {
        PropertyToken old = properties.get(key);
        if (!token.equals(old)) {
            properties.put(key, token);
            token.setDirty();
        }
    }
}
