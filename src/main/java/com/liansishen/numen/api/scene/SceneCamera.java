package com.liansishen.numen.api.scene;

import java.util.Optional;

import com.liansishen.numen.api.agent.llm.PictureGate;
import com.liansishen.numen.api.compat.Vec3d;

public record SceneCamera(Vec3d centre, Vec3d position, float yaw, float pitch, Projection projection, int width,
    int height, boolean showsHer, String facing) {

    public sealed interface Projection {

        record Perspective(float fovDegrees) implements Projection {}

        record Orthographic(float halfWidth) implements Projection {}
    }

    private static final double BODY_MIDDLE_BELOW_EYES = 0.7;
    private static final double MIN_HORIZONTAL_AIM = 1.0;
    private static final float PITCH_WORDED_FROM = 20f;

    private static final double BEHIND_BACK_PER_RANGE = 0.55;
    private static final double BEHIND_UP_PER_RANGE = 0.40;
    private static final float BEHIND_FOV = 70f;
    private static final int BEHIND_WIDTH = 1024;
    private static final int BEHIND_HEIGHT = 640;

    private static final double ABOVE_CLEARANCE = 2.0;
    private static final double ABOVE_MARGIN = 0.5;
    private static final int ABOVE_PIXELS_PER_BLOCK = 32;
    private static final int ABOVE_MIN_SIZE = 800;
    private static final int ABOVE_MAX_SIZE = PictureGate.MAX_EDGE;
    private static final float ABOVE_YAW = 180f;
    private static final float ABOVE_PITCH = 90f;
    private static final String ABOVE_FACING = "straight down, north is up";

    private static final float EYES_FOV = 85f;
    private static final int EYES_WIDTH = 1024;
    private static final int EYES_HEIGHT = 640;

    private static final String[] COMPASS = { "south", "south-west", "west", "north-west", "north", "north-east",
        "east", "south-east" };

    public static SceneCamera of(SceneRequest.View view, int range, Scene.Viewpoint her, Optional<Vec3d> other) {
        Vec3d eyes = new Vec3d(her.x(), her.y(), her.z());
        Vec3d centre = other.orElse(new Vec3d(her.x(), her.y() - BODY_MIDDLE_BELOW_EYES, her.z()));
        return switch (view) {
            case BEHIND -> behind(range, her, eyes, centre, other.isPresent());
            case ABOVE -> above(range, centre);
            case EYES -> eyes(her, eyes, centre, other.isPresent());
        };
    }

    private static SceneCamera behind(int range, Scene.Viewpoint her, Vec3d eyes, Vec3d centre, boolean aimedAtOther) {
        Vec3d forward = horizontalForward(her, eyes, centre, aimedAtOther);
        Vec3d position = centre.subtract(forward.scale(BEHIND_BACK_PER_RANGE * range))
            .add(0, BEHIND_UP_PER_RANGE * range, 0);
        float[] aim = aim(position, centre, her.yaw(), her.pitch());
        return new SceneCamera(
            centre,
            position,
            aim[0],
            aim[1],
            new Projection.Perspective(BEHIND_FOV),
            BEHIND_WIDTH,
            BEHIND_HEIGHT,
            true,
            facing(aim[0], aim[1]));
    }

    private static SceneCamera above(int range, Vec3d centre) {
        Vec3d position = new Vec3d(centre.x(), centre.y() + range + ABOVE_CLEARANCE, centre.z());
        double halfWidth = range + ABOVE_MARGIN;
        int size = Math.max(
            ABOVE_MIN_SIZE,
            Math.min(ABOVE_MAX_SIZE, (int) Math.round(2 * halfWidth * ABOVE_PIXELS_PER_BLOCK)));
        return new SceneCamera(
            centre,
            position,
            ABOVE_YAW,
            ABOVE_PITCH,
            new Projection.Orthographic((float) halfWidth),
            size,
            size,
            true,
            ABOVE_FACING);
    }

    private static SceneCamera eyes(Scene.Viewpoint her, Vec3d eyes, Vec3d centre, boolean aimedAtOther) {
        float[] aim = aimedAtOther ? aim(eyes, centre, her.yaw(), her.pitch()) : new float[] { her.yaw(), her.pitch() };
        return new SceneCamera(
            centre,
            eyes,
            aim[0],
            aim[1],
            new Projection.Perspective(EYES_FOV),
            EYES_WIDTH,
            EYES_HEIGHT,
            false,
            facing(aim[0], aim[1]));
    }

    public Vec3d sightFrom(Vec3d point) {
        if (projection instanceof Projection.Orthographic) {
            Vec3d forward = directionFromRotation(pitch, yaw);
            return point.subtract(forward.scale(point.subtract(position).dot(forward)));
        }
        return position;
    }

    private static Vec3d directionFromRotation(float pitch, float yaw) {
        double p = Math.toRadians(pitch);
        double y = Math.toRadians(-yaw);
        double cosY = Math.cos(y);
        double sinY = Math.sin(y);
        double cosP = Math.cos(p);
        double sinP = Math.sin(p);
        return new Vec3d(sinY * cosP, -sinP, cosY * cosP);
    }

    private static Vec3d horizontalForward(Scene.Viewpoint her, Vec3d eyes, Vec3d centre, boolean aimedAtOther) {
        if (aimedAtOther) {
            double dx = centre.x() - eyes.x();
            double dz = centre.z() - eyes.z();
            double length = Math.hypot(dx, dz);
            if (length >= MIN_HORIZONTAL_AIM) {
                return new Vec3d(dx / length, 0, dz / length);
            }
        }
        double yaw = Math.toRadians(her.yaw());
        return new Vec3d(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private static float[] aim(Vec3d from, Vec3d to, float fallbackYaw, float fallbackPitch) {
        Vec3d direction = to.subtract(from);
        if (direction.lengthSqr() < 1.0e-9) {
            return new float[] { fallbackYaw, fallbackPitch };
        }
        float yaw = (float) Math.toDegrees(Math.atan2(-direction.x(), direction.z()));
        float pitch = (float) -Math.toDegrees(Math.asin(direction.y() / direction.length()));
        return new float[] { yaw, pitch };
    }

    public static String facing(float yaw, float pitch) {
        String compass = COMPASS[Math.floorMod(Math.round(yaw / 45f), 8)];
        if (pitch > PITCH_WORDED_FROM) {
            return compass + " and down";
        }
        if (pitch < -PITCH_WORDED_FROM) {
            return compass + " and up";
        }
        return compass;
    }
}
