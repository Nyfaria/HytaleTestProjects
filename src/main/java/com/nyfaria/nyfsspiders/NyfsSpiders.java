package com.nyfaria.nyfsspiders;

import com.hypixel.hytale.logger.HytaleLogger;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import com.hypixel.hytale.server.npc.NPCPlugin;
import com.hypixel.hytale.server.npc.asset.builder.*;
import com.hypixel.hytale.server.npc.movement.controllers.*;
import com.nyfaria.nyfsspiders.npc.movement.*;

import javax.annotation.Nonnull;

public class NyfsSpiders extends JavaPlugin {

    private static final HytaleLogger LOGGER = HytaleLogger.forEnclosingClass();

    public NyfsSpiders(@Nonnull JavaPluginInit init) {
        super(init);
        LOGGER.atInfo().log("Hello from " + this.getName() + " version " + this.getManifest().getVersion().toString());
    }

    @Override
    protected void setup() {
        LOGGER.atInfo().log("Setting up plugin " + this.getName());

        BuilderManager builderManager = NPCPlugin.get().getBuilderManager();
        BuilderFactory<MotionController> motionControllerFactory = builderManager.getFactory(MotionController.class);
        motionControllerFactory.add("Climb", MotionControllerClimb.BuilderMotionControllerClimb::new);
        LOGGER.atInfo().log("Registered Climb motion controller successfully!");

    }

    @Override
    protected void start() {
        LOGGER.atInfo().log("Starting plugin " + this.getName());

        try {
            BuilderManager builderManager = NPCPlugin.get().getBuilderManager();
            BuilderFactory<MotionController> motionControllerFactory = builderManager.getFactory(MotionController.class);

            if (!motionControllerFactory.getBuilderNames().contains("Climb")) {
                motionControllerFactory.add("Climb", MotionControllerClimb.BuilderMotionControllerClimb::new);
                LOGGER.atInfo().log("Registered Climb motion controller in start()!");
            }
        } catch (Exception e) {
            LOGGER.atSevere().withCause(e).log("Failed to register Climb motion controller!");
        }

        LOGGER.atInfo().log("NyfsSpiders plugin started - wall climbing enabled!");
    }
}