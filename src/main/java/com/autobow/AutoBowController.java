package com.autobow;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Otak Auto Bow. Dipanggil sekali per client tick.
 * Alur: scan target -> pastikan bow/arrow -> cek durabilitas -> pilih target yang punya
 * garis tembak -> prediksi + balistik -> charge -> lepas saat charge cukup & bidikan sudah terkirim.
 */
public final class AutoBowController {
    public enum State { OFF, SEARCHING, CHARGING, NO_ARROWS, NO_BOW, BOW_CRITICAL, PAUSED }

    // ---- status untuk HUD ----
    public static State state = State.OFF;
    public static String targetName = "";
    public static double targetDist;
    public static float bowPercent = -1;
    public static int bowRemaining;
    public static boolean durWarn, durCritical;
    public static float chargeProgress;

    private static final class Track { Vec3d pos; Vec3d vel; long tick; }
    private static final class Cand { LivingEntity e; double dist; double score; Vec3d vel; }
    private record Shot(LivingEntity target, float yaw, float pitch, boolean reachable) {}

    private static final Map<Integer, Track> tracks = new HashMap<>();
    private static final List<Cand> cands = new ArrayList<>();

    private static long tickCount;
    private static int targetId = -1, lastNameId = -2;
    private static int cooldown, lostTicks, noTargetTicks, lastArrowCheck = -100;
    private static int originalSlot = -1, autoSlot = -1, pendingRestore = -1;
    private static boolean aimedPrev, hasArrows = true, warned, warnedCrit;
    /** true jika mod yang "menahan" tombol klik kanan (agar Minecraft tidak melepas bow sendiri). */
    private static boolean keyHeld;

    private AutoBowController() {}

    public static void tick(MinecraftClient mc) {
        AutoBowConfig cfg = AutoBowConfig.get();
        ClientPlayerEntity p = mc.player;
        ClientWorld w = mc.world;
        tickCount++;

        if (p == null || w == null || mc.interactionManager == null) { fullReset(); return; }

        if (pendingRestore >= 0) { // langkah kedua dari "batal charge" lewat ganti slot
            p.getInventory().setSelectedSlot(pendingRestore);
            pendingRestore = -1; cooldown = 2;
            return;
        }

        if (!cfg.enabled) {
            if (state != State.OFF) cancelUse(mc, p);
            if (keyHeld) holdUse(mc, false);
            state = State.OFF; targetId = -1; aimedPrev = false; durWarn = false;
            if (!tracks.isEmpty()) tracks.clear();
            return;
        }

        // Menu jeda di singleplayer membekukan dunia: tidak ada yang bisa dilakukan, tahan saja statusnya.
        // Membuka layar (ESC/chat/inventory) melepas semua tombol -> tahan lagi tiap tick selama charge.
        if (keyHeld) mc.options.useKey.setPressed(true);
        if (mc.isPaused()) return;

        boolean blockedByScreen = mc.currentScreen != null && !cfg.runInBackground;
        if (blockedByScreen || p.isSpectator() || !p.isAlive()) {
            if (usingBow(p)) cancelUse(mc, p);
            holdUse(mc, false);
            state = State.PAUSED; aimedPrev = false;
            return;
        }
        if (p.isUsingItem() && !(p.getActiveItem().getItem() instanceof BowItem)) { // sedang makan/minum dll
            state = State.PAUSED; aimedPrev = false;
            return;
        }
        if (cooldown > 0) { cooldown--; return; }

        boolean charging = usingBow(p);
        if (!charging && keyHeld) holdUse(mc, false);
        if (!charging) { aimedPrev = false; chargeProgress = 0; }

        // hemat CPU: saat idle, scan tiap 2 tick
        if (!charging && state == State.SEARCHING && (tickCount & 1) == 0) return;
        if (tickCount % 100 == 0) sweepTracks();

        if (cfg.whitelist.isEmpty()) { state = State.SEARCHING; clearTarget(); return; }

        scan(p, w, cfg);
        if (cands.isEmpty()) { onNoTarget(mc, p, cfg, charging, 6); return; }
        noTargetTicks = 0;

        // ---- bow ----
        Hand hand = bowHand(p);
        if (hand == null) {
            if (cfg.autoSelectBow) {
                int slot = bestBowSlot(p, cfg, -1, cfg.safeStop);
                if (slot >= 0) {
                    if (originalSlot < 0) originalSlot = p.getInventory().getSelectedSlot();
                    p.getInventory().setSelectedSlot(slot); autoSlot = slot; cooldown = 2;
                    return;
                }
            }
            state = State.NO_BOW; bowPercent = -1; durWarn = false;
            return;
        }
        ItemStack bow = p.getStackInHand(hand);

        // ---- durabilitas ----
        int max = bow.getMaxDamage();
        int rem = max - bow.getDamage();
        boolean creative = p.isCreative();
        bowRemaining = rem;
        bowPercent = max > 0 ? 100f * rem / max : 100f;
        boolean warn = !creative && bowPercent <= cfg.warnPercent;
        boolean crit = !creative && rem <= cfg.criticalDurability;
        if (warn && !warned) { warned = true; playWarning(mc, p, crit, rem, bowPercent); }
        if (!warn) warned = false;
        if (crit && !warnedCrit) { warnedCrit = true; if (warned) playWarning(mc, p, true, rem, bowPercent); }
        if (!crit) warnedCrit = false;
        durWarn = warn; durCritical = crit;

        if (crit && cfg.safeStop && !charging) {
            if (cfg.autoSelectBow && hand == Hand.MAIN_HAND) { // coba bow lain yang masih sehat
                int cur = p.getInventory().getSelectedSlot();
                int alt = bestBowSlot(p, cfg, cur, true);
                if (alt >= 0) {
                    if (originalSlot < 0) originalSlot = cur;
                    p.getInventory().setSelectedSlot(alt); autoSlot = alt; cooldown = 2;
                    return;
                }
            }
            state = State.BOW_CRITICAL; clearTarget();
            return;
        }

        // ---- arrow (dicek tiap 10 tick) ----
        if (!charging && tickCount - lastArrowCheck >= 10) {
            hasArrows = !p.getProjectileType(bow).isEmpty();
            lastArrowCheck = (int) tickCount;
        }
        if (!charging && !hasArrows) { state = State.NO_ARROWS; return; }

        // ---- pilih target yang benar-benar bisa ditembak ----
        int use = charging ? p.getItemUseTime() : 0;
        int need = cfg.fullCharge ? 20 : Math.max(3, Math.min(19, cfg.minChargeTicks));
        int aimTicks = charging ? Math.min(20, use + 1) : need;

        Shot shot = null;
        int tried = 0;
        for (Cand c : cands) {
            if (tried++ >= 5) break;
            shot = evaluate(c, p, w, cfg, aimTicks);
            if (shot != null) break;
        }

        Cand first = cands.get(0);
        if (shot == null) { // ada mob tapi terhalang / di luar jangkauan balistik
            setTarget(first.e, first.dist);
            aimedPrev = false;
            if (charging) {
                state = State.CHARGING;
                chargeProgress = BowMath.pull(use);
                if (++lostTicks > 40) { cancelUse(mc, p); lostTicks = 0; cooldown = 3; state = State.SEARCHING; }
            } else {
                state = State.SEARCHING;
            }
            return;
        }
        lostTicks = 0;
        setTarget(shot.target(), shot.target().distanceTo(p));

        if (!charging) {
            rotate(p, shot);               // arahkan dulu supaya paket interaksi membawa rotasi benar
            mc.interactionManager.interactItem(p, hand);
            if (usingBow(p)) holdUse(mc, true);
            state = State.CHARGING; aimedPrev = false;
            return;
        }

        state = State.CHARGING;
        chargeProgress = BowMath.pull(use);

        // Lepas hanya jika rotasi tick sebelumnya sudah valid (server sudah menerimanya) & charge cukup.
        if (aimedPrev && use >= need) {
            holdUse(mc, false);
            mc.interactionManager.stopUsingItem(p);
            aimedPrev = false; cooldown = 2; chargeProgress = 0;
            return;
        }
        rotate(p, shot);
        aimedPrev = shot.reachable();
    }

    // ---------------------------------------------------------------- target

    private static void scan(ClientPlayerEntity p, ClientWorld w, AutoBowConfig cfg) {
        cands.clear();
        double r2 = (double) cfg.maxRange * cfg.maxRange;
        Vec3d pp = p.getEntityPos();
        for (Entity e : w.getEntities()) {
            if (e == p || !(e instanceof LivingEntity le)) continue;
            if (!cfg.isWhitelisted(e.getType()) || !le.isAlive()) continue;
            if (le instanceof TameableEntity t && t.isTamed()) continue; // jangan tembak peliharaan
            double d2 = p.squaredDistanceTo(e);
            if (d2 > r2) continue;
            Cand c = new Cand();
            c.e = le;
            c.dist = Math.sqrt(d2);
            c.vel = updateTrack(le);
            double s = switch (cfg.priority) {
                case NEAREST -> c.dist;
                case LOWEST_HEALTH -> le.getHealth() + c.dist * 0.02;
                case THREAT -> threat(le, c.vel, pp, c.dist);
            };
            if (le.getId() == targetId) s -= 4; // anti plin-plan
            c.score = s;
            cands.add(c);
        }
        if (cands.size() > 1) cands.sort(Comparator.comparingDouble(c -> c.score));
    }

    private static double threat(LivingEntity le, Vec3d vel, Vec3d pp, double dist) {
        double s = dist;
        if (le instanceof Monster) s -= 6;
        if (le instanceof CreeperEntity) s -= 16;
        Vec3d to = pp.subtract(le.getEntityPos());
        double len = to.length();
        if (len > 0.01) s -= MathHelper.clamp(vel.dotProduct(to) / len, 0, 0.5) * 50; // yang mendekat didahulukan
        return s;
    }

    private static Vec3d updateTrack(LivingEntity le) {
        Vec3d pos = le.getEntityPos();
        Track t = tracks.get(le.getId());
        if (t == null) {
            t = new Track(); t.pos = pos; t.vel = Vec3d.ZERO; t.tick = tickCount;
            tracks.put(le.getId(), t);
            return Vec3d.ZERO;
        }
        if (t.tick == tickCount) return t.vel;
        long dt = tickCount - t.tick;
        if (dt <= 4) {
            Vec3d v = pos.subtract(t.pos).multiply(1.0 / dt);
            t.vel = t.vel.multiply(0.4).add(v.multiply(0.6)); // smoothing
        } else {
            t.vel = Vec3d.ZERO;
        }
        t.pos = pos; t.tick = tickCount;
        return t.vel;
    }

    private static void sweepTracks() {
        tracks.values().removeIf(t -> tickCount - t.tick > 60);
    }

    private static Shot evaluate(Cand c, ClientPlayerEntity p, ClientWorld w, AutoBowConfig cfg, int ticks) {
        LivingEntity le = c.e;
        Vec3d eye = p.getEyePos();
        Vec3d launch = eye.subtract(0, 0.1, 0); // posisi spawn panah
        Vec3d chest = le.getEntityPos().add(0, le.getHeight() * 0.6, 0);
        Vec3d head = le.getEyePos();
        Vec3d v = cfg.leadTargets ? c.vel : Vec3d.ZERO;
        double vy = le.isOnGround() ? 0 : MathHelper.clamp(v.y, -1, 1);
        double vx = MathHelper.clamp(v.x, -1, 1), vz = MathHelper.clamp(v.z, -1, 1);

        for (Vec3d base : new Vec3d[]{chest, head}) {
            if (!clear(w, p, eye, base)) continue;

            double sp = BowMath.speed(ticks);
            boolean reach = true;
            BowMath.Solution sol = BowMath.solve(launch, base, sp);
            if (sol == null && ticks < 20) { // belum cukup kuat -> terus charge, tapi tetap bidik
                sp = BowMath.speed(20); reach = false;
                sol = BowMath.solve(launch, base, sp);
            }
            if (sol == null) continue;

            Vec3d aim = base;
            if (cfg.leadTargets) {
                for (int i = 0; i < 3; i++) {
                    double t = Math.min(40, sol.ticks() + 1.0);
                    Vec3d na = base.add(vx * t, vy * t, vz * t);
                    BowMath.Solution s2 = BowMath.solve(launch, na, sp);
                    if (s2 == null) break;
                    sol = s2; aim = na;
                }
                if (!clear(w, p, eye, aim)) continue;
            }
            if (cfg.protectOthers && blockedByOther(p, le, eye, aim, cfg)) continue;
            return new Shot(le, sol.yaw(), MathHelper.clamp(sol.pitch(), -90f, 90f), reach);
        }
        return null;
    }

    private static boolean clear(ClientWorld w, ClientPlayerEntity p, Vec3d from, Vec3d to) {
        return w.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, p)).getType() == HitResult.Type.MISS;
    }

    /** Ada makhluk lain (pemain, villager, dll) yang bukan whitelist di jalur tembak? */
    private static boolean blockedByOther(ClientPlayerEntity p, LivingEntity target, Vec3d from, Vec3d to, AutoBowConfig cfg) {
        Box box = new Box(from, to).expand(1.0);
        EntityHitResult hit = ProjectileUtil.raycast(p, from, to, box,
                en -> en != p && !en.isSpectator() && en.canHit() && en instanceof LivingEntity,
                from.squaredDistanceTo(to));
        if (hit == null) return false;
        Entity en = hit.getEntity();
        return en != target && !cfg.isWhitelisted(en.getType());
    }

    private static void rotate(ClientPlayerEntity p, Shot s) {
        p.setYaw(s.yaw());
        p.setPitch(s.pitch());
    }

    // ---------------------------------------------------------------- bow & inventory

    private static boolean usingBow(ClientPlayerEntity p) {
        return p.isUsingItem() && p.getActiveItem().getItem() instanceof BowItem;
    }

    private static Hand bowHand(ClientPlayerEntity p) {
        if (p.getMainHandStack().getItem() instanceof BowItem) return Hand.MAIN_HAND;
        if (p.getOffHandStack().getItem() instanceof BowItem) return Hand.OFF_HAND;
        return null;
    }

    /** Slot hotbar berisi bow dengan durabilitas tersisa terbanyak. */
    private static int bestBowSlot(ClientPlayerEntity p, AutoBowConfig cfg, int exclude, boolean requireSafe) {
        int best = -1, bestRem = -1;
        for (int i = 0; i < 9; i++) {
            if (i == exclude) continue;
            ItemStack s = p.getInventory().getStack(i);
            if (!(s.getItem() instanceof BowItem)) continue;
            int rem = s.getMaxDamage() - s.getDamage();
            if (requireSafe && !p.isCreative() && rem <= cfg.criticalDurability) continue;
            if (rem > bestRem) { bestRem = rem; best = i; }
        }
        return best;
    }

    /** Membatalkan charge TANPA menembak. Melepas setelah >=3 tick akan menembak, jadi ganti slot sebentar. */
    private static void cancelUse(MinecraftClient mc, ClientPlayerEntity p) {
        holdUse(mc, false);
        if (!usingBow(p)) return;
        aimedPrev = false; chargeProgress = 0;
        if (p.getItemUseTime() < 3 || p.getActiveHand() == Hand.OFF_HAND) {
            mc.interactionManager.stopUsingItem(p);
        } else {
            int cur = p.getInventory().getSelectedSlot();
            pendingRestore = cur;
            p.getInventory().setSelectedSlot((cur + 1) % 9);
        }
    }

    private static void onNoTarget(MinecraftClient mc, ClientPlayerEntity p, AutoBowConfig cfg, boolean charging, int grace) {
        clearTarget();
        aimedPrev = false;
        if (charging) {
            state = State.CHARGING;
            if (++lostTicks > grace) { cancelUse(mc, p); lostTicks = 0; cooldown = 3; state = State.SEARCHING; }
            return;
        }
        lostTicks = 0;
        state = State.SEARCHING;
        Hand h = bowHand(p);
        if (h != null) {
            ItemStack b = p.getStackInHand(h);
            bowRemaining = b.getMaxDamage() - b.getDamage();
            bowPercent = b.getMaxDamage() > 0 ? 100f * bowRemaining / b.getMaxDamage() : 100f;
            durWarn = !p.isCreative() && bowPercent <= cfg.warnPercent;
            durCritical = !p.isCreative() && bowRemaining <= cfg.criticalDurability;
        } else {
            bowPercent = -1; durWarn = false; durCritical = false;
        }
        if (++noTargetTicks > 60 && cfg.restoreSlot && originalSlot >= 0) {
            if (p.getInventory().getSelectedSlot() == autoSlot) p.getInventory().setSelectedSlot(originalSlot);
            originalSlot = -1; autoSlot = -1;
        }
    }

    // ---------------------------------------------------------------- util

    /**
     * Minecraft otomatis memanggil stopUsingItem() jika tombol use tidak ditekan (handleInputEvents).
     * Jadi selama charge, tombol use harus "ditahan" secara virtual.
     */
    /** Dipakai mixin: true selama mod sedang memegang charge bow. */
    public static boolean ownsUse() { return keyHeld; }

    private static void holdUse(MinecraftClient mc, boolean v) {
        if (v || keyHeld) mc.options.useKey.setPressed(v);
        keyHeld = v;
    }

    private static void setTarget(LivingEntity e, double dist) {
        targetId = e.getId();
        targetDist = dist;
        if (lastNameId != targetId) { targetName = e.getName().getString(); lastNameId = targetId; }
    }

    private static void clearTarget() { targetId = -1; targetName = ""; targetDist = 0; lastNameId = -2; }

    private static void playWarning(MinecraftClient mc, ClientPlayerEntity p, boolean crit, int rem, float pct) {
        p.playSound(SoundEvents.BLOCK_ANVIL_LAND, 0.8f, crit ? 0.7f : 1.4f);
        p.sendMessage(Text.literal(crit ? "Bow hampir hancur! Sisa " + rem + " tembakan."
                : "Peringatan: durabilitas bow tinggal " + (int) pct + "%")
                .formatted(crit ? Formatting.RED : Formatting.GOLD), true);
    }

    private static void fullReset() {
        if (keyHeld) MinecraftClient.getInstance().options.useKey.setPressed(false);
        keyHeld = false;
        state = State.OFF; clearTarget(); tracks.clear(); cands.clear();
        aimedPrev = false; cooldown = 0; lostTicks = 0; noTargetTicks = 0;
        originalSlot = -1; autoSlot = -1; pendingRestore = -1;
        bowPercent = -1; durWarn = false; durCritical = false; warned = false; warnedCrit = false;
    }
}
