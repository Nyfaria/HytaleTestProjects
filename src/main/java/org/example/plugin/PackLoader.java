package org.example.plugin;

import com.hypixel.hytale.server.core.asset.AssetModule;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Hytale loads assets, models, textures, and other game elements from packs. While the game can not currently load
 * packs from a plugin, you can use the PackLoader to extract and inject packs as needed.
 */
public class PackLoader {

    private final Path dataDirectory;
    private final String packName;
    private final String fileName;

    public PackLoader(Path dataDirectory, String packName, String fileName) {
        this.dataDirectory = dataDirectory;
        this.packName = packName;
        this.fileName = fileName;
    }

    /**
     * Creates a pack loader that can handle extracting, injection, and cleanup of packs from a plugin.
     *
     * @param plugin   The plugin creating the loader.
     * @param packName The name of the pack.
     * @param fileName The name of the pack file to load.
     * @return A pack loader for the given pack.
     */
    public static PackLoader init(JavaPlugin plugin, String packName, String fileName) {
        try {
            final PackLoader loader = new PackLoader(plugin.getDataDirectory(), packName, fileName);
            loader.extract();
            return loader;
        }
        catch (IOException e) {
            throw new RuntimeException("Unable to create pack loader!", e);
        }
    }

    /**
     * Extracts the pack from within your plugin jar into the servers data directory. This should usually be done during
     * your plugins construction step.
     */
    public void extract() {
        try (final InputStream resourceAsStream = PackLoader.class.getResourceAsStream("/packs/" + this.fileName)) {
            if (resourceAsStream == null) {
                throw new IllegalStateException("Could not extract pack from packs/" + this.fileName + "! Pack is missing or incomplete.");
            }
            cleanup();
            Files.copy(resourceAsStream, this.dataDirectory.resolve(this.fileName));
        }
        catch (IOException e) {
            throw new RuntimeException("Failed to extract pack " + this.fileName, e);
        }
    }

    /**
     * Attempts to inject the pack from th servers data directory. This should be done within your plugins setup
     * method.
     */
    public void inject() {
        try {
            AssetModule.get().registerPack(this.packName, this.dataDirectory.resolve(this.fileName));
        }
        catch (Exception e) {
            throw new RuntimeException("Failed to register pack " + this.fileName, e);
        }
    }

    /**
     * Attempts to remove the pack from the data directory. Cleaning up ensures the server can start from a clean slate
     * next time and that the pack will not impact unrelated saves.
     */
    public void cleanup() {
        try {
            Files.deleteIfExists(this.dataDirectory.resolve(this.fileName));
        }
        catch (IOException e) {
            throw new RuntimeException("Failed to cleanup pack " + this.fileName, e);
        }
    }
}