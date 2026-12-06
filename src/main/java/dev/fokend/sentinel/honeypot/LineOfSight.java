package dev.fokend.sentinel.honeypot;

/**
 * Conservative "could the player see any part of this block" test on a voxel grid.
 *
 * <p>A block can only be seen through one of its faces whose neighbour is not occluding. For every such face
 * that faces the eye, rays are cast to the face centre and four inset points; the block is visible if any ray
 * reaches it without crossing another occluding block (Amanatides-Woo voxel traversal). A block with no exposed
 * face (fully enclosed in rock) is never visible.</p>
 */
public final class LineOfSight {

    private static final double FACE_EPSILON = 1.0E-3;
    private static final double INSET = 0.35;
    private static final double[][] SAMPLES = {
            {0, 0}, {INSET, INSET}, {INSET, -INSET}, {-INSET, INSET}, {-INSET, -INSET}
    };
    private static final int[][] FACES = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private LineOfSight() {
    }

    public static boolean isExposed(VoxelView view, BlockPos pos) {
        for (int[] f : FACES) {
            if (!view.isOccluding(pos.x() + f[0], pos.y() + f[1], pos.z() + f[2])) {
                return true;
            }
        }
        return false;
    }

    public static boolean isVisible(VoxelView view, double eyeX, double eyeY, double eyeZ, BlockPos target, double maxDistance) {
        if (target.distanceSqToCenter(eyeX, eyeY, eyeZ) > (maxDistance + 1.0) * (maxDistance + 1.0)) {
            return false;
        }
        if (BlockPos.ofDouble(eyeX, eyeY, eyeZ).equals(target)) {
            return true;
        }
        for (int[] f : FACES) {
            if (view.isOccluding(target.x() + f[0], target.y() + f[1], target.z() + f[2])) {
                continue; // this face is covered by a neighbouring block
            }
            // Centre of the face, nudged a hair inside the target block.
            double cx = target.x() + 0.5 + f[0] * (0.5 - FACE_EPSILON);
            double cy = target.y() + 0.5 + f[1] * (0.5 - FACE_EPSILON);
            double cz = target.z() + 0.5 + f[2] * (0.5 - FACE_EPSILON);
            // Face must point towards the eye, otherwise it is a back face.
            double toEye = (eyeX - cx) * f[0] + (eyeY - cy) * f[1] + (eyeZ - cz) * f[2];
            if (toEye <= 0.0) {
                continue;
            }
            // The two axes lying in the face plane.
            int normalAxis = f[0] != 0 ? 0 : (f[1] != 0 ? 1 : 2);
            int axisA = (normalAxis + 1) % 3;
            int axisB = (normalAxis + 2) % 3;
            for (double[] s : SAMPLES) {
                double[] p = {cx, cy, cz};
                p[axisA] += s[0];
                p[axisB] += s[1];
                if (rayReaches(view, eyeX, eyeY, eyeZ, p[0], p[1], p[2], target)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Walks the voxels from the eye to (px,py,pz); true if the target voxel is reached before any occluder. */
    static boolean rayReaches(VoxelView view, double x0, double y0, double z0,
                              double px, double py, double pz, BlockPos target) {
        double dx = px - x0;
        double dy = py - y0;
        double dz = pz - z0;
        int x = (int) Math.floor(x0);
        int y = (int) Math.floor(y0);
        int z = (int) Math.floor(z0);
        int stepX = dx > 0 ? 1 : (dx < 0 ? -1 : 0);
        int stepY = dy > 0 ? 1 : (dy < 0 ? -1 : 0);
        int stepZ = dz > 0 ? 1 : (dz < 0 ? -1 : 0);
        double tDeltaX = stepX == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
        double tDeltaY = stepY == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
        double tDeltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
        double tMaxX = stepX == 0 ? Double.POSITIVE_INFINITY : ((stepX > 0 ? (x + 1 - x0) : (x0 - x)) * tDeltaX);
        double tMaxY = stepY == 0 ? Double.POSITIVE_INFINITY : ((stepY > 0 ? (y + 1 - y0) : (y0 - y)) * tDeltaY);
        double tMaxZ = stepZ == 0 ? Double.POSITIVE_INFINITY : ((stepZ > 0 ? (z + 1 - z0) : (z0 - z)) * tDeltaZ);

        int guard = 0;
        while (guard++ < 512) {
            if (tMaxX < tMaxY && tMaxX < tMaxZ) {
                if (tMaxX > 1.0) break;
                x += stepX;
                tMaxX += tDeltaX;
            } else if (tMaxY < tMaxZ) {
                if (tMaxY > 1.0) break;
                y += stepY;
                tMaxY += tDeltaY;
            } else {
                if (tMaxZ > 1.0) break;
                z += stepZ;
                tMaxZ += tDeltaZ;
            }
            if (x == target.x() && y == target.y() && z == target.z()) {
                return true;
            }
            if (view.isOccluding(x, y, z)) {
                return false;
            }
        }
        return x == target.x() && y == target.y() && z == target.z();
    }
}
