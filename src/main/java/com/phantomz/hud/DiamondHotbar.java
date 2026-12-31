package com.phantomz.hud;

import static com.phantomz.hud.HudDraw.*;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

/**
 * Bottom-right module. A big diamond shows the item in your hand (it follows the scroll wheel / number keys). Three
 * clumps of four small diamonds, each clump exactly the size of the big diamond, wrap its right half:
 * top-right = hotbar 1-4, right = hotbar 5-8, bottom-right = hotbar 9, off-hand, and (only with Iron's Spells installed)
 * the selected spell and the reserved healing flask.
 * The XP bar runs along the whole top-left and bottom-left edge of the module with the level badge at its apex.
 * Slots inside a clump are ordered top, right, bottom, left.
 */
final class DiamondHotbar {
    private DiamondHotbar() {}

    private static final float B = 21f, GP = 1.6f, AA = B + GP, HS = (B - 1.2f) / 2f;
    private static final float EXT_R = 3f * B + 2f * GP, EXT_B = AA + B + 6.5f;
    private static final int XP_TOP = argb(120, 238, 152, 255), XP_BOT = argb(32, 130, 84, 255);
    private static final int SEL = argb(255, 226, 140, 255);

    private static int lastSel = -1;
    private static long changeAt;

    /** Centre of the big slot in the modular row: the mirror image of the player crest's centre. */
    static float[] rowCenter(int sw, int sh, float scale) {
        return new float[] {sw - (HudConfig.MARGIN_X.get() + scale * PlayerBlock.CX), (sh - HudConfig.MARGIN_Y.get()) + scale * PlayerBlock.CY};
    }

    /** Half-diagonal of the big slot in the modular row, in module units: exactly the crest's size on screen. */
    static float rowMainHalf() {
        return PlayerBlock.R / HudConfig.MODULE_SCALE.get().floatValue();
    }

    /** Tip-to-tip gap between the big slot and the clump next to it (room for the XP ring). */
    static final float ROW_GAP = 9.5f;

    /** Centre of the big slot for the current style (the Vanilla style moves it left to make room for the shield slot). */
    static float[] center(int sw, int sh, float scale) {
        float[] c = rowCenter(sw, sh, scale);
        if (Layout.itemsStyle() == Layout.ItemsStyle.VANILLA) c[0] -= scale * HudConfig.MODULE_SCALE.get().floatValue() * shieldReach();
        return c;
    }

    static void render(GuiGraphics g, Font font, Player p, int sw, int sh, float scale, float partial) {
        float ms = scale * HudConfig.MODULE_SCALE.get().floatValue();
        Layout.ItemsStyle style = Layout.itemsStyle();
        boolean plus = style == Layout.ItemsStyle.VANILLA_PLUS;
        boolean strip = style == Layout.ItemsStyle.VANILLA;
        boolean row = style == Layout.ItemsStyle.ROW || plus || strip;
        float cx, cy;
        if (row) {
            float[] c = center(sw, sh, scale);
            cx = c[0];
            cy = c[1];
        } else {
            cx = sw - ms * (HudConfig.MODULE_MARGIN_X.get() + EXT_R);
            cy = sh - ms * (HudConfig.MODULE_MARGIN_Y.get() + EXT_B);
        }

        int sel = p.getInventory().selected;
        long now = System.currentTimeMillis();
        if (lastSel != sel) {
            if (lastSel >= 0) changeAt = now;
            lastSel = sel;
        }

        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(ms, ms, 1f);
        if (HudConfig.SHOW_HOTBAR.get()) {
            if (row) {
                // slot 1 at the far left, numbers rise to the right, the selected item is the big slot at the very right
                float rm = rowMainHalf(), step = 2f * B + 2f * GP;
                if (strip) {
                    hotbarStrip(g, font, p, partial, sel, rm, now);
                    itemSlot(g, font, p, p.getOffhandItem(), rm + SHIELD_OFF + HS, 0f, false, partial, 1);
                } else if (plus) {
                    vanillaBlock(g, font, p, partial, sel, rm);
                } else {
                    float c3 = -(rm + B + ROW_GAP), c2 = c3 - step, c1 = c2 - step;
                    clump(g, font, p, c1, 0f, partial, sel, 0, true);
                    clump(g, font, p, c2, 0f, partial, sel, 4, true);
                    clump(g, font, p, c3, 0f, partial, sel, 8, true);
                }
                g.pose().pushPose();
                g.pose().scale(rm / B, rm / B, 1f);
                mainDiamond(g, font, p, now);
                g.pose().popPose();
            } else {
                clump(g, font, p, AA, -AA, partial, sel, 0, false);
                clump(g, font, p, 2f * B + 2f * GP, 0f, partial, sel, 4, false);
                clump(g, font, p, AA, AA, partial, sel, 8, false);
                mainDiamond(g, font, p, now);
            }
        }
        if (HudConfig.SHOW_XP.get()) {
            if (row) xpRing(g, font, p, now, rowMainHalf());
            else xp(g, font, p, now);
        }
        g.pose().popPose();
    }

    // ------------------------------------------------------------------------------------------ big diamond

    private static void mainDiamond(GuiGraphics g, Font font, Player p, long now) {
        ItemStack stack = p.getMainHandItem();
        Matrix4f m = g.pose().last().pose();
        plate(m, 0f, 0f, B, true);

        float t = Math.min(1f, (now - changeAt) / 190f);
        float ease = 1f - (1f - t) * (1f - t);
        if (!stack.isEmpty()) {
            float k = 1.55f * (0.78f + 0.22f * ease);
            beginDiamondClip(g, 0f, 0f, B - 1.6f, B + 20f);
            g.pose().pushPose();
            g.pose().scale(k, k, 1f);
            g.renderItem(p, stack, -8, -8, 7);
            g.pose().popPose();
            endDiamondClip(g);
            if (stack.getCount() > 1) corner(g, font, String.valueOf(stack.getCount()), 5.5f, 8.2f, 0.85f);
            if (stack.isBarVisible()) {
                float frac = stack.getBarWidth() / 13f;
                Matrix4f mm = g.pose().last().pose();
                rect(mm, withAlpha(INK, 235), -7.5f, 11.2f, 7.5f, 12.8f);
                rect(mm, stack.getBarColor() | 0xFF000000, -7.5f, 11.2f, -7.5f + 15f * frac, 12.8f);
            }
        } else {
            Matrix4f mm = g.pose().last().pose();
            diamondFill(mm, withAlpha(GOLD, 55), 0f, 0f, 3f, 3f);
        }
        m = g.pose().last().pose();
        diamondLine(m, GOLD, 0f, 0f, B, B, 1.5f);
        diamondLine(m, withAlpha(PURP, 230), 0f, 0f, B - 4f, B - 4f, 0.8f);
        diamondLine(m, withAlpha(GOLD, 100), 0f, 0f, B - 6.5f, B - 6.5f, 0.5f);
        if (t < 1f) diamondLine(m, withAlpha(SEL, Math.round(200 * (1f - t))), 0f, 0f, B + 1f + 2.5f * t, B + 1f + 2.5f * t, 1.1f);
    }

    // ------------------------------------------------------------------------------------------ vanilla preset (strip)

    private static final float SP = 18f, SHT = 22f, SPAD = 2f, STIP = SHT / 2f, SWID = 9f * SP + 2f * SPAD;
    private static final float SHIELD_OFF = 8.5f;

    /** How far the Vanilla style's shield slot reaches beyond the big slot's edge (the big slot's half-diagonal not included). */
    static float shieldReach() {
        return SHIELD_OFF + 2f * HS;
    }

    /** How far the Vanilla strip reaches left of the big slot's edge (for the layout editor frame). */
    static float stripReach() {
        return ROW_GAP + 2f * STIP + SWID + 3f;
    }

    /** Hexagon with 45 degree pointed ends: body x0..x1, half height hh, tip depth = hh. d grows (+) or shrinks (-) it evenly. */
    private static float[] hex(float x0, float x1, float hh, float d) {
        float a = x0 - 0.41421356f * d, b = x1 + 0.41421356f * d, h = hh + d;
        return new float[] {a - h, 0f, a, -h, b, -h, b + h, 0f, b, h, a, h};
    }

    /**
     * Vanilla style: the nine hotbar slots as one flat strip, like the normal hotbar but with angular ends, to the left
     * of the big slot. Slot 1 at the far left; the selected slot is lit.
     */
    private static void hotbarStrip(GuiGraphics g, Font font, Player p, float partial, int sel, float rm, long now) {
        Matrix4f m = g.pose().last().pose();
        float x1 = -(rm + ROW_GAP + STIP), x0 = x1 - SWID, hh = SHT / 2f;

        poly(m, withAlpha(GOLD, 215), hex(x0, x1, hh, 1.1f));
        poly(m, withAlpha(INK, 245), hex(x0, x1, hh, 0f));
        float[] in = hex(x0, x1, hh, -1.1f);                       // l-tip, tl, tr, r-tip, br, bl
        int mid = withAlpha(argb(78, 66, 150, 255), 170), rim = withAlpha(argb(20, 18, 46, 255), 238);
        polyColors(m, 0f, new float[] {in[0], in[1], in[2], in[3], in[4], in[5], in[6], in[7]}, new int[] {mid, rim, rim, mid});
        polyColors(m, 0f, new float[] {in[0], in[1], in[6], in[7], in[8], in[9], in[10], in[11]}, new int[] {mid, mid, rim, rim});

        float t = Math.min(1f, (now - changeAt) / 190f);
        float cell0 = x0 + SPAD;
        // lit cell behind the item
        float sxc = cell0 + SP * (sel + 0.5f);
        rect(m, withAlpha(SEL, 52), sxc - SP / 2f + 0.5f, -hh + 1.6f, sxc + SP / 2f - 0.5f, hh - 1.6f);
        for (int i = 1; i < 9; i++) {
            float x = cell0 + SP * i;
            line(m, withAlpha(GOLD, 62), x, -hh + 2.6f, x, hh - 2.6f, 0.5f);
        }
        // purple hairline inside the gold edge, and a stud in each pointed end
        float[] hl = hex(x0, x1, hh, -2.4f);
        for (int i = 0; i < 6; i++) {
            int j = (i + 1) % 6;
            line(m, withAlpha(PURP, 190), hl[i * 2], hl[i * 2 + 1], hl[j * 2], hl[j * 2 + 1], 0.4f);
        }
        float sl = x0 - STIP + 4.6f, sr = x1 + STIP - 4.6f;
        diamondFill(m, INK, sl, 0f, 2.4f, 2.4f);
        diamondFill(m, GOLD, sl, 0f, 1.6f, 1.6f);
        diamondFill(m, INK, sr, 0f, 2.4f, 2.4f);
        diamondFill(m, GOLD, sr, 0f, 1.6f, 1.6f);

        for (int i = 0; i < 9; i++) {
            ItemStack st = p.getInventory().items.get(i);
            if (st.isEmpty()) continue;
            g.pose().pushPose();
            g.pose().translate(cell0 + SP * (i + 0.5f), 0f, 0f);
            g.renderItem(p, st, -8, -8, i + 1);
            g.renderItemDecorations(font, st, -8, -8);
            g.pose().popPose();
        }

        m = g.pose().last().pose();
        float hx = SP / 2f - 0.4f, vy = hh - 1.5f;
        float[] sq = {sxc - hx, -vy, sxc + hx, -vy, sxc + hx, vy, sxc - hx, vy};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            line(m, SEL, sq[i * 2], sq[i * 2 + 1], sq[j * 2], sq[j * 2 + 1], 1.2f);
        }
        if (t < 1f) {
            float e = 1f + 2.2f * t, ex = hx + e - 1f, ey = vy + e - 1f;
            float[] o = {sxc - ex, -ey, sxc + ex, -ey, sxc + ex, ey, sxc - ex, ey};
            int c = withAlpha(SEL, Math.round(200 * (1f - t)));
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                line(m, c, o[i * 2], o[i * 2 + 1], o[j * 2], o[j * 2 + 1], 0.9f);
            }
        }
    }

    // ------------------------------------------------------------------------------------------ vanilla+ preset (diamond block)

    private static final float VS = HS + 1.2f;

    /** How far the vanilla preset reaches left of the big slot's centre, minus the big slot itself (for the layout editor frame). */
    static float vanillaReach() {
        return ROW_GAP + 4f * VS + 4f * HS + 3.2f + 4f;
    }

    /**
     * Vanilla preset: the nine hotbar slots as one large diamond (a 3x3 grid turned 45 degrees: columns of 1, 2, 3, 2, 1,
     * numbered left to right and top to bottom) to the left of the big slot, and the off-hand slot at its left tip.
     */
    private static void vanillaBlock(GuiGraphics g, Font font, Player p, float partial, int sel, float rm) {
        float bh = 2f * VS + HS;
        float cb = -(rm + ROW_GAP + bh);
        int slot = 0;
        for (int col = -2; col <= 2; col++) {
            int n = 3 - Math.abs(col);
            for (int k = 0; k < n; k++) {
                float y = (k - (n - 1) / 2f) * 2f * VS;
                itemSlot(g, font, p, p.getInventory().items.get(slot), cb + col * VS, y, slot == sel, partial, -1);
                slot++;
            }
        }
        itemSlot(g, font, p, p.getOffhandItem(), cb - 2f * VS - 2f * HS - 3.2f, 0f, false, partial, 1);
    }

    // ------------------------------------------------------------------------------------------ clumps and slots

    private static void clump(GuiGraphics g, Font font, Player p, float cx, float cy, float partial, int sel, int first, boolean leftToRight) {
        float s = HS + 1.2f;
        float[][] pos = leftToRight ? new float[][] {{-s, 0f}, {0f, -s}, {0f, s}, {s, 0f}}      // modular row: left, top, bottom, right
                : new float[][] {{0f, -s}, {s, 0f}, {0f, s}, {-s, 0f}};
        for (int i = 0; i < 4; i++) {
            float x = cx + pos[i][0], y = cy + pos[i][1];
            int idx = first + i;
            if (idx <= 8) {
                ItemStack st = p.getInventory().items.get(idx);
                itemSlot(g, font, p, st, x, y, idx == sel, partial, -1);
            } else if (idx == 9) {
                itemSlot(g, font, p, p.getOffhandItem(), x, y, false, partial, 1);
            } else if (idx == 10) {
                if (IronsSpells.loaded()) spellSlot(g, x, y);        // without Iron's Spells there is no spell to show
            } else if (IronsSpells.loaded()) {
                emptySlot(g, x, y, 2);                                // the reserved flask slot only belongs to the modded setup
            }
        }
    }

    /** glyph: shown dim while the slot is empty. -1 none (a small dim diamond), 0 sword, 1 shield (off-hand), 2 flask, 3 star. */
    private static void itemSlot(GuiGraphics g, Font font, Player p, ItemStack st, float x, float y, boolean selected, float partial, int glyph) {
        Matrix4f m = g.pose().last().pose();
        plate(m, x, y, HS, selected);
        if (!st.isEmpty()) {
            beginDiamondClip(g, x, y, HS - 1f, HS + 14f);
            g.pose().pushPose();
            g.pose().translate(x, y, 0f);
            g.pose().scale(0.8f, 0.8f, 1f);
            g.renderItem(p, st, -8, -8, 3);
            g.pose().popPose();
            endDiamondClip(g);
            if (st.getCount() > 1) corner(g, font, String.valueOf(st.getCount()), x + HS * 0.34f, y + HS * 0.58f, 0.55f);
            float cd = p.getCooldowns().getCooldownPercent(st.getItem(), partial);
            if (cd > 0f) diamondFill(g.pose().last().pose(), withAlpha(INK, 165), x, y, (HS - 1f) * cd, (HS - 1f) * cd);
        } else if (glyph >= 0) {
            glyph(g.pose().last().pose(), x, y, glyph, HS / 12.5f);
        } else {
            diamondFill(m, argb(42, 40, 64, 255), x, y, HS * 0.22f, HS * 0.22f);
        }
        frame(g.pose().last().pose(), x, y, HS, selected);
    }

    private static void spellSlot(GuiGraphics g, float x, float y) {
        Matrix4f m = g.pose().last().pose();
        plate(m, x, y, HS, false);
        IronsSpells.Entry sel = null;
        if (IronsSpells.loaded()) {
            for (IronsSpells.Entry e : IronsSpells.window(5)) if (e.selected) sel = e;
        }
        if (sel != null) {
            beginDiamondClip(g, x, y, HS - 1f, HS + 14f);
            int px = Math.round((HS - 1f) * 1.55f);
            g.blit(sel.icon, Math.round(x - px / 2f), Math.round(y - px / 2f), 0, 0, px, px, px, px);
            endDiamondClip(g);
            if (sel.cooldown > 0f) {
                float r = (HS - 1f) * sel.cooldown;
                diamondFill(g.pose().last().pose(), withAlpha(INK, 165), x, y, r, r);
            }
        } else {
            glyph(m, x, y, 3, HS / 12.5f);
        }
        frame(g.pose().last().pose(), x, y, HS, false);
    }

    /** The reserved healing-flask slot: empty, with a flask icon. */
    private static void emptySlot(GuiGraphics g, float x, float y, int glyph) {
        Matrix4f m = g.pose().last().pose();
        plate(m, x, y, HS, false);
        glyph(m, x, y, glyph, HS / 12.5f);
        frame(g.pose().last().pose(), x, y, HS, false);
    }

    private static void plate(Matrix4f m, float x, float y, float hs, boolean active) {
        diamondFill(m, withAlpha(INK, 240), x, y, hs, hs);
        float hi = hs - 1.4f;
        int centre = withAlpha(argb(78, 66, 150, 255), active ? 240 : 170);
        int rim = withAlpha(argb(20, 18, 46, 255), 238);
        polyColors(m, 0f, new float[] {x, y, x, y - hi, x + hi, y, x, y + hi, x - hi, y, x, y - hi}, new int[] {centre, rim, rim, rim, rim, rim});
    }

    private static void frame(Matrix4f m, float x, float y, float hs, boolean selected) {
        if (selected) {
            diamondFill(m, withAlpha(GOLD, 40), x, y, hs - 1f, hs - 1f);
            diamondLine(m, withAlpha(SEL, 90), x, y, hs + 1.3f, hs + 1.3f, 0.8f);
            diamondLine(m, SEL, x, y, hs, hs, 1.3f);
        } else {
            diamondLine(m, GOLD, x, y, hs, hs, 0.85f);
        }
        diamondLine(m, withAlpha(PURP, 205), x, y, hs - 1.8f, hs - 1.8f, 0.4f);
    }

    private static void corner(GuiGraphics g, Font font, String t, float x, float y, float ts) {
        g.pose().pushPose();
        g.pose().translate(x, y - 3.5f * ts, 0f);
        g.pose().scale(ts, ts, 1f);
        g.drawString(font, t, Math.round(-font.width(t) / 2f), 0, WHITE, true);
        g.pose().popPose();
    }

    /** Off-hand icon: a heater shield with a gold rim, a dark blue field, a cross and a boss in the middle. */
    private static void shield(Matrix4f m, float x, float y, float s) {
        float[] o = {-5f, -5.2f, 5f, -5.2f, 5f, 0.2f, 3.4f, 3.6f, 0f, 6.2f, -3.4f, 3.6f, -5f, 0.2f};
        poly(m, withAlpha(GOLD, 175), scaled(o, x, y, s, 1f));
        poly(m, argb(30, 36, 84, 235), scaled(o, x, y, s, 0.74f));
        int cross = withAlpha(GOLD, 170);
        line(m, cross, x, y + s * -3.7f, x, y + s * 4.5f, 0.85f * s);
        line(m, cross, x - s * 3.6f, y - s * 1.2f, x + s * 3.6f, y - s * 1.2f, 0.85f * s);
        diamondFill(m, withAlpha(GOLD, 235), x, y - s * 1.2f, 1.3f * s, 1.3f * s);
        line(m, withAlpha(WHITE, 110), x - s * 4.4f, y - s * 4.9f, x + s * 4.4f, y - s * 4.9f, 0.7f * s);
    }

    private static float[] scaled(float[] pts, float x, float y, float s, float k) {
        float[] r = new float[pts.length];
        for (int i = 0; i < pts.length; i += 2) {
            r[i] = x + pts[i] * s * k;
            r[i + 1] = y + pts[i + 1] * s * k;
        }
        return r;
    }

    private static void glyph(Matrix4f m, float x, float y, int glyph, float s) {
        int c = withAlpha(GOLD, 95);
        switch (glyph) {
            case 0 -> {
                line(m, c, x - 4f * s, y + 4f * s, x + 4f * s, y - 4f * s, 1.1f * s);
                line(m, c, x - 3.2f * s, y - 0.8f * s, x + 0.8f * s, y + 3.2f * s, 1.1f * s);
            }
            case 1 -> shield(m, x, y, s * 1.1f);
            case 2 -> {
                poly(m, c, x - 1.1f * s, y - 4f * s, x + 1.1f * s, y - 4f * s, x + 1.1f * s, y - 1.4f * s, x - 1.1f * s, y - 1.4f * s);
                poly(m, c, x - 1.4f * s, y - 1.6f * s, x + 1.4f * s, y - 1.6f * s, x + 3.4f * s, y + 3.6f * s, x - 3.4f * s, y + 3.6f * s);
                line(m, argb(20, 18, 46, 255), x - 1.4f * s, y + 1.4f * s, x + 1.4f * s, y + 1.4f * s, 0.8f * s);
                line(m, argb(20, 18, 46, 255), x, y + 0.1f * s, x, y + 2.7f * s, 0.8f * s);
            }
            default -> poly(m, c, x, y - 4.6f * s, x + 1.2f * s, y - 1.2f * s, x + 4.6f * s, y, x + 1.2f * s, y + 1.2f * s, x, y + 4.6f * s,
                    x - 1.2f * s, y + 1.2f * s, x - 4.6f * s, y, x - 1.2f * s, y - 1.2f * s);
        }
    }

    // ------------------------------------------------------------------------------------------ xp

    /**
     * Seven slanted segments per side along the module's top-left and bottom-left edges, filling from the bottom end
     * through the level badge to the top end. A dot sits at each end.
     */
    private static void xp(GuiGraphics g, Font font, Player p, long now) {
        Matrix4f m = g.pose().last().pose();
        final int per = 7;
        final float off = 8.5f, d0 = 5f, d1 = 66f, lg = 1.1f, wd = 3.4f, r2 = 0.70710678f;
        float ax = -B - off, ay = 0f;
        float ls = (d1 - d0 - (per - 1) * lg) / per;
        float prog = PlayerBlock.clamp01(p.experienceProgress) * per * 2f;
        float wave = (now % 3200L) / 3200f * (per * 2 + 4) - 2f;
        for (int k = 0; k < per * 2; k++) {
            boolean top = k >= per;
            int idx = top ? k - per : per - 1 - k;
            float t0 = d0 + idx * (ls + lg), t1 = t0 + ls;
            float ux = r2, uy = top ? -r2 : r2, nx = -uy, ny = ux;
            float[] edge = band(ax, ay, ux, uy, nx, ny, t0 - 0.6f, t1 + 0.6f, wd / 2f + 0.6f);
            poly(m, withAlpha(GOLD, 95), edge);
            poly(m, withAlpha(INK, 240), band(ax, ay, ux, uy, nx, ny, t0, t1, wd / 2f));
            float f = PlayerBlock.clamp01(prog - k);
            if (f <= 0.001f) continue;
            // top arm fills from the apex outwards; bottom arm from its outer end towards the apex (one continuous line)
            float ta = top ? t0 : t1 - (t1 - t0) * f, tb = top ? t0 + (t1 - t0) * f : t1;
            float te = top ? tb : ta, h2 = wd / 2f - 0.4f;
            float[] q = band(ax, ay, ux, uy, nx, ny, ta, tb, h2);
            polyColors(m, 0f, q, new int[] {XP_TOP, XP_TOP, XP_BOT, XP_BOT});
            float kk = Math.max(0f, 1f - Math.abs(k - wave) / 1.8f);
            if (kk > 0f) poly(m, withAlpha(WHITE, Math.round(70 * kk)), q);
            if (f < 0.999f) {
                float[] a = {ax + ux * te + nx * (-h2), ay + uy * te + ny * (-h2)};
                float[] b = {ax + ux * te + nx * h2, ay + uy * te + ny * h2};
                line(m, withAlpha(WHITE, 235), a[0], a[1], b[0], b[1], 0.9f);
            }
        }
        for (int sg = -1; sg <= 1; sg += 2) {
            float t = d1 + 4f;
            float x = ax + r2 * t, y = ay + sg * r2 * t;
            diamondFill(m, INK, x, y, 2.7f, 2.7f);
            diamondFill(m, GOLD, x, y, 1.8f, 1.8f);
        }

        // level badge at the apex
        float bx = ax - 3f, hw = 7f;
        poly(m, GOLD, roundedDiamond(bx, ay, hw + 1.2f, hw + 1.2f, 3.8f));
        poly(m, INK, roundedDiamond(bx, ay, hw, hw, 3.4f));
        poly(m, withAlpha(XP_TOP, 150), roundedDiamond(bx, ay, hw - 0.9f, hw - 0.9f, 3.1f));
        poly(m, argb(20, 44, 36, 255), roundedDiamond(bx, ay, hw - 1.7f, hw - 1.7f, 2.7f));
        String lvl = String.valueOf(Math.min(999, p.experienceLevel));
        float ts = lvl.length() >= 3 ? 0.58f : lvl.length() == 2 ? 0.78f : 0.95f;
        g.pose().pushPose();
        g.pose().translate(bx, ay - 3.5f * ts, 0f);
        g.pose().scale(ts, ts, 1f);
        g.drawString(font, lvl, Math.round(-font.width(lvl) / 2f), 0, BONE, true);
        g.pose().popPose();
    }

    private static int mix(int a, int b, float t) {
        t = PlayerBlock.clamp01(t);
        int r = Math.round(((a >> 16) & 255) * (1f - t) + ((b >> 16) & 255) * t);
        int gg = Math.round(((a >> 8) & 255) * (1f - t) + ((b >> 8) & 255) * t);
        int bb = Math.round((a & 255) * (1f - t) + (b & 255) * t);
        int al = Math.round(((a >>> 24) & 255) * (1f - t) + ((b >>> 24) & 255) * t);
        return al << 24 | r << 16 | gg << 8 | bb;
    }

    /**
     * Modular row: the XP bar is a ring of segments running around the big slot (24 segments, clockwise from the bottom
     * tip), with the level badge sitting on the bottom tip like the crest's stud. It costs no extra space.
     */
    private static void xpRing(GuiGraphics g, Font font, Player p, long now, float rm) {
        Matrix4f m = g.pose().last().pose();
        final int per = 6;
        final float r2 = 0.70710678f, r = rm + 4.4f, hw = 1.15f, gp = 1.0f;
        float len = r * 1.41421356f, seg = len / per;
        float prog = PlayerBlock.clamp01(p.experienceProgress) * per * 4f;
        float wave = (now % 3200L) / 3200f * (per * 4 + 4) - 2f;
        float[][] v = {{0f, r}, {-r, 0f}, {0f, -r}, {r, 0f}};              // bottom, left, top, right
        float[][] u = {{-r2, -r2}, {r2, -r2}, {r2, r2}, {-r2, r2}};         // direction along each edge
        for (int e = 0; e < 4; e++) {
            float ax = v[e][0], ay = v[e][1], ux = u[e][0], uy = u[e][1], nx = -uy, ny = ux;
            for (int j = 0; j < per; j++) {
                int k = e * per + j;
                float t0 = j * seg + gp / 2f, t1 = (j + 1) * seg - gp / 2f;
                if (k == 0) t0 += 3.5f;                                      // the badge covers the bottom tip
                if (k == per * 4 - 1) t1 -= 3.5f;
                poly(m, withAlpha(GOLD, 95), band(ax, ay, ux, uy, nx, ny, t0 - 0.5f, t1 + 0.5f, hw + 0.5f));
                poly(m, withAlpha(INK, 240), band(ax, ay, ux, uy, nx, ny, t0, t1, hw));
                float f = PlayerBlock.clamp01(prog - k);
                if (f <= 0.001f) continue;
                float tb = t0 + (t1 - t0) * f;
                float[] q = band(ax, ay, ux, uy, nx, ny, t0, tb, hw - 0.4f);
                int[] cols = new int[4];
                for (int i = 0; i < 4; i++) cols[i] = mix(XP_TOP, XP_BOT, (q[i * 2 + 1] + r) / (2f * r));
                polyColors(m, 0f, q, cols);
                float kk = Math.max(0f, 1f - Math.abs(k - wave) / 1.8f);
                if (kk > 0f) poly(m, withAlpha(WHITE, Math.round(70 * kk)), q);
                if (f < 0.999f) {
                    float ex = ax + ux * tb, ey = ay + uy * tb, hh = hw - 0.4f;
                    line(m, withAlpha(WHITE, 235), ex - nx * hh, ey - ny * hh, ex + nx * hh, ey + ny * hh, 0.8f);
                }
            }
        }
        float bx = 0f, by = r + 0.5f, bw = 6.6f;
        poly(m, GOLD, roundedDiamond(bx, by, bw + 1.2f, bw + 1.2f, 3.6f));
        poly(m, INK, roundedDiamond(bx, by, bw, bw, 3.2f));
        poly(m, withAlpha(XP_TOP, 150), roundedDiamond(bx, by, bw - 0.9f, bw - 0.9f, 2.9f));
        poly(m, argb(20, 44, 36, 255), roundedDiamond(bx, by, bw - 1.7f, bw - 1.7f, 2.5f));
        String lvl = String.valueOf(Math.min(999, p.experienceLevel));
        float ts = lvl.length() >= 3 ? 0.56f : lvl.length() == 2 ? 0.74f : 0.92f;
        g.pose().pushPose();
        g.pose().translate(bx, by - 3.5f * ts, 0f);
        g.pose().scale(ts, ts, 1f);
        g.drawString(font, lvl, Math.round(-font.width(lvl) / 2f), 0, BONE, true);
        g.pose().popPose();
    }

    /** Rectangle along the arm from t0 to t1 with the given half width. */
    private static float[] band(float ax, float ay, float ux, float uy, float nx, float ny, float t0, float t1, float hw) {
        return new float[] {
            ax + ux * t0 + nx * -hw, ay + uy * t0 + ny * -hw,
            ax + ux * t1 + nx * -hw, ay + uy * t1 + ny * -hw,
            ax + ux * t1 + nx * hw, ay + uy * t1 + ny * hw,
            ax + ux * t0 + nx * hw, ay + uy * t0 + ny * hw};
    }
}
