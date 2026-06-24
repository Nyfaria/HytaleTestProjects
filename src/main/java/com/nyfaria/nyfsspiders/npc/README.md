# Hytale Wall Climbing System - NyfsSpiders

A wall-climbing motion controller for Hytale NPCs (like spiders) that allows entities to climb walls and walk on ceilings.

## How It Works

### Key Integration Points with Hytale's A* Pathfinding

1. **`is2D() = false`**: This tells Hytale's A* pathfinder to use 26-directional (3D) pathfinding instead of 8-directional (2D). This allows paths that go up/down walls.

2. **`probeMove()`**: The most critical method. The A* pathfinder calls this to test if a path segment is valid. For climbing to work:
   - When hitting a wall, we slide along the surface instead of stopping
   - Returns the total distance that can be traveled

3. **`componentSelector = (1, 1, 1)`**: Uses all 3 dimensions for distance calculation, enabling true 3D pathfinding.

4. **`waypointDistance/waypointDistanceSquared`**: Uses full 3D Euclidean distance, not just horizontal.

## Files

### MotionControllerClimb.java
The main motion controller that handles wall climbing movement.

**Key Methods:**
- `is2D()` - Returns false for 3D pathfinding
- `probeMove()` - Tests movement for A* pathfinding
- `computeMove()` - Calculates per-tick movement
- `executeMove()` - Applies movement with collision

**Configuration Parameters (JSON):**
```json
{
  "Type": "Climb",
  "ClimbSpeed": 7.0,
  "MaxVerticalSpeed": 12.0,
  "Acceleration": 12.0,
  "MaxRotationSpeed": 240.0,
  "Gravity": 10.0,
  "SurfaceProbeDistance": 0.5
}
```

### ClimbDirection.java
Simple enum for the 6 cardinal directions used in surface detection.

## Usage

1. Add the Climb motion controller to your NPC's MotionControllerList:
```json
"MotionControllerList": [
  {
    "Type": "Climb",
    "ClimbSpeed": 7.0
  },
  {
    "Type": "Walk"
  }
]
```

2. The spider will automatically use the Climb controller (first in list) and can pathfind in 3D.

