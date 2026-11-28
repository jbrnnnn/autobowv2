package com.autobow;

import net.minecraft.item.BowItem;
import net.minecraft.util.math.Vec3d;

/** Balistik panah Minecraft: gravitasi 0.05/tick, drag 0.99/tick. */
final class BowMath {
    static final double GRAVITY = 0.05, DRAG = 0.99;

    record Solution(float yaw, float pitch, int ticks) {}

    private BowMath() {}

    static float pull(int ticks) { return BowItem.getPullProgress(ticks); }
    static double speed(int ticks) { return pull(ticks) * 3.0; }

    /** Tinggi panah saat menempuh jarak horizontal dh dengan sudut elevasi theta. */
    private static double heightAt(double speed, double theta, double dh, int[] ticksOut) {
        double vx = speed * Math.cos(theta), vy = speed * Math.sin(theta), x = 0, y = 0;
        for (int t = 1; t <= 400; t++) {
            double px = x, py = y;
            x += vx; y += vy;
            vx *= DRAG; vy = vy * DRAG - GRAVITY;
            if (x >= dh) {
                double f = (dh - px) / (x - px);
                ticksOut[0] = t;
                return py + (y - py) * f;
            }
            if (vx < 1e-4 || y < -300) break;
        }
        return -1e9; // panah jatuh sebelum sampai
    }

    /** Cari yaw/pitch (busur rendah) agar panah mengenai titik 'to'. null = di luar jangkauan. */
    static Solution solve(Vec3d from, Vec3d to, double speed) {
        if (speed < 0.3) return null;
        double dx = to.x - from.x, dz = to.z - from.z, dy = to.y - from.y;
        double dh = Math.hypot(dx, dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        if (dh < 0.3) return new Solution(yaw, dy > 0 ? -90f : 90f, 1);

        int[] t = new int[]{1};
        double lo = Math.toRadians(-80);
        double hi = Math.min(Math.toRadians(60), Math.atan(speed * speed / (GRAVITY * dh)));
        if (hi <= lo) return null;
        if (heightAt(speed, hi, dh, t) < dy) return null;
        for (int i = 0; i < 16; i++) {
            double mid = (lo + hi) * 0.5;
            if (heightAt(speed, mid, dh, t) < dy) lo = mid; else hi = mid;
        }
        heightAt(speed, hi, dh, t);
        return new Solution(yaw, (float) -Math.toDegrees(hi), t[0]);
    }
}
