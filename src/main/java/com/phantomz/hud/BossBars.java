package com.phantomz.hud;

import static com.phantomz.hud.HudDraw.*;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.LivingEntity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.joml.Matrix4f;

/**
 * Boss bars for every boss event the game knows about (including other mods' bosses that use the vanilla system): name
 * and HP numbers standing on a slim pixel-art bar (six segments, thorn tufts on the corners)
 * coloured per boss (the boss event's colour, or a custom colour from the config) with a drain trail, and a slim posture
 * bar below it when Epic Fight Posture Integration reports posture for that boss.
 */
final class BossBars {
    private BossBars() {}

    private static final Logger LOG = LogManager.getLogger("PhantomZHud/Boss");
    private static final Pattern PHASE = Pattern.compile("(?i)phase\\s*([0-9ivx]+)");
    private static final Map<UUID, Float> TRAIL = new HashMap<>();
    private static final Map<UUID, Float> POSTURE = new HashMap<>();
    private static long lastNanos;

    private static Field eventsField;
    private static boolean eventsFailed;

    /** True when boss events cannot be read, in which case the vanilla bars must stay visible. */
    static boolean unavailable() {
        return eventsFailed;
    }

    @SuppressWarnings("unchecked")
    private static List<LerpingBossEvent> events(Minecraft mc) {
        List<LerpingBossEvent> out = new ArrayList<>();
        if (eventsFailed) return out;
        try {
            BossHealthOverlay overlay = mc.gui.getBossOverlay();
            if (eventsField == null) {
                for (Field f : BossHealthOverlay.class.getDeclaredFields()) {
                    if (Map.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        eventsField = f;
                        break;
                    }
                }
                if (eventsField == null) throw new IllegalStateException("no map field in BossHealthOverlay");
            }
            Map<UUID, LerpingBossEvent> map = (Map<UUID, LerpingBossEvent>) eventsField.get(overlay);
            out.addAll(map.values());
        } catch (Throwable t) {
            eventsFailed = true;
            LOG.warn("Boss events unreadable, vanilla bars stay hidden: {}", t.toString());
        }
        return out;
    }

    static List<String> debugLines() {
        Minecraft mc = Minecraft.getInstance();
        return PostureLink.dump(mc, events(mc));
    }

    static int count() {
        return eventsFailed ? 0 : events(Minecraft.getInstance()).size();
    }

    static void renderAll(GuiGraphics g, int sw, int sh, float scale) {
        Minecraft mc = Minecraft.getInstance();
        List<LerpingBossEvent> list = events(mc);
        if (list.isEmpty()) {
            if (!TRAIL.isEmpty()) {
                TRAIL.clear();
                POSTURE.clear();
            }
            return;
        }
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0.016f : Math.min(0.1f, (now - lastNanos) / 1.0e9f);
        lastNanos = now;
        int max = HudConfig.BOSS_MAX.get();
        for (int i = 0; i < list.size() && i < max; i++) draw(g, mc, list.get(i), i, sw, sh, scale, dt);
    }

    private static String num(float v) {
        if (v > 0f && v < 1f) return "1";
        return String.format(Locale.ROOT, "%,d", Math.round(v));
    }

    // ------------------------------------------------------------------------------------------ colours

    private static List<? extends String> parsedFor;
    private static final List<Object[]> PARSED = new ArrayList<>();

    /** Custom colour from the config for this boss, or -1. */
    private static int customRgb(String name, LivingEntity ent) {
        List<? extends String> raw = HudConfig.BOSS_COLORS.get();
        if (raw != parsedFor) {
            parsedFor = raw;
            PARSED.clear();
            for (String line : raw) {
                int eq = line.lastIndexOf('=');
                if (eq <= 0) continue;
                String key = line.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String hex = line.substring(eq + 1).trim();
                if (hex.startsWith("#")) hex = hex.substring(1);
                try {
                    if (!key.isEmpty()) PARSED.add(new Object[] {key, Integer.parseInt(hex, 16) & 0xFFFFFF});
                } catch (NumberFormatException ignored) {
                    LOG.warn("boss_colors: '{}' is not a valid colour (use name=#RRGGBB)", line);
                }
            }
        }
        if (PARSED.isEmpty()) return -1;
        String lname = name.toLowerCase(Locale.ROOT);
        String id = ent == null ? null : BuiltInRegistries.ENTITY_TYPE.getKey(ent.getType()).toString();
        for (Object[] e : PARSED) {
            String key = (String) e[0];
            if (lname.contains(key) || (id != null && (id.equals(key) || id.endsWith(":" + key) || id.contains(key)))) return (Integer) e[1];
        }
        return -1;
    }

    private static int lighten(int rgb, float t) {
        return mix(0xFF000000 | rgb, WHITE, t);
    }

    private static int darken(int rgb, float k) {
        int r = Math.round(((rgb >> 16) & 255) * k), g = Math.round(((rgb >> 8) & 255) * k), b = Math.round((rgb & 255) * k);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Hue in degrees (0-360) of an rgb colour. */
    private static float hue(int rgb) {
        float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
        float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn;
        if (d < 0.001f) return 0f;
        float h = mx == r ? ((g - b) / d) % 6f : mx == g ? (b - r) / d + 2f : (r - g) / d + 4f;
        h *= 60f;
        return h < 0 ? h + 360f : h;
    }

    // ------------------------------------------------------------------------------------------ drawing

    private static final ResourceLocation TEX_END_L = new ResourceLocation(PhantomZHud.MODID, "textures/gui/boss_end_left.png");
    private static final ResourceLocation TEX_END_R = new ResourceLocation(PhantomZHud.MODID, "textures/gui/boss_end_right.png");
    private static final ResourceLocation TEX_KEY = new ResourceLocation(PhantomZHud.MODID, "textures/gui/boss_key.png");

    /** Bar height in GUI units, spacing between stacked bars, and how far the end ornaments reach past the bar. */
    static final float BH = 7f;
    static final float SPACING = 32f;
    static final float REACH = 11f;

    /** Where the bar's rails start (from the ring centre) and where the fill starts: both stay clear of the ring ornaments. */
    private static final float RAIL = 2.8f, TIP = 5.3f, CAP = 6.0f;

    /** Bar body with its ends cut to follow the ring ornaments (pointed), grown by pad on the top and bottom. */
    private static void chev(Matrix4f m, int color, float x0, float x1, float ym, float pad) {
        float yt = ym - BH / 2f - pad, yb = ym + BH / 2f + pad;
        poly(m, color, x0 + RAIL, yt, x1 - RAIL, yt, x1 - TIP, ym, x1 - RAIL, yb, x0 + RAIL, yb, x0 + TIP, ym);
    }

    /** One Sutherland-Hodgman pass: keeps the part of the polygon with x (or y) >= b (ge) or <= b. */
    private static float[] clip(float[] p, boolean xAxis, float b, boolean ge) {
        int n = p.length / 2;
        float[] out = new float[n * 4 + 4];
        int k = 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = p[2 * i], ay = p[2 * i + 1], bx = p[2 * j], by = p[2 * j + 1];
            float av = xAxis ? ax : ay, bv = xAxis ? bx : by;
            boolean ain = ge ? av >= b : av <= b, bin = ge ? bv >= b : bv <= b;
            if (ain) {
                out[k++] = ax;
                out[k++] = ay;
            }
            if (ain != bin) {
                float t = (b - av) / (bv - av);
                out[k++] = ax + (bx - ax) * t;
                out[k++] = ay + (by - ay) * t;
            }
        }
        return java.util.Arrays.copyOf(out, k);
    }

    /** Fills the part of a convex shape that lies inside x in [xa, xb] and y in [ya, yb]. */
    private static void fillBand(Matrix4f m, int color, float[] shape, float xa, float xb, float ya, float yb) {
        float[] p = clip(clip(clip(clip(shape, true, xa, true), true, xb, false), false, ya, true), false, yb, false);
        if (p.length >= 6) poly(m, color, p);
    }

    /** Text with a dark outline and letter spacing, in the given colour; returns its width in text units. */
    private static float fancy(GuiGraphics g, Font font, String text, float x, float y, int color, float spacing, boolean outline) {
        float cx = x;
        for (int k = 0; k < text.length(); k++) {
            String ch = String.valueOf(text.charAt(k));
            if (outline) {
                for (float[] d : new float[][] {{-0.7f, 0f}, {0.7f, 0f}, {0f, -0.7f}, {0f, 0.7f}})
                    g.drawString(font, ch, cx + d[0], y + d[1], withAlpha(INK, 235), false);
            }
            g.drawString(font, ch, cx, y, color, false);
            cx += font.width(ch) + spacing;
        }
        return cx - x - spacing;
    }

    private static float fancyWidth(Font font, String text, float spacing) {
        float w = 0f;
        for (int k = 0; k < text.length(); k++) w += font.width(String.valueOf(text.charAt(k))) + spacing;
        return Math.max(0f, w - spacing);
    }

    private static void tex(GuiGraphics g, ResourceLocation t, float x, float y, int texW, int texH) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0f);
        g.pose().scale(1f / 8f, 1f / 8f, 1f);
        g.blit(t, 0, 0, 0, 0, texW, texH, texW, texH);
        g.pose().popPose();
    }

    /** Fixed colours for well-known bosses, whatever colour their boss event asks for (vanilla gives the wither purple). */
    private static int builtinRgb(String name, LivingEntity ent) {
        String id = ent == null ? "" : BuiltInRegistries.ENTITY_TYPE.getKey(ent.getType()).toString();
        String ln = name.toLowerCase(Locale.ROOT);
        if (id.equals("minecraft:ender_dragon") || ln.contains("ender dragon")) return 0xA566EE;
        if (id.equals("minecraft:wither") || ln.contains("wither")) return 0xD63442;
        return -1;
    }

    /** Theme colour for a boss event colour: violet, frost and amber for the special ones, crimson for everything else. */
    private static int themeRgb(BossEvent.BossBarColor c) {
        return switch (c) {
            case PURPLE -> 0xA566EE;
            case BLUE -> 0x58A8EC;
            case YELLOW -> 0xE8B23A;
            default -> 0xD63442;
        };
    }

    /**
     * Boss bar: a slim translucent tinted bar between two gold hairline rails, ringed by two interlaced gold diamond
     * ornaments on the ends and a small keystone diamond at the top centre. Name on the left and HP on the right above it.
     */
    private static void draw(GuiGraphics g, Minecraft mc, LerpingBossEvent ev, int index, int sw, int sh, float scale, float dt) {
        Font font = mc.font;
        PostureLink.Info info = PostureLink.lookup(mc, ev);
        LivingEntity ent = info.entity;

        // The bar's own progress is the truth, unless a boss whose name matches an entity says otherwise (some mods
        // keep the event progress at a fixed value and track the real health on the entity).
        float pct = PlayerBlock.clamp01(ev.getProgress());
        String hp = Math.round(pct * 100f) + "%";
        if (ent != null && ent.getMaxHealth() > 0f) {
            float ef = PlayerBlock.clamp01(ent.getHealth() / ent.getMaxHealth());
            if (info.byName && Math.abs(ef - pct) > 0.04f) pct = ef;
            hp = num(ent.getHealth()) + " / " + num(ent.getMaxHealth());
        }
        float trail = TRAIL.getOrDefault(ev.getId(), pct);
        if (pct >= trail) trail = pct; else trail = Math.max(pct, trail - dt * 0.30f);
        TRAIL.put(ev.getId(), trail);

        String name = ev.getName().getString();
        Matcher mt = PHASE.matcher(name);
        String phase = mt.find() ? "PHASE " + mt.group(1).toUpperCase(Locale.ROOT) : null;

        float w = Math.min(270f, sw / scale * 0.42f);
        float x0 = -w / 2f, x1 = w / 2f;
        float nameScale = 0.92f, hpScale = 0.8f, edge = 8f;
        float room = w - 2f * edge - font.width(hp) * hpScale - 18f - (phase == null ? 0f : 40f);
        final float track = 0.55f;
        String shown = name.toUpperCase(Locale.ROOT);
        while (shown.length() > 3 && fancyWidth(font, shown, track) * nameScale > room) shown = shown.substring(0, shown.length() - 1);
        if (shown.length() < name.length()) shown = shown.stripTrailing() + "...";

        // colour: a custom entry from the config, else the theme for the boss event's colour, else crimson
        int base = customRgb(name, ent);
        if (base < 0 && HudConfig.BOSS_EVENT_COLORS.get()) base = builtinRgb(name, ent);
        if (base < 0) base = HudConfig.BOSS_EVENT_COLORS.get() ? themeRgb(ev.getColor()) : 0xD63442;
        boolean low = pct < 0.25f && pct > 0f;
        float pulse = low ? 0.5f + 0.5f * (float) Math.sin(System.currentTimeMillis() / 170.0) : 0f;
        int body = darken(base, 0.22f);
        int fillTop = lighten(base, 0.22f + 0.25f * pulse), fillMid = lighten(base, 0.02f + 0.15f * pulse), fillBot = darken(base, 0.62f);
        int pale = lighten(base, 0.62f);

        float cx = sw / 2f, y = sh - 92f * scale - index * SPACING * scale;
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(scale, scale, 1f);
        Matrix4f m = g.pose().last().pose();
        float ym = BH / 2f;

        // soft tinted glow around the bar, then the translucent body
        chev(m, withAlpha(base, 16), x0, x1, ym, 3f);
        chev(m, withAlpha(base, 30), x0, x1, ym, 1.5f);
        chev(m, withAlpha(body, 190), x0, x1, ym, 0f);

        // fill inside the rails: damage trail, then three tones, gloss, a glint on the leading edge and the quarter ticks
        // the fill is cut to the same pointed shape as the bar body, so both ends follow the ring ornaments
        float fx0 = x0 + 4.2f, fw = w - 8.4f, fy0 = 1.2f, fy1 = BH - 1.2f;
        float ymid = fy0 + (fy1 - fy0) * 0.5f;
        float[] fhex = {x0 + RAIL + 1f, 0f, x1 - RAIL - 1f, 0f, x1 - TIP - 1f, ym, x1 - RAIL - 1f, BH, x0 + RAIL + 1f, BH, x0 + TIP + 1f, ym};
        if (trail > pct) fillBand(m, withAlpha(pale, 205), fhex, x0, trail >= 0.995f ? x1 : fx0 + fw * trail, fy0, fy1);
        if (pct > 0.002f) {
            float xf = pct >= 0.995f ? x1 : fx0 + fw * pct;
            fillBand(m, fillTop, fhex, x0, xf, fy0, fy0 + 1.1f);
            fillBand(m, fillMid, fhex, x0, xf, fy0 + 1.1f, ymid + 0.5f);
            fillBand(m, fillBot, fhex, x0, xf, ymid + 0.5f, fy1);
            fillBand(m, withAlpha(WHITE, 70), fhex, x0, xf, fy0, fy0 + 0.5f);
            fillBand(m, withAlpha(lighten(base, 0.7f), 150), fhex, Math.max(x0, xf - 2.4f), xf, fy0, fy1);
        }
        for (float f : new float[] {0.25f, 0.5f, 0.75f}) {
            float tx = fx0 + fw * f;
            rect(m, withAlpha(INK, 150), tx - 0.25f, fy0, tx + 0.25f, fy1);
        }

        // gold hairline rails along the top and bottom of the bar
        float rl = x0 + RAIL, rr = x1 - RAIL;
        rect(m, withAlpha(INK, 200), rl, -0.6f, rr, 0.6f);
        rect(m, withAlpha(INK, 200), rl, BH - 0.6f, rr, BH + 0.6f);
        rect(m, GOLD, rl, -0.3f, rr, 0.3f);
        rect(m, GOLD, rl, BH - 0.3f, rr, BH + 0.3f);

        // end ornaments (interlaced rings) and the keystone with a tint inside
        tex(g, TEX_END_L, x0 - 10f, ym - 8f, 128, 128);
        tex(g, TEX_END_R, x1 - 6f, ym - 8f, 128, 128);
        diamondFill(m, base, 0f, 0f, 1.7f, 1.7f);
        tex(g, TEX_KEY, -57f / 16f, -57f / 16f, 57, 57);

        // name on the left, HP on the right, above the bar
        float ty = -12.2f;
        int nameCol = mix(BONE, 0xFF000000 | base, 0.22f);
        float nameW = fancyWidth(font, shown, track) * nameScale;
        g.pose().pushPose();
        g.pose().translate(x0 + edge, ty, 0f);
        g.pose().scale(nameScale, nameScale, 1f);
        fancy(g, font, shown, 0f, 0f, nameCol, track, true);
        if (phase != null) {
            g.pose().translate(fancyWidth(font, shown, track) + 7f, 1.2f, 0f);
            g.pose().scale(0.72f, 0.72f, 1f);
            fancy(g, font, phase, 0f, 0f, GOLD, 0.6f, true);
        }
        g.pose().popPose();
        // thin gold rule under the name that fades out to the right, stopping short of the keystone
        float ruleX0 = x0 + edge, ruleX1 = Math.min(ruleX0 + nameW + 14f, -7f);
        if (ruleX1 > ruleX0) gradH(m, ruleX0, -2.9f, ruleX1, -2.4f, withAlpha(GOLD, 220), withAlpha(GOLD, 0));
        g.pose().pushPose();
        g.pose().translate(x1 - edge, ty + 0.9f, 0f);
        g.pose().scale(hpScale, hpScale, 1f);
        float hpW = fancyWidth(font, hp, 0.4f);
        fancy(g, font, hp, -hpW, 0f, withAlpha(CREAM, 240), 0.4f, true);
        g.pose().popPose();
        diamondFill(m, withAlpha(base, 235), x1 - edge + 3.2f, ty + 4.6f, 1.2f, 1.2f);

        // posture bar: slim, centred under the bar (amber, or cool teal when the bar itself is amber)
        if (info.posture >= 0f) {
            float pv = POSTURE.getOrDefault(ev.getId(), info.posture);
            pv += (info.posture - pv) * Math.min(1f, dt * 10f);
            POSTURE.put(ev.getId(), pv);
            float pw = w * 0.5f, px0 = -pw / 2f, py = BH + 3.4f, ph = 2.6f;
            float hu = hue(base);
            boolean cool = hu >= 25f && hu <= 70f;
            boolean flash = info.broken && ((System.currentTimeMillis() / 140) % 2 == 0);
            boolean thin = !info.broken && pv < 0.25f;
            int pb = info.broken ? (flash ? 0xFFFFFFFF : 0xFFC42026) : thin ? 0xFFFF7034 : cool ? 0xFF70D2DE : 0xFFF4C65C;
            rect(m, withAlpha(INK, 215), px0 - 0.8f, py - 0.8f, px0 + pw + 0.8f, py + ph + 0.8f);
            rect(m, withAlpha(GOLD, 200), px0 - 0.4f, py - 0.4f, px0 + pw + 0.4f, py + ph + 0.4f);
            rect(m, darken(pb, 0.2f), px0, py, px0 + pw, py + ph);
            if (pv > 0.01f) {
                float pxf = px0 + pw * pv;
                rect(m, lighten(pb, 0.1f), px0, py, pxf, py + ph * 0.5f);
                rect(m, darken(pb, 0.7f), px0, py + ph * 0.5f, pxf, py + ph);
            }
            g.pose().pushPose();
            g.pose().translate(px0 - 3f, py - 0.2f, 0f);
            g.pose().scale(0.55f, 0.55f, 1f);
            String lab = info.broken ? "BROKEN" : "POSTURE";
            g.drawString(font, lab, -font.width(lab), 0, info.broken ? RED : withAlpha(BONE, 190), true);
            g.pose().popPose();
        }
        g.pose().popPose();
    }

    private static int mix(int a, int b, float t) {
        t = PlayerBlock.clamp01(t);
        int r = Math.round(((a >> 16) & 255) * (1f - t) + ((b >> 16) & 255) * t);
        int gg = Math.round(((a >> 8) & 255) * (1f - t) + ((b >> 8) & 255) * t);
        int bb = Math.round((a & 255) * (1f - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | gg << 8 | bb;
    }
}
