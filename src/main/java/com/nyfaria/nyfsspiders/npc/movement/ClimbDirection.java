package com.nyfaria.nyfsspiders.npc.movement;

import com.hypixel.hytale.math.vector.Vector3d;
import javax.annotation.Nonnull;

public enum ClimbDirection {
    DOWN(0, -1, 0),
    UP(0, 1, 0),
    NORTH(0, 0, -1),
    SOUTH(0, 0, 1),
    WEST(-1, 0, 0),
    EAST(1, 0, 0);

    private final Vector3d normal;

    ClimbDirection(double x, double y, double z) {
        this.normal = new Vector3d(x, y, z);
    }

    @Nonnull
    public Vector3d getNormal() {
        return normal;
    }

    public static ClimbDirection fromNormal(Vector3d normal) {
        if (normal.y > 0.7) return UP;
        if (normal.y < -0.7) return DOWN;
        if (normal.x > 0.7) return EAST;
        if (normal.x < -0.7) return WEST;
        if (normal.z > 0.7) return SOUTH;
        if (normal.z < -0.7) return NORTH;
        return DOWN;
    }
}

