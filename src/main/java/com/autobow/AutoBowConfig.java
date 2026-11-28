package com.autobow;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/** Konfigurasi disimpan di config/autobow.json */
public class AutoBowConfig {
    public enum Priority {
        THREAT("Paling Berbahaya"), NEAREST("Terdekat"), LOWEST_HEALTH("HP Terendah");
        public final String label;
        Priority(String label) { this.label = label; }
        public Priority next() { Priority[] v = values(); return v[(ordinal() + 1) % v.length]; }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static AutoBowConfig instance;

    // --- penembakan ---
    public boolean enabled = false;
    public boolean fullCharge = true;
    public int minChargeTicks = 8;          // dipakai jika fullCharge = false
    public int maxRange = 40;
    public Priority priority = Priority.THREAT;
    public boolean leadTargets = true;      // prediksi gerakan target
    public boolean runInBackground = true;  // tetap jalan saat chat/inventory/menu lain terbuka

    // --- bow & keamanan ---
    public boolean autoSelectBow = true;
    public boolean restoreSlot = true;
    public boolean safeStop = true;         // berhenti sebelum bow hancur
    public int warnPercent = 15;
    public int criticalDurability = 5;
    public boolean protectOthers = true;    // jangan tembak jika ada teman/NPC di jalur
    public boolean showHud = true;

    public Set<String> whitelist = new LinkedHashSet<>(Arrays.asList(
            "minecraft:zombie", "minecraft:skeleton", "minecraft:creeper", "minecraft:spider"));

    private transient Set<EntityType<?>> cache = new HashSet<>();

    public static AutoBowConfig get() {
        if (instance == null) instance = load();
        return instance;
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("autobow.json");
    }

    private static AutoBowConfig load() {
        AutoBowConfig c = null;
        Path f = file();
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f)) {
                c = GSON.fromJson(r, AutoBowConfig.class);
            } catch (Exception e) {
                AutoBowClient.LOGGER.warn("Gagal membaca config, memakai default", e);
            }
        }
        if (c == null) c = new AutoBowConfig();
        c.sanitize();
        c.rebuildCache();
        return c;
    }

    public void save() {
        try (Writer w = Files.newBufferedWriter(file())) {
            GSON.toJson(this, w);
        } catch (IOException e) {
            AutoBowClient.LOGGER.warn("Gagal menyimpan config", e);
        }
    }

    private void sanitize() {
        if (whitelist == null) whitelist = new LinkedHashSet<>();
        if (priority == null) priority = Priority.THREAT;
        minChargeTicks = Math.max(3, Math.min(19, minChargeTicks));
        maxRange = Math.max(10, Math.min(64, maxRange));
        warnPercent = Math.max(5, Math.min(50, warnPercent));
        criticalDurability = Math.max(1, Math.min(30, criticalDurability));
    }

    // --- whitelist (di-cache agar pengecekan per tick O(1)) ---
    public boolean isWhitelisted(EntityType<?> type) { return cache.contains(type); }

    public void rebuildCache() {
        Set<EntityType<?>> s = new HashSet<>();
        for (String str : whitelist) {
            Identifier id = Identifier.tryParse(str);
            if (id != null && Registries.ENTITY_TYPE.containsId(id)) s.add(Registries.ENTITY_TYPE.get(id));
        }
        cache = s;
    }

    public void toggle(EntityType<?> type) {
        String id = Registries.ENTITY_TYPE.getId(type).toString();
        if (!whitelist.remove(id)) whitelist.add(id);
        rebuildCache();
    }
}
