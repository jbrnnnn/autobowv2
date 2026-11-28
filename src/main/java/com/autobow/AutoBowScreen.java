package com.autobow;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public class AutoBowScreen extends Screen {
    private static final int HEADER = 32, CARD_H = 26, GAP = 4, MIN_CARD = 124;
    private static final int TEXT = 0xFFE6EAF5, MUTED = 0xFF8B93AD, ACCENT = 0xFF38E1C8, GREEN = 0xFF4ADE80,
            RED = 0xFFF87171, AMBER = 0xFFFBBF24, VIOLET = 0xFF8B5CF6, BORDER = 0xFF2B3558;

    private enum Tab { SETTINGS, MOBS }

    private enum Filter {
        HOSTILE("Musuh"), ANIMAL("Hewan"), ALL("Semua"), SELECTED("Terpilih");
        final String label;
        Filter(String l) { label = l; }
    }

    record MobEntry(EntityType<?> type, String id, String name, String nameLower, ItemStack icon, boolean hostile) {}

    private static List<MobEntry> ALL;

    private final Screen parent;
    private final AutoBowConfig cfg = AutoBowConfig.get();
    private Tab tab = Tab.SETTINGS;
    private Filter filter = Filter.HOSTILE;
    private String query = "";
    private double scroll;
    private final List<MobEntry> view = new ArrayList<>();

    private int px, py, pw, ph, cx, cw, tabsY;
    private int gx, gy, gw, gh, cols = 1, cardW = MIN_CARD;
    private int secAX, secAY, secBX, secBY;
    private TextFieldWidget searchBox;
    private FlatSlider minChargeSlider;

    public AutoBowScreen(Screen parent) {
        super(Text.literal("Auto Bow"));
        this.parent = parent;
    }

    // ------------------------------------------------------------------ data

    private static List<MobEntry> mobs() {
        if (ALL != null) return ALL;
        List<MobEntry> l = new ArrayList<>();
        for (EntityType<?> t : Registries.ENTITY_TYPE) {
            if (!t.isSummonable() || t.getSpawnGroup() == SpawnGroup.MISC) continue; // buang pemain, villager, golem, dll
            Identifier id = Registries.ENTITY_TYPE.getId(t);
            String name = t.getName().getString();
            l.add(new MobEntry(t, id.toString(), name, name.toLowerCase(Locale.ROOT), iconFor(t, id),
                    t.getSpawnGroup() == SpawnGroup.MONSTER));
        }
        l.sort(Comparator.comparing(MobEntry::name, String.CASE_INSENSITIVE_ORDER));
        ALL = l;
        return l;
    }

    private static ItemStack iconFor(EntityType<?> t, Identifier id) {
        Identifier eggId = Identifier.of(id.getNamespace(), id.getPath() + "_spawn_egg");
        if (Registries.ITEM.containsId(eggId)) return new ItemStack(Registries.ITEM.get(eggId));
        Item it = switch (id.getPath()) {
            case "ender_dragon" -> Items.DRAGON_HEAD;
            case "wither" -> Items.WITHER_SKELETON_SKULL;
            case "giant" -> Items.ZOMBIE_HEAD;
            default -> Items.NAME_TAG;
        };
        return new ItemStack(it);
    }

    private void refilter() {
        view.clear();
        String q = query.toLowerCase(Locale.ROOT).trim();
        for (MobEntry m : mobs()) {
            switch (filter) {
                case HOSTILE -> { if (!m.hostile()) continue; }
                case ANIMAL -> { if (m.hostile()) continue; }
                case SELECTED -> { if (!cfg.isWhitelisted(m.type())) continue; }
                default -> { }
            }
            if (!q.isEmpty() && !m.nameLower().contains(q) && !m.id().contains(q)) continue;
            view.add(m);
        }
        clampScroll();
    }

    private int maxScroll() {
        int rows = (view.size() + cols - 1) / cols;
        int content = rows * (CARD_H + GAP) - GAP;
        return Math.max(0, content - gh);
    }

    private void clampScroll() { scroll = Math.max(0, Math.min(scroll, maxScroll())); }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        pw = Math.min(width - 12, 640); px = (width - pw) / 2; py = 6; ph = height - 12;
        cx = px + 12; cw = pw - 24;
        tabsY = py + HEADER + 8;
        minChargeSlider = null; searchBox = null;

        addDrawableChild(new FlatButton(cx, tabsY, 112, 18, () -> "Pengaturan",
                () -> tab == Tab.SETTINGS ? ACCENT : BORDER, () -> { tab = Tab.SETTINGS; clearAndInit(); }));
        addDrawableChild(new FlatButton(cx + 116, tabsY, 150, 18, () -> "Whitelist Mob (" + cfg.whitelist.size() + ")",
                () -> tab == Tab.MOBS ? ACCENT : BORDER, () -> { tab = Tab.MOBS; clearAndInit(); }));
        addDrawableChild(new FlatButton(px + pw - 92, py + ph - 24, 80, 18, () -> "Selesai", () -> VIOLET, this::close));

        if (tab == Tab.SETTINGS) initSettings(tabsY + 26); else initMobs(tabsY + 26);
    }

    private void toggle(int x, int y, int w, int h, String name, String on, String off,
                        BooleanSupplier get, Consumer<Boolean> set) {
        addDrawableChild(new FlatButton(x, y, w, h, () -> name + ": " + (get.getAsBoolean() ? on : off),
                () -> get.getAsBoolean() ? GREEN : RED, () -> set.accept(!get.getAsBoolean())));
    }

    private void initSettings(int top) {
        boolean two = cw >= 440;
        int avail = py + ph - 34 - (top + 14);
        int rows = two ? 7 : 14;
        int step = Math.max(16, Math.min(24, avail / rows));
        int bh = step - 3;
        int colW = two ? (cw - 12) / 2 : cw;

        secAX = cx; secAY = top;
        secBX = two ? cx + colW + 12 : cx;
        secBY = two ? top : top + 14 + 7 * step + 6;
        int ax = secAX, ay = secAY + 14, bx = secBX, by = secBY + 14;

        // --- kolom A: penembakan ---
        toggle(ax, ay, colW, bh, "Auto Bow", "AKTIF", "MATI", () -> cfg.enabled, v -> cfg.enabled = v); ay += step;
        toggle(ax, ay, colW, bh, "Charge Penuh", "YA", "TIDAK", () -> cfg.fullCharge, v -> cfg.fullCharge = v); ay += step;
        minChargeSlider = addDrawableChild(new FlatSlider(ax, ay, colW, bh, 3, 19, cfg.minChargeTicks,
                v -> "Charge Min: " + v + " tick (" + (int) (BowMath.pull(v) * 100) + "% power)", v -> cfg.minChargeTicks = v)); ay += step;
        addDrawableChild(new FlatButton(ax, ay, colW, bh, () -> "Prioritas: " + cfg.priority.label, () -> AMBER,
                () -> cfg.priority = cfg.priority.next())); ay += step;
        addDrawableChild(new FlatSlider(ax, ay, colW, bh, 10, 64, cfg.maxRange,
                v -> "Jarak Maks: " + v + " blok", v -> cfg.maxRange = v)); ay += step;
        toggle(ax, ay, colW, bh, "Prediksi Gerakan", "YA", "TIDAK", () -> cfg.leadTargets, v -> cfg.leadTargets = v); ay += step;
        toggle(ax, ay, colW, bh, "Jalan di Background", "YA", "TIDAK", () -> cfg.runInBackground, v -> cfg.runInBackground = v);

        // --- kolom B: bow & keamanan ---
        toggle(bx, by, colW, bh, "Auto Pilih Bow", "YA", "TIDAK", () -> cfg.autoSelectBow, v -> cfg.autoSelectBow = v); by += step;
        toggle(bx, by, colW, bh, "Kembalikan Slot", "YA", "TIDAK", () -> cfg.restoreSlot, v -> cfg.restoreSlot = v); by += step;
        toggle(bx, by, colW, bh, "Stop Sebelum Bow Hancur", "AKTIF", "MATI", () -> cfg.safeStop, v -> cfg.safeStop = v); by += step;
        addDrawableChild(new FlatSlider(bx, by, colW, bh, 5, 50, cfg.warnPercent,
                v -> "Peringatan Durabilitas: " + v + "%", v -> cfg.warnPercent = v)); by += step;
        addDrawableChild(new FlatSlider(bx, by, colW, bh, 1, 30, cfg.criticalDurability,
                v -> "Batas Aman: sisa " + v + " tembakan", v -> cfg.criticalDurability = v)); by += step;
        toggle(bx, by, colW, bh, "Lindungi Teman/NPC", "YA", "TIDAK", () -> cfg.protectOthers, v -> cfg.protectOthers = v); by += step;
        toggle(bx, by, colW, bh, "Tampilkan HUD", "YA", "TIDAK", () -> cfg.showHud, v -> cfg.showHud = v);
    }

    private void initMobs(int top) {
        int searchW = cw - 335;
        boolean oneRow = searchW >= 100;
        if (!oneRow) searchW = cw;

        searchBox = new TextFieldWidget(textRenderer, cx, top, searchW, 16, Text.literal("Cari"));
        searchBox.setText(query);
        searchBox.setMaxLength(32);
        searchBox.setChangedListener(s -> { query = s; scroll = 0; refilter(); });
        addDrawableChild(searchBox);

        int fx = oneRow ? cx + searchW + 6 : cx;
        int fy = oneRow ? top - 1 : top + 20;
        int i = 0;
        for (Filter f : Filter.values()) {
            addDrawableChild(new FlatButton(fx + i * 55, fy, 52, 18, () -> f.label,
                    () -> filter == f ? ACCENT : BORDER, () -> { filter = f; scroll = 0; refilter(); }));
            i++;
        }
        int bx = fx + 4 * 55 + 3;
        addDrawableChild(new FlatButton(bx, fy, 50, 18, () -> "+ Semua", () -> GREEN, () -> {
            for (MobEntry m : view) cfg.whitelist.add(m.id());
            cfg.rebuildCache(); refilter();
        }));
        addDrawableChild(new FlatButton(bx + 53, fy, 50, 18, () -> "- Semua", () -> RED, () -> {
            for (MobEntry m : view) cfg.whitelist.remove(m.id());
            cfg.rebuildCache(); refilter();
        }));

        gx = cx; gy = oneRow ? top + 24 : top + 44; gw = cw; gh = py + ph - 34 - gy;
        int usable = gw - 8;
        cols = Math.max(1, (usable + GAP) / (MIN_CARD + GAP));
        cardW = (usable - (cols - 1) * GAP) / cols;
        refilter();
    }

    // ------------------------------------------------------------------ render

    @Override public void renderBackground(DrawContext ctx, int mx, int my, float delta) { /* digambar manual di render() */ }

    private static void box(DrawContext c, int x, int y, int w, int h, int fill, int border) {
        c.fill(x, y, x + w, y + h, border);
        c.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void drawBackdrop(DrawContext c) {
        c.fillGradient(0, 0, width, height, 0xE60A0E1A, 0xF0160B2B);
        box(c, px, py, pw, ph, 0xF2121828, BORDER);
        c.fillGradient(px + 1, py + 1, px + pw - 1, py + HEADER, 0xFF222E5C, 0xFF151B33);
        int a = (int) (150 + 90 * Math.sin(System.currentTimeMillis() / 400.0));
        c.fill(px + 1, py + HEADER, px + pw - 1, py + HEADER + 2, (a << 24) | 0x38E1C8);

        c.drawItem(new ItemStack(Items.BOW), px + 10, py + 8);
        c.getMatrices().pushMatrix();
        c.getMatrices().scale(1.4f, 1.4f);
        c.drawTextWithShadow(textRenderer, "AUTO BOW", (int) ((px + 32) / 1.4f), (int) ((py + 5) / 1.4f), 0xFFFFFFFF);
        c.getMatrices().popMatrix();
        c.drawTextWithShadow(textRenderer, "Penembak otomatis cerdas", px + 32, py + 20, MUTED);

        String s = cfg.enabled ? "AKTIF" : "NONAKTIF";
        int w = textRenderer.getWidth(s) + 14;
        int chipX = px + pw - w - 10;
        box(c, chipX, py + 8, w, 14, cfg.enabled ? 0xFF123D2A : 0xFF3D1A1A, cfg.enabled ? GREEN : RED);
        c.drawTextWithShadow(textRenderer, s, chipX + 7, py + 11, cfg.enabled ? GREEN : RED);
    }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        drawBackdrop(ctx);
        if (minChargeSlider != null) minChargeSlider.active = !cfg.fullCharge;

        if (tab == Tab.SETTINGS) {
            ctx.drawTextWithShadow(textRenderer, "PENEMBAKAN", secAX, secAY + 2, ACCENT);
            ctx.drawTextWithShadow(textRenderer, "BOW & KEAMANAN", secBX, secBY + 2, ACCENT);
        } else {
            String t = "Terpilih: " + cfg.whitelist.size() + " / " + mobs().size();
            ctx.drawTextWithShadow(textRenderer, t, px + pw - 12 - textRenderer.getWidth(t), tabsY + 5, MUTED);
        }

        String hint = "[" + AutoBowClient.toggleKey.getBoundKeyLocalizedText().getString() + "] nyala/mati   ["
                + AutoBowClient.guiKey.getBoundKeyLocalizedText().getString() + "] buka menu";
        ctx.drawTextWithShadow(textRenderer, hint, px + 12, py + ph - 19, 0xFF5E6788);

        super.render(ctx, mx, my, delta);

        if (tab == Tab.MOBS) {
            if (query.isEmpty() && searchBox != null && !searchBox.isFocused()) {
                ctx.drawTextWithShadow(textRenderer, "Cari mob...", searchBox.getX() + 4, searchBox.getY() + 4, 0xFF5E6788);
            }
            drawGrid(ctx, mx, my);
        }
    }

    private void drawGrid(DrawContext c, int mx, int my) {
        box(c, gx - 2, gy - 2, gw + 4, gh + 4, 0xFF0E1322, BORDER);
        if (view.isEmpty()) {
            c.drawCenteredTextWithShadow(textRenderer, "Tidak ada mob ditemukan", gx + gw / 2, gy + gh / 2 - 4, MUTED);
            return;
        }
        MobEntry hovered = null;
        c.enableScissor(gx, gy, gx + gw, gy + gh);
        for (int i = 0; i < view.size(); i++) {
            int col = i % cols, row = i / cols;
            int x = gx + 2 + col * (cardW + GAP);
            int y = gy + row * (CARD_H + GAP) - (int) scroll;
            if (y + CARD_H < gy || y > gy + gh) continue;

            MobEntry m = view.get(i);
            boolean sel = cfg.isWhitelisted(m.type());
            boolean hov = mx >= x && mx < x + cardW && my >= Math.max(y, gy) && my < Math.min(y + CARD_H, gy + gh);
            if (hov) hovered = m;

            int bg = sel ? (hov ? 0xFF1B4A39 : 0xFF14332A) : (hov ? 0xFF262F4D : 0xFF1A2138);
            box(c, x, y, cardW, CARD_H, bg, sel ? GREEN : (hov ? 0xFF4A5A94 : BORDER));
            c.drawItem(m.icon(), x + 5, y + 5);
            String n = textRenderer.trimToWidth(m.name(), cardW - 44);
            c.drawTextWithShadow(textRenderer, n, x + 26, y + (CARD_H - 8) / 2, sel ? 0xFFFFFFFF : TEXT);
            // indikator terpilih
            c.fill(x + cardW - 12, y + 9, x + cardW - 5, y + 16, sel ? GREEN : 0xFF2B3558);
        }
        c.disableScissor();

        // scrollbar
        int max = maxScroll();
        if (max > 0) {
            int trackX = gx + gw - 4;
            c.fill(trackX, gy, trackX + 3, gy + gh, 0xFF1A2138);
            int thumbH = Math.max(14, (int) ((double) gh * gh / (gh + max)));
            int thumbY = gy + (int) ((gh - thumbH) * (scroll / max));
            c.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, ACCENT);
        }
        if (hovered != null) c.drawTooltip(textRenderer, Text.literal(hovered.id()), mx, my);
    }

    // ------------------------------------------------------------------ input

    private boolean inGrid(double mx, double my) {
        return mx >= gx && mx < gx + gw && my >= gy && my < gy + gh;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double hAmt, double vAmt) {
        if (tab == Tab.MOBS && inGrid(mx, my)) {
            scroll -= vAmt * (CARD_H + GAP) * 1.5;
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mx, my, hAmt, vAmt);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (super.mouseClicked(click, doubled)) return true;
        double mx = click.x(), my = click.y();
        if (tab == Tab.MOBS && click.button() == 0 && inGrid(mx, my)) {
            double relX = mx - (gx + 2), relY = my - gy + scroll;
            int col = (int) (relX / (cardW + GAP)), row = (int) (relY / (CARD_H + GAP));
            if (relX >= 0 && relY >= 0 && col < cols && relX - col * (cardW + GAP) < cardW
                    && relY - row * (CARD_H + GAP) < CARD_H) {
                int idx = row * cols + col;
                if (idx < view.size()) {
                    cfg.toggle(view.get(idx).type());
                    if (filter == Filter.SELECTED) refilter();
                    return true;
                }
            }
        }
        return false;
    }

    @Override public void close() { client.setScreen(parent); }
    @Override public void removed() { cfg.rebuildCache(); cfg.save(); }
}
