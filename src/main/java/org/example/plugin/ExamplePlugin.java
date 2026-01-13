package org.example.plugin;

import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.event.events.entity.LivingEntityBreakBlockEvent;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;

import javax.annotation.Nonnull;

/**
 * This class serves as the entrypoint for your plugin. Use the setup method to register into game registries or add
 * event listeners.
 */
public class ExamplePlugin extends JavaPlugin {

    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();
    private PackLoader packLoader;

    public ExamplePlugin(@Nonnull JavaPluginInit init) {
        super(init);
        LOGGER.atInfo().log("Hello from " + this.getName() + " version " + this.getManifest().getVersion().toString());
        this.packLoader = PackLoader.init(this, "ExamplePack", "ExamplePack.zip");
    }

    @Override
    protected void setup() {
        LOGGER.atInfo().log("Setting up plugin " + this.getName());
        this.packLoader.inject();
        this.getCommandRegistry().registerCommand(new ExampleCommand(this.getName()));
        this.getEventRegistry().registerGlobal(LivingEntityBreakBlockEvent.class, this::onLivingBreakBlockEvent);
    }

    @Override
    protected void shutdown() {
        this.packLoader.cleanup();
    }

    private void onLivingBreakBlockEvent(LivingEntityBreakBlockEvent ctx) {
        if (ctx.getEntity() instanceof Player player) {
            player.sendMessage(Message.raw("Player " + player.getDisplayName() + " broke a block at " + ctx.getTargetBlock().toString()));
        }
    }
}